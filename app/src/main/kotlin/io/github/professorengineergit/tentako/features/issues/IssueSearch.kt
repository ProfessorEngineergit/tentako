package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.SavedFirst
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.core.Label
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.Staleness
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.Selection
import io.github.professorengineergit.tentako.ui.ThreadRow
import io.github.professorengineergit.tentako.ui.ThreadSeed
import io.github.professorengineergit.tentako.ui.ThreadSeeds
import io.github.professorengineergit.tentako.ui.problem
import io.github.professorengineergit.tentako.ui.timeText
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchState(
    val rows: List<IssueRow> = emptyList(),
    val total: Int = 0,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val problem: Problem? = null,
    /** the page [problem] is about */
    val failedPage: Int = 0,
    val fetchedAt: Long? = null,
    val stale: Staleness? = null,
    val page: Int = 0,
    val end: Boolean = false,
    /** what [rows] were searched with */
    val filter: IssueFilter? = null,
)

/** search API caps at 1000 results */
private const val SEARCH_MAX = 1000

/** a new first page over a longer list. What it pushed down stays, what is gone from it leaves */
internal fun <T> mergeFirst(old: List<T>, first: List<T>, size: Int, key: (T) -> String): List<T> {
    val fresh = first.map(key).toSet()
    val known = old.map(key).toSet()
    val added = first.count { key(it) !in known }
    val pushed = old.take(size).filter { key(it) !in fresh }.takeLast(added)
    return first + pushed + old.drop(size).filter { key(it) !in fresh }
}

internal fun SearchState.with(answer: Loaded<SearchPage>, asked: IssueFilter, page: Int, size: Int = IssuesStore.PAGE): SearchState {
    val same = loaded && filter == asked
    // a saved copy says nothing new about rows that are here already
    if (same && page == 1 && answer.stale != null) return copy(loading = false, problem = null, stale = answer.stale)
    val items = answer.value.items
    val full = items.size >= size
    val longer = same && page == 1 && this.page > 1 && full
    return copy(
        rows = when {
            page > 1 -> (rows + items).distinctBy { it.key }
            longer -> mergeFirst(rows, items, size) { it.key }
            else -> items
        },
        total = answer.value.total, loaded = true, loading = false, problem = null, filter = asked,
        fetchedAt = if (page == 1) answer.fetchedAt else fetchedAt, stale = if (page == 1) answer.stale else stale,
        page = if (longer) this.page else page,
        end = if (longer) end else !full || page * size >= minOf(answer.value.total, SEARCH_MAX),
    )
}

class IssueSearchModel(val scope: List<String>) : ViewModel() {
    private val current = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = current.asStateFlow()
    var filter: IssueFilter = IssueFilter()
        private set
    private var job: Job? = null
    private var waiting: Job? = null

    fun apply(next: IssueFilter) {
        if (next == filter && (current.value.loaded || job?.isActive == true)) return
        filter = next
        load(1, refresh = false)
    }

    fun refresh() = load(1, refresh = true)

    /** in the background, a failure is no news */
    fun revalidate(refresh: Boolean) {
        if (job?.isActive == true || !current.value.loaded) return
        val asked = filter
        job = viewModelScope.launch {
            try {
                take(IssuesStore.search(asked, scope, 1, refresh), asked, 1)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun more() {
        val s = current.value
        if (s.loading || s.end || !s.loaded || s.filter != filter) return
        val before = job
        // the first page is on screen from the phone, GitHub's answer may still be on its way
        if (before?.isActive == true) {
            if (waiting?.isActive != true) waiting = viewModelScope.launch { before.join(); more() }
            return
        }
        load(s.page + 1, refresh = false)
    }

    private fun load(page: Int, refresh: Boolean) {
        job?.cancel()
        current.update { it.copy(loading = true, problem = null) }
        val asked = filter
        job = viewModelScope.launch {
            try {
                if (page == 1) SavedFirst.run(refresh, load = { IssuesStore.search(asked, scope, 1, it) }) { take(it, asked, 1) }
                else take(IssuesStore.search(asked, scope, page, refresh), asked, page)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // rows of this very search stay, those of another one would be wrong
                current.update { s ->
                    if (s.filter == asked) s.copy(loading = false, problem = e.problem(AppGraph.context), failedPage = page)
                    else SearchState(problem = e.problem(AppGraph.context))
                }
            }
        }
    }

    private fun take(answer: Loaded<SearchPage>, asked: IssueFilter, page: Int) {
        ThreadSeeds.putAll(answer.value.items.map { ThreadSeeds.key(it.repository, it.number) to it.seed() })
        current.update { it.with(answer, asked, page) }
    }
}

// very long texts are not worth the memory
internal fun IssueRow.seed() = ThreadSeed(title, state, isPullRequest, author, createdAt, labels.map { Label(it.name, it.color) }, body.takeIf { it.length < 6_000 })

@Composable
fun IssueRowItem(
    row: IssueRow,
    showRepository: Boolean,
    selection: Selection,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    pinned: Boolean = false,
    updated: Boolean = false,
    onOpen: () -> Unit,
    below: @Composable () -> Unit = {},
) = ThreadRow(
    repository = row.repository.takeIf { showRepository }, number = row.number, title = row.title, state = row.state, isPullRequest = row.isPullRequest,
    info = listOfNotNull(row.author, timeText(if (updated) row.updatedAt else row.createdAt), row.milestone), comments = row.comments,
    selection = selection, key = row.key, onOpen = onOpen, modifier = modifier, highlighted = highlighted,
    labels = row.labels.map { it.name to it.color }, people = row.assignees, pinned = pinned, locked = row.locked, below = below,
)
