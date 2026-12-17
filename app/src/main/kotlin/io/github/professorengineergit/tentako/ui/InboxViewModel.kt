package io.github.professorengineergit.tentako.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.background.Notifier
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.Staleness
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Demo
import io.github.professorengineergit.tentako.data.Grouping
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.data.Session
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class InboxFilter(@StringRes val label: Int, val primary: Boolean) {
    ALL(R.string.filter_all, true),
    UNREAD(R.string.filter_unread, true),
    REVIEWS(R.string.filter_reviews, true),
    MENTIONS(R.string.filter_mentions, true),
    ASSIGNED(R.string.filter_assigned, true),
    MINE(R.string.filter_mine, false),
    CI(R.string.filter_ci, false),
    WATCHING(R.string.filter_watching, false),
    SNOOZED(R.string.filter_snoozed, false),
}

/** A titled group of rows. [title] is either a string resource or a repository name. */
data class Section(@StringRes val titleRes: Int?, val title: String?, val items: List<Notification>)

data class InboxState(
    val sections: List<Section> = emptyList(),
    val filter: InboxFilter = InboxFilter.ALL,
    val counts: Map<InboxFilter, Int> = emptyMap(),
    val unread: Int = 0,
    /** Every shown notification regardless of filter, newest first (for the dashboard). */
    val active: List<Notification> = emptyList(),
    val fetchedAt: Long? = null,
    val stale: Staleness? = null,
    val loading: Boolean = false,
    val loadedOnce: Boolean = false,
    val problem: Problem? = null,
)

class InboxViewModel : ViewModel() {
    private val graph = AppGraph

    private data class Local(
        val loaded: Loaded<List<Notification>>? = null,
        val filter: InboxFilter = InboxFilter.ALL,
        val loading: Boolean = false,
        val problem: Problem? = null,
        /** Changed here but maybe not yet on GitHub, or GitHub's cached answer is older. */
        val read: Set<String> = emptySet(),
        val done: Set<String> = emptySet(),
    )

    private val local = MutableStateFlow(Local())
    private var job: Job? = null

    val state: StateFlow<InboxState> = combine(local, graph.outbox.state, graph.snoozes.state, graph.settings.state) { l, outbox, _, settings ->
        val pendingDone = outbox.filter { it.kind == Outbox.Kind.DONE }.mapNotNull { it.threadId }.toSet()
        val pendingRead = outbox.filter { it.kind == Outbox.Kind.READ }.mapNotNull { it.threadId }.toSet()
        val all = l.loaded?.value.orEmpty()
            .filter { it.id !in l.done && it.id !in pendingDone }
            .map { if (it.unread && (it.id in l.read || it.id in pendingRead)) it.copy(unread = false) else it }
            .sortedByDescending { it.updatedAt }
        val snoozed = all.filter(graph.snoozes::isSnoozed)
        val active = (all - snoozed.toSet()).let { list -> if (settings.showRead) list else list.filter { it.unread } }
        fun pick(f: InboxFilter): List<Notification> = when (f) {
            InboxFilter.ALL -> active
            InboxFilter.UNREAD -> active.filter { it.unread }
            InboxFilter.REVIEWS -> active.filter { it.reason == Reason.REVIEW_REQUESTED }
            InboxFilter.MENTIONS -> active.filter { it.reason == Reason.MENTION }
            InboxFilter.ASSIGNED -> active.filter { it.reason == Reason.ASSIGN }
            InboxFilter.MINE -> active.filter { it.reason == Reason.AUTHOR }
            InboxFilter.CI -> active.filter { it.reason == Reason.CI }
            InboxFilter.WATCHING -> active.filter { it.reason == Reason.SUBSCRIBED || it.reason == Reason.OTHER }
            InboxFilter.SNOOZED -> snoozed
        }
        val shown = pick(l.filter)
        val sections = when (settings.grouping) {
            Grouping.NONE -> listOf(Section(null, null, shown))
            Grouping.REPOSITORY -> shown.groupBy { it.repository }.map { (repo, items) -> Section(null, repo, items) }
            Grouping.NEEDS_YOU -> {
                val (needs, rest) = shown.partition { it.reason.needsYou }
                listOfNotNull(
                    needs.takeIf { it.isNotEmpty() }?.let { Section(R.string.section_needs_you, null, it) },
                    rest.takeIf { it.isNotEmpty() }?.let { Section(R.string.section_rest, null, it) },
                )
            }
        }.filter { it.items.isNotEmpty() }
        InboxState(
            sections = sections,
            filter = l.filter,
            counts = InboxFilter.entries.associateWith { f -> pick(f).count { it.unread || f == InboxFilter.SNOOZED } },
            unread = active.count { it.unread },
            active = active,
            fetchedAt = l.loaded?.fetchedAt,
            stale = l.loaded?.stale,
            loading = l.loading,
            loadedOnce = l.loaded != null || l.problem != null,
            problem = l.problem,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, InboxState())

    init {
        viewModelScope.launch {
            graph.session.state.collect {
                local.value = Local(filter = local.value.filter)
                if (it != Session.Kind.SIGNED_OUT) load(refresh = false)
            }
        }
        // Back online with an old copy on screen: ask again.
        viewModelScope.launch {
            graph.connectivity.state.map { it.online }.distinctUntilChanged().drop(1).filter { it }.collect {
                if (local.value.loaded?.stale != null || local.value.problem != null) load(refresh = true)
            }
        }
    }

    fun setFilter(filter: InboxFilter) = local.update { it.copy(filter = filter) }

    fun load(refresh: Boolean) {
        if (graph.session.state.value == Session.Kind.SIGNED_OUT) return
        job?.cancel()
        local.update { it.copy(loading = true, problem = null) }
        job = viewModelScope.launch {
            try {
                val loaded = if (graph.session.demo) {
                    Loaded(local.value.loaded?.value ?: Demo.notifications(), System.currentTimeMillis(), null)
                } else {
                    graph.outbox.flush()
                    val own = graph.api.notifications(includeRead = true, refresh = refresh)
                    val others = otherAccounts()
                    if (others.isEmpty()) own else {
                        // The other accounts load alongside; one that fails is left out, not the inbox.
                        val theirs = others.map { login ->
                            async { runCatching { graph.apiFor(login).notifications(includeRead = true, refresh = refresh).value.map { it.copy(account = login) } }.getOrDefault(emptyList()) }
                        }.awaitAll().flatten()
                        own.copy(value = (own.value + theirs).sortedByDescending { it.updatedAt })
                    }
                }
                graph.snoozes.prune(loaded.value)
                // Read locally and confirmed by GitHub: no need to remember it any more.
                val confirmedRead = loaded.value.filter { !it.unread }.map { it.id }.toSet()
                local.update { it.copy(loaded = loaded, loading = false, read = it.read - confirmedRead) }
                if (loaded.stale == null) shade()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loading = false, problem = e.problem(graph.context)) }
            }
        }
    }

    /** The other signed-in accounts whose notifications join this inbox. */
    private fun otherAccounts(): List<String> {
        if (!graph.settings.value.combinedInbox) return emptyList()
        val active = graph.session.active.value
        return graph.session.accounts.value.filter { it != active && it != Session.UNKNOWN }
    }

    private val undoMillis get() = graph.settings.value.undoSeconds * 1000L

    /**
     * Keeps the notification shade in step with the inbox: a thread read, done, snoozed or muted
     * here should not wait in the shade until the next background check.
     */
    private fun shade() {
        if (graph.session.demo) return
        val s = local.value
        val loaded = s.loaded?.value ?: return
        val unread = loaded.filter { it.unread && it.id !in s.read && it.id !in s.done && !graph.snoozes.isSnoozed(it) }.mapTo(HashSet()) { it.id }
        Notifier(graph.context).keepOnly(unread)
    }

    fun done(item: Notification) {
        local.update { it.copy(done = it.done + item.id) }
        val pending = if (graph.session.demo) null else graph.outbox.add(Outbox.Kind.DONE, undoMillis, threadId = item.id, account = item.account)
        val undo = {
            // Too late once it has been sent: GitHub cannot bring a thread back from done.
            if (pending == null || graph.outbox.cancel(pending.id) != null) local.update { it.copy(done = it.done - item.id) }
            else Snacks.show(Snack(R.string.too_late_to_undo))
        }
        if (graph.session.demo || undoMillis > 0) Snacks.show(Snack(R.string.snack_done, action = R.string.undo, onAction = { undo() }))
        shade()
    }

    fun read(item: Notification) {
        if (!item.unread) return
        local.update { it.copy(read = it.read + item.id) }
        // GitHub cannot mark a thread unread again, so there is nothing to undo.
        if (!graph.session.demo) graph.outbox.add(Outbox.Kind.READ, 0, threadId = item.id, account = item.account)
        shade()
    }

    fun snooze(item: Notification, until: Long) {
        graph.snoozes.snooze(item, until)
        Snacks.show(Snack(R.string.snack_snoozed, listOf(clock(graph.context, until)), R.string.undo) { graph.snoozes.wake(item.id) })
        shade()
    }

    fun wake(item: Notification) = graph.snoozes.wake(item.id)

    /** Done for several at once, with one undo for all of them. */
    fun done(items: List<Notification>) {
        if (items.isEmpty()) return
        val ids = items.map { it.id }.toSet()
        local.update { it.copy(done = it.done + ids) }
        val pending = if (graph.session.demo) emptyList() else items.map { graph.outbox.add(Outbox.Kind.DONE, undoMillis, threadId = it.id, account = it.account) }
        val undo = {
            val cancelled = pending.mapNotNull { graph.outbox.cancel(it.id)?.threadId }.toSet()
            val back = if (graph.session.demo) ids else cancelled
            local.update { it.copy(done = it.done - back) }
            if (back.size < ids.size) Snacks.show(Snack(R.string.too_late_to_undo))
        }
        Snacks.show(Snack(R.plurals.snack_done_many, action = R.string.undo, onAction = { undo() }, quantity = items.size))
        shade()
    }

    fun read(items: List<Notification>) {
        val unread = items.filter { it.unread }
        if (unread.isEmpty()) return
        unread.forEach { read(it) }
        Snacks.show(Snack(R.plurals.snack_read_many, quantity = unread.size))
    }

    fun snooze(items: List<Notification>, until: Long) {
        items.forEach { graph.snoozes.snooze(it, until) }
        Snacks.show(Snack(R.string.snack_snoozed, listOf(clock(graph.context, until)), R.string.undo) { items.forEach { graph.snoozes.wake(it.id) } })
        shade()
    }

    /**
     * Mute: GitHub stops sending anything about these threads, and they leave the inbox.
     * It is GitHub's "ignore" subscription, the same as "Unsubscribe" on the website.
     */
    fun mute(items: List<Notification>) {
        if (items.isEmpty()) return
        val ids = items.map { it.id }.toSet()
        local.update { it.copy(done = it.done + ids) }
        val pending = if (graph.session.demo) emptyList() else items.flatMap {
            listOf(
                graph.outbox.add(Outbox.Kind.REQUEST, undoMillis, method = "PUT", path = "/notifications/threads/${it.id}/subscription", body = """{"ignored":true}""", account = it.account),
                graph.outbox.add(Outbox.Kind.DONE, undoMillis, threadId = it.id, account = it.account),
            )
        }
        val undo = {
            pending.forEach { graph.outbox.cancel(it.id) }
            local.update { it.copy(done = it.done - ids) }
        }
        Snacks.show(Snack(R.plurals.snack_muted, action = R.string.undo, onAction = { undo() }, quantity = items.size))
        shade()
    }
}
