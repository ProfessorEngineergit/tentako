package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.features.repos.isGone
import io.github.professorengineergit.tentako.core.SavedFirst
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Comment
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Label
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.core.WorkItem
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Demo
import io.github.professorengineergit.tentako.data.Drafts
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.features.issues.IssuesStore
import io.github.professorengineergit.tentako.features.issues.OwnChanges
import io.github.professorengineergit.tentako.features.issues.applyTo
import io.github.professorengineergit.tentako.features.issues.isFor
import io.github.professorengineergit.tentako.features.issues.mergeDraft
import io.github.professorengineergit.tentako.features.issues.nextState
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** what a list already showed of a thread, there at once while the thread itself loads. null = not known */
data class ThreadSeed(
    val title: String,
    val state: ItemState? = null,
    val isPullRequest: Boolean? = null,
    val author: String? = null,
    val createdAt: Long? = null,
    val labels: List<Label> = emptyList(),
    val body: String? = null,
)

/** lists put what they know here, so the next screen (and the inbox, which gets no states from GitHub) can show it. memory only */
object ThreadSeeds {
    private const val MAX = 600
    private val seeds = MutableStateFlow<Map<String, ThreadSeed>>(emptyMap())
    val all: StateFlow<Map<String, ThreadSeed>> = seeds.asStateFlow()

    // another account may not see the same
    fun key(repository: String, number: Int) = "${AppGraph.session.active.value.orEmpty()}:$repository#$number"

    fun of(repository: String, number: Int): ThreadSeed? = seeds.value[key(repository, number)]

    fun put(repository: String, number: Int, seed: ThreadSeed) = putAll(listOf(key(repository, number) to seed))

    fun putWork(items: List<WorkItem>) =
        putAll(items.map { key(it.repository, it.number) to ThreadSeed(it.title, it.state, it.isPullRequest, it.author) })

    fun putAll(entries: List<Pair<String, ThreadSeed>>) {
        if (entries.isEmpty()) return
        seeds.update { old ->
            val next = old - entries.map { it.first }.toSet() + entries.map { (key, seed) -> key to seed.filledFrom(old[key]) }
            if (next.size <= MAX) next else next.entries.drop(next.size - MAX).associate { it.toPair() }
        }
    }
}

/** a list that knows less does not take away what another one knew */
internal fun ThreadSeed.filledFrom(older: ThreadSeed?): ThreadSeed = if (older == null) this else copy(
    state = state ?: older.state, isPullRequest = isPullRequest ?: older.isPullRequest, author = author ?: older.author,
    createdAt = createdAt ?: older.createdAt, labels = labels.ifEmpty { older.labels }, body = body ?: older.body,
)

/** an offline copy never replaces fresher data, it only says that we are offline */
internal fun <T> newer(shown: Loaded<T>?, answer: Loaded<T>): Loaded<T> =
    if (shown != null && answer.stale != null && shown.fetchedAt >= answer.fetchedAt) shown.copy(stale = answer.stale) else answer

data class DetailState(
    /** own changes included, sent or not */
    val loaded: Loaded<Thread>? = null,
    /** as GitHub sent it. changes only with a new answer */
    val saved: Thread? = null,
    val loading: Boolean = false,
    val problem: Problem? = null,
    /** comments not on GitHub yet, and refused closing or reopening */
    val pending: List<Outbox.Pending> = emptyList(),
    /** after pending changes are sent */
    val state: ItemState? = null,
    /** a close or reopen is waiting in the outbox */
    val changing: Boolean = false,
)

class DetailViewModel(val repository: String, val number: Int, val title: String?, private val given: ThreadSeed? = null) : ViewModel() {
    private val graph = AppGraph
    private data class Local(val loaded: Loaded<Thread>? = null, val loading: Boolean = false, val problem: Problem? = null)

    private val local = MutableStateFlow(Local())
    private var job: Job? = null
    val draftKey = Drafts.comment(repository, number)

    /** null = opened by a link, nothing known */
    val seed: ThreadSeed? get() = given ?: ThreadSeeds.of(repository, number) ?: title?.let { ThreadSeed(it) }

    private val mine = graph.outbox.state.map { items -> items.filter { it.isFor(repository, number) } }

    val state: StateFlow<DetailState> = combine(local, OwnChanges.flow, IssuesStore.viewer) { l, own, me ->
        val waiting = own.waiting.filter { it.isFor(repository, number) }
        val loaded = l.loaded?.let { it.copy(value = own.applyTo(it.value, it.fetchedAt, me)) }
        DetailState(
            loaded = loaded,
            saved = l.loaded?.value,
            loading = l.loading,
            problem = l.problem,
            pending = waiting.filter { it.kind == Outbox.Kind.COMMENT || (it.kind != Outbox.Kind.REQUEST && it.error != null) },
            changing = waiting.any { it.error == null && it.nextState() != null },
            state = loaded?.value?.state ?: waiting.filter { it.error == null }.mapNotNull { it.nextState() }.lastOrNull(),
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, DetailState())

    // the composer's text. the store follows a moment behind, other places (quote, undo, saved replies) write there
    private val typed = MutableStateFlow(graph.drafts.get(draftKey))
    private var stored = typed.value
    private var saving: Job? = null
    val draft: StateFlow<String> = typed.asStateFlow()

    init {
        load(refresh = false)
        IssuesStore.loadViewer()
        // once our change is on GitHub, show GitHub's version
        viewModelScope.launch {
            var before = emptySet<String>()
            mine.collect { items ->
                val now = items.filter { it.error == null }.map { it.id }.toSet()
                if ((before - now).isNotEmpty() && !graph.session.demo) revalidate(refresh = true, again = true)
                before = now
            }
        }
        viewModelScope.launch {
            graph.drafts.changes.collect {
                val text = graph.drafts.get(draftKey)
                if (text == stored) return@collect
                typed.value = if (typed.value == stored) text else mergeDraft(typed.value, text)
                stored = text
                keepDraft()
            }
        }
    }

    fun type(text: String) {
        typed.value = text
        saving?.cancel()
        saving = viewModelScope.launch {
            delay(300)
            keepDraft()
        }
    }

    /** what was typed is safe now, not in a moment */
    fun keepDraft() {
        if (typed.value == stored) return
        stored = typed.value
        graph.drafts.put(draftKey, stored)
    }

    override fun onCleared() = keepDraft()

    private suspend fun fetch(refresh: Boolean): Loaded<Thread> =
        if (graph.session.demo) local.value.loaded ?: Loaded(Demo.thread(repository, number, title), System.currentTimeMillis(), null)
        else {
            if (!refresh) Preloader.join("$repository#$number")
            graph.api.thread(repository, number, refresh, whole)
        }

    // the middle of a very long thread was asked for
    private var whole = false

    fun loadWhole() {
        whole = true
        local.update { it.copy(loading = true) }
        revalidate(refresh = false, again = true)
    }

    fun load(refresh: Boolean) {
        job?.cancel()
        local.update { it.copy(loading = true, problem = null) }
        job = viewModelScope.launch {
            try {
                SavedFirst.run(refresh, load = ::fetch, show = ::show)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loaded = it.loaded.takeUnless { _ -> e.isGone() }, loading = false, problem = e.problem(graph.context)) }
            }
        }
    }

    /** no spinner. [again]: an answer on its way was asked for too early */
    fun revalidate(refresh: Boolean, again: Boolean = false) {
        if (graph.session.demo) return
        if (job?.isActive == true && !again) return
        if (local.value.loaded == null) return load(refresh)
        job?.cancel()
        job = viewModelScope.launch {
            try {
                show(fetch(refresh))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loading = false, problem = e.problem(graph.context)) }
            }
        }
    }

    private fun show(loaded: Loaded<Thread>) {
        local.update { Local(newer(it.loaded, loaded)) }
        val t = loaded.value
        ThreadSeeds.put(repository, number, ThreadSeed(t.title, t.state, t.isPullRequest, t.author, t.createdAt, t.labels, t.body))
    }

    private val undoMillis get() = graph.settings.value.undoSeconds * 1000L

    /** [then] closes or reopens right after the comment, undone together */
    fun send(text: String, then: Outbox.Kind? = null) {
        val body = text.trim()
        if (body.isEmpty()) return
        val isPullRequest = local.value.loaded?.value?.isPullRequest == true
        if (graph.session.demo) {
            local.update { l ->
                l.copy(loaded = l.loaded?.let { it.copy(value = it.value.copy(comments = it.value.comments + Comment("you", body, System.currentTimeMillis()))) })
            }
            type("")
            keepDraft()
            then?.let(::change)
            return
        }
        // in the outbox first, then out of the draft
        val pending = graph.outbox.together {
            listOfNotNull(
                graph.outbox.add(Outbox.Kind.COMMENT, undoMillis, repository = repository, number = number, body = body),
                then?.let { graph.outbox.add(it, undoMillis, repository = repository, number = number, isPullRequest = isPullRequest) },
            )
        }
        type("")
        keepDraft()
        val message = when (then) {
            null -> R.string.snack_sending
            Outbox.Kind.REOPEN -> R.string.snack_sending_reopen
            else -> R.string.snack_sending_close
        }
        // the comment last: without it the thread would close in silence
        if (undoMillis > 0) Snacks.show(Snack(message, action = R.string.undo) { discard(pending.reversed()) })
    }

    fun change(kind: Outbox.Kind) {
        val thread = local.value.loaded?.value ?: return
        if (graph.session.demo) {
            val next = when (kind) {
                Outbox.Kind.CLOSE -> ItemState.CLOSED
                Outbox.Kind.CLOSE_NOT_PLANNED -> ItemState.NOT_PLANNED
                else -> ItemState.OPEN
            }
            local.update { l -> l.copy(loaded = l.loaded?.let { it.copy(value = it.value.copy(state = next)) }) }
            return
        }
        val pending = graph.outbox.add(kind, undoMillis, repository = repository, number = number, isPullRequest = thread.isPullRequest)
        val text = if (kind == Outbox.Kind.REOPEN) R.string.snack_reopened else R.string.snack_closed
        Snacks.show(Snack(text, action = if (undoMillis > 0) R.string.undo else null) { discard(pending) })
    }

    fun retry(id: String) = graph.outbox.retry(id)

    /** a comment goes back into the composer, below nothing and above what was typed since */
    fun discard(item: Outbox.Pending) = discard(listOf(item))

    private fun discard(items: List<Outbox.Pending>) {
        keepDraft()
        if (items.count { IssuesStore.cancel(it.id) } < items.size) Snacks.show(Snack(R.string.too_late_to_undo))
    }
}
