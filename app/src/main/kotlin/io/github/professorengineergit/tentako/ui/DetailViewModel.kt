package io.github.professorengineergit.tentako.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Comment
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Demo
import io.github.professorengineergit.tentako.data.Drafts
import io.github.professorengineergit.tentako.data.Outbox
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DetailState(
    val loaded: Loaded<Thread>? = null,
    val loading: Boolean = false,
    val problem: Problem? = null,
    /** not on GitHub yet */
    val pending: List<Outbox.Pending> = emptyList(),
    /** after pending changes are sent */
    val state: ItemState? = null,
)

class DetailViewModel(val repository: String, val number: Int, val title: String?) : ViewModel() {
    private val graph = AppGraph
    private data class Local(val loaded: Loaded<Thread>? = null, val loading: Boolean = false, val problem: Problem? = null)

    private val local = MutableStateFlow(Local())
    private var job: Job? = null
    val draftKey = Drafts.comment(repository, number)

    private val mine = graph.outbox.state.map { items -> items.filter { it.repository == repository && it.number == number } }

    val state: StateFlow<DetailState> = combine(local, mine) { l, pending ->
        val change = pending.lastOrNull { it.kind != Outbox.Kind.COMMENT }
        DetailState(
            loaded = l.loaded,
            loading = l.loading,
            problem = l.problem,
            pending = pending.filter { it.kind == Outbox.Kind.COMMENT },
            state = when (change?.kind) {
                Outbox.Kind.CLOSE -> ItemState.CLOSED
                Outbox.Kind.CLOSE_NOT_PLANNED -> ItemState.NOT_PLANNED
                Outbox.Kind.REOPEN -> ItemState.OPEN
                else -> l.loaded?.value?.state
            },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, DetailState())

    init {
        load(refresh = false)
        // once our change is on GitHub, show GitHub's version
        viewModelScope.launch {
            var before = emptySet<String>()
            mine.collect { items ->
                val now = items.filter { it.error == null }.map { it.id }.toSet()
                if ((before - now).isNotEmpty() && !graph.session.demo) load(refresh = true)
                before = now
            }
        }
    }

    fun load(refresh: Boolean) {
        job?.cancel()
        local.update { it.copy(loading = true, problem = null) }
        job = viewModelScope.launch {
            try {
                val loaded = if (graph.session.demo) local.value.loaded ?: Loaded(Demo.thread(repository, number, title), System.currentTimeMillis(), null)
                else graph.api.thread(repository, number, refresh)
                local.update { it.copy(loaded = loaded, loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loading = false, problem = e.problem(graph.context)) }
            }
        }
    }

    private val undoMillis get() = graph.settings.value.undoSeconds * 1000L

    fun send(text: String) {
        val body = text.trim()
        if (body.isEmpty()) return
        graph.drafts.put(draftKey, "")
        if (graph.session.demo) {
            local.update { l ->
                l.copy(loaded = l.loaded?.let { it.copy(value = it.value.copy(comments = it.value.comments + Comment("you", body, System.currentTimeMillis()))) })
            }
            return
        }
        val pending = graph.outbox.add(Outbox.Kind.COMMENT, undoMillis, repository = repository, number = number, body = body)
        if (undoMillis > 0) {
            Snacks.show(Snack(R.string.snack_sending, action = R.string.undo) {
                val removed = graph.outbox.cancel(pending.id)
                if (removed != null) graph.drafts.put(draftKey, removed.body.orEmpty()) else Snacks.show(Snack(R.string.too_late_to_undo))
            })
        }
    }

    fun change(kind: Outbox.Kind) {
        val thread = local.value.loaded?.value ?: return
        if (graph.session.demo) {
            val next = when (kind) {
                Outbox.Kind.CLOSE -> if (thread.isPullRequest) ItemState.CLOSED else ItemState.CLOSED
                Outbox.Kind.CLOSE_NOT_PLANNED -> ItemState.NOT_PLANNED
                else -> ItemState.OPEN
            }
            local.update { l -> l.copy(loaded = l.loaded?.let { it.copy(value = it.value.copy(state = next)) }) }
            return
        }
        val pending = graph.outbox.add(kind, undoMillis, repository = repository, number = number, isPullRequest = thread.isPullRequest)
        val text = if (kind == Outbox.Kind.REOPEN) R.string.snack_reopened else R.string.snack_closed
        Snacks.show(Snack(text, action = if (undoMillis > 0) R.string.undo else null) {
            if (graph.outbox.cancel(pending.id) == null) Snacks.show(Snack(R.string.too_late_to_undo))
        })
    }

    fun retry(id: String) = graph.outbox.retry(id)

    /** back into the composer */
    fun discard(item: Outbox.Pending) {
        graph.outbox.cancel(item.id)
        if (item.kind == Outbox.Kind.COMMENT && graph.drafts.get(draftKey).isBlank()) graph.drafts.put(draftKey, item.body.orEmpty())
    }
}
