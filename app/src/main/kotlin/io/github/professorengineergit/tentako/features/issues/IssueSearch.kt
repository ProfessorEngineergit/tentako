package io.github.professorengineergit.tentako.features.issues

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.RowDensity
import io.github.professorengineergit.tentako.ui.LabelChip
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.problem
import io.github.professorengineergit.tentako.ui.stateIcon
import io.github.professorengineergit.tentako.ui.stateText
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
    val fetchedAt: Long? = null,
    val stale: io.github.professorengineergit.tentako.core.Staleness? = null,
    val page: Int = 0,
    val end: Boolean = false,
)

/**
 * A paged issue search over [scope] (`repo:o/r`, several repositories, `org:x`...). Pages load
 * when the list nears its end; the search API allows up to 1000 results.
 */
class IssueSearchModel(val scope: List<String>) : ViewModel() {
    private val current = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = current.asStateFlow()
    var filter: IssueFilter = IssueFilter()
        private set
    private var job: Job? = null

    fun apply(next: IssueFilter, refresh: Boolean = false) {
        if (next == filter && current.value.loaded && !refresh) return
        filter = next
        load(1, refresh)
    }

    fun refresh() = load(1, refresh = true)

    fun more() {
        val s = current.value
        if (s.loading || s.end || !s.loaded) return
        load(s.page + 1, refresh = false)
    }

    private fun load(page: Int, refresh: Boolean) {
        job?.cancel()
        current.update { it.copy(loading = true, problem = null) }
        val asked = filter
        job = viewModelScope.launch {
            try {
                val result = IssuesStore.search(asked, scope, page, refresh)
                current.update { s ->
                    val rows = if (page == 1) result.value.items else (s.rows + result.value.items).distinctBy { "${it.repository}#${it.number}" }
                    s.copy(
                        rows = rows, total = result.value.total, loaded = true, loading = false,
                        fetchedAt = if (page == 1) result.fetchedAt else s.fetchedAt, stale = if (page == 1) result.stale else s.stale,
                        page = page, end = result.value.items.size < IssuesStore.PAGE || rows.size >= minOf(result.value.total, 1000),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(loading = false, problem = e.problem(AppGraph.context), loaded = it.loaded && page > 1) }
            }
        }
    }
}

/** One issue in a list: state icon, title, labels, and who and when. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IssueRowItem(
    row: IssueRow,
    showRepository: Boolean,
    selected: Boolean = false,
    selecting: Boolean = false,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    val compact = LocalSettings.current.density == RowDensity.COMPACT
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(if (highlighted || selected) colors.secondaryContainer else colors.surfaceContainerLow)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 12.dp),
    ) {
        if (selecting) {
            Checkbox(checked = selected, onCheckedChange = null, modifier = Modifier.padding(end = 8.dp))
        } else {
            Icon(
                stateIcon(row.state, false), stringResource(stateText(row.state)),
                Modifier.padding(top = 2.dp, start = 4.dp).size(20.dp), tint = LocalStateColors.current.of(row.state),
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                (if (showRepository) row.repository + " " else "") + "#${row.number}",
                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(row.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (row.labels.isNotEmpty() && !compact) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), maxLines = 1) {
                    row.labels.forEach { LabelChip(it.name, it.color) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    listOfNotNull(row.author, timeText(row.createdAt), row.milestone, row.comments.takeIf { it > 0 }?.let { "💬 $it" }).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                row.assignees.take(3).forEach { Spacer(Modifier.width(4.dp)); Avatar(it, 18.dp) }
            }
            trailing()
        }
    }
}
