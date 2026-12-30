package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.core.SubjectKind
import io.github.professorengineergit.tentako.background.checkNow
import io.github.professorengineergit.tentako.background.BackgroundSync
import io.github.professorengineergit.tentako.widget.Widgets
import kotlinx.coroutines.currentCoroutineContext
import io.github.professorengineergit.tentako.core.SavedOnly
import io.github.professorengineergit.tentako.core.SavedFirst
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.background.Notifier
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.Importance
import io.github.professorengineergit.tentako.core.Staleness
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Demo
import io.github.professorengineergit.tentako.data.DoneThreads
import io.github.professorengineergit.tentako.data.Grouping
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.Snoozes
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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

/** title is [titleRes] or a repo name */
data class Section(@StringRes val titleRes: Int?, val title: String?, val items: List<Notification>)

data class InboxState(
    val sections: List<Section> = emptyList(),
    val filter: InboxFilter = InboxFilter.ALL,
    val counts: Map<InboxFilter, Int> = emptyMap(),
    val unread: Int = 0,
    /** ignores the filter, for the dashboard */
    val active: List<Notification> = emptyList(),
    /** all that are not done, read and snoozed ones too */
    val listed: List<Notification> = emptyList(),
    val snoozed: Set<String> = emptySet(),
    /** thread id -> back at */
    val snoozedUntil: Map<String, Long> = emptyMap(),
    /** GitHub has older ones that are not loaded */
    val cut: Boolean = false,
    val fetchedAt: Long? = null,
    val stale: Staleness? = null,
    val loading: Boolean = false,
    val loadedOnce: Boolean = false,
    val problem: Problem? = null,
    /** other accounts whose notifications could not be loaded */
    val missing: List<String> = emptyList(),
) {
    /** the entry of a thread, of the account that is active */
    fun entryOf(repository: String, number: Int): Notification? =
        listed.firstOrNull { it.account == null && it.number == number && it.repository.equals(repository, ignoreCase = true) }

    fun discussionOf(repository: String, number: Int, title: String): Notification? = listed.firstOrNull {
        it.account == null && it.kind == SubjectKind.DISCUSSION && it.repository.equals(repository, ignoreCase = true) && (it.number == number || it.number == null && it.title.trim() == title.trim())
    }

    fun isSnoozed(item: Notification): Boolean = item.id in snoozed
}

/**
 * Local marks GitHub's list may not have yet, thread id -> state of the thread they were made for.
 * Something newer in the thread and the mark no longer counts.
 */
internal fun Map<String, Long>.covers(item: Notification): Boolean = this[item.id]?.let { item.updatedAt <= it } == true

/** later pages can repeat a thread when something new came in between */
internal fun mergeInbox(own: List<Notification>, others: Collection<List<Notification>>): List<Notification> =
    (own + others.flatten()).distinctBy { it.id }.sortedByDescending { it.updatedAt }

/** What is read doesn't wait for anyone any more. Months old mentions stayed on top of today's answers, so it goes below, by time */
internal fun byNeed(items: List<Notification>, login: String?): List<Section> {
    val (unread, read) = items.partition { it.unread }
    val tiers = unread.groupBy { Importance.tier(it, login) }
    return listOf(
        Section(R.string.section_needs_you, null, tiers[Importance.Tier.NEEDS_YOU].orEmpty()),
        Section(R.string.section_yours, null, tiers[Importance.Tier.YOURS].orEmpty()),
        // bots last within the rest
        Section(R.string.section_rest, null, tiers[Importance.Tier.REST].orEmpty().sortedBy { Importance.isBot(it) }),
        Section(R.string.section_read, null, read),
    )
}

class InboxViewModel : ViewModel() {
    private val graph = AppGraph

    private data class Local(
        val own: Loaded<List<Notification>>? = null,
        val others: Map<String, List<Notification>> = emptyMap(),
        val missing: List<String> = emptyList(),
        /** shown from the saved copy because GitHub did not answer */
        val old: Set<String> = emptySet(),
        val filter: InboxFilter = InboxFilter.ALL,
        val loading: Boolean = false,
        val problem: Problem? = null,
        /** read here up to that activity, but GitHub may not know yet (or its cached answer is older) */
        val read: Map<String, Long> = emptyMap(),
        /** demo only, real ones are in [DoneThreads] */
        val demoDone: Set<String> = emptySet(),
    ) {
        val items: List<Notification> = mergeInbox(own?.value.orEmpty(), others.values)
    }

    private val local = MutableStateFlow(Local())
    // goes up when a snooze runs out
    private val woken = MutableStateFlow(0)
    private var job: Job? = null
    private var askedAt = 0L

    val state: StateFlow<InboxState> = combine(
        local, graph.outbox.state, combine(graph.snoozes.state, woken) { untils, _ -> untils }, graph.settings.state, graph.doneThreads.state,
    ) { l, outbox, untils, settings, done ->
        // refused ones did not work, their threads are back
        fun waiting(kind: Outbox.Kind) = outbox.filter { it.kind == kind && it.error == null && it.threadId != null }.associate { it.threadId!! to it.createdAt }
        val pendingDone = waiting(Outbox.Kind.DONE)
        val pendingRead = waiting(Outbox.Kind.READ)
        val all = l.items
            .filter { it.id !in l.demoDone && !pendingDone.covers(it) && !DoneThreads.isDone(done, it) }
            .map { if (it.unread && (l.read.covers(it) || pendingRead.covers(it))) it.copy(unread = false) else it }
        val snoozed = all.filter(graph.snoozes::isSnoozed)
        val active = (all - snoozed.toSet()).let { list -> if (settings.showRead) list else list.filter { it.unread } }
        fun pick(f: InboxFilter): List<Notification> = when (f) {
            InboxFilter.ALL -> active
            InboxFilter.UNREAD -> active.filter { it.unread }
            InboxFilter.REVIEWS -> active.filter { it.reason == Reason.REVIEW_REQUESTED }
            InboxFilter.MENTIONS -> active.filter { it.reason == Reason.MENTION }
            InboxFilter.ASSIGNED -> active.filter { it.reason == Reason.ASSIGN }
            InboxFilter.MINE -> active.filter { it.reason == Reason.AUTHOR || it.reason == Reason.COMMENT }
            InboxFilter.CI -> active.filter { it.reason == Reason.CI }
            InboxFilter.WATCHING -> active.filter { it.reason == Reason.SUBSCRIBED || it.reason == Reason.OTHER }
            InboxFilter.SNOOZED -> snoozed
        }
        val shown = pick(l.filter)
        val sections = when (settings.grouping) {
            Grouping.NONE -> listOf(Section(null, null, shown))
            Grouping.REPOSITORY -> shown.groupBy { it.repository }.map { (repo, items) -> Section(null, repo, items) }
            Grouping.NEEDS_YOU -> byNeed(shown, graph.session.login)
        }.filter { it.items.isNotEmpty() }
        InboxState(
            sections = sections,
            filter = l.filter,
            counts = InboxFilter.entries.associateWith { f -> pick(f).count { it.unread || f == InboxFilter.SNOOZED } },
            unread = active.count { it.unread },
            active = active,
            listed = all,
            snoozed = snoozed.mapTo(HashSet()) { it.id },
            snoozedUntil = untils,
            cut = (l.others.values + listOf(l.own?.value.orEmpty())).any { it.size >= LIST_LIMIT },
            fetchedAt = l.own?.fetchedAt,
            stale = l.own?.stale,
            loading = l.loading,
            loadedOnce = l.own != null || l.problem != null,
            problem = l.problem,
            missing = l.missing,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, InboxState())

    init {
        viewModelScope.launch {
            graph.session.state.collect {
                local.value = Local(filter = local.value.filter)
                if (it == Session.Kind.ACCOUNT || it == Session.Kind.DEMO) load(refresh = false)
            }
        }
        // back online with stale data, refetch
        viewModelScope.launch {
            graph.connectivity.state.map { it.online }.distinctUntilChanged().drop(1).filter { it }.collect {
                val l = local.value
                if (l.own?.stale != null || l.problem != null || l.missing.isNotEmpty()) load(refresh = true)
            }
        }
        // a snoozed thread is back at its time, not at the next refresh
        viewModelScope.launch {
            combine(graph.snoozes.state, woken) { untils, _ -> untils.values.filter { it > System.currentTimeMillis() }.minOrNull() }.collectLatest { next ->
                if (next == null) return@collectLatest
                delay(next - System.currentTimeMillis() + 50)
                woken.update { it + 1 }
            }
        }
        viewModelScope.launch {
            var refused = emptySet<String>()
            graph.outbox.state.collect { items ->
                refused = bringBackRefused(items, refused)
            }
        }
    }

    /** GitHub said no: done and read did not happen. A retry hides them again. @return ids of the refused ones */
    private fun bringBackRefused(items: List<Outbox.Pending>, before: Set<String>): Set<String> {
        val marks = items.filter { (it.kind == Outbox.Kind.DONE || it.kind == Outbox.Kind.READ) && it.threadId != null }
        val refused = marks.filter { it.error != null }
        refused.filter { it.id !in before }.forEach { item ->
            if (item.kind == Outbox.Kind.DONE) graph.doneThreads.remove(setOf(item.threadId!!))
            else local.update { it.copy(read = it.read - item.threadId!!) }
        }
        marks.filter { it.error == null && it.id in before }.forEach { item ->
            val thread = local.value.items.firstOrNull { it.id == item.threadId } ?: return@forEach
            if (item.kind == Outbox.Kind.DONE) hide(listOf(thread)) else local.update { it.copy(read = it.read + (thread.id to thread.updatedAt)) }
        }
        return refused.mapTo(HashSet()) { it.id }
    }

    fun setFilter(filter: InboxFilter) = local.update { it.copy(filter = filter) }

    /** while the app is open: ask as often as GitHub allows, nothing on screen moves unless something is new */
    fun poll() {
        // nothing yet: the first load failed, so try again
        val at = local.value.own?.fetchedAt ?: askedAt
        if (job?.isActive == true || System.currentTimeMillis() - at < pollMs) return
        load(refresh = true, quiet = true)
    }

    val pollMs: Long get() = graph.api.pollIntervalSeconds.coerceAtLeast(60) * 1000L

    /** without [refresh] nothing happens while a load is on its way. [quiet]: no spinner, and a failure changes nothing */
    fun load(refresh: Boolean, quiet: Boolean = false) {
        if (graph.session.state.value == Session.Kind.SIGNED_OUT) return
        if (!refresh && job?.isActive == true) return
        job?.cancel()
        askedAt = System.currentTimeMillis()
        val before = local.value.items
        if (!quiet) local.update { it.copy(loading = true, problem = null) }
        job = viewModelScope.launch {
            try {
                if (graph.session.demo) {
                    val items = local.value.own?.value ?: Demo.notifications().also(::seedDemo)
                    local.update { it.copy(own = Loaded(items, System.currentTimeMillis(), null), loading = false) }
                    return@launch
                }
                val others = otherAccounts()
                coroutineScope {
                    // each shows as soon as it is here, one that fails keeps what it had
                    others.forEach { login ->
                        launch {
                            val theirs = try {
                                graph.apiFor(login).notifications(includeRead = true, refresh = refresh).let { a -> a.copy(value = a.value.map { it.copy(account = login) }) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                            local.update {
                                if (theirs == null) it.copy(missing = (it.missing + login).distinct()) else it.copy(
                                    others = it.others + (login to theirs.value), missing = it.missing - login, old = if (theirs.stale == null) it.old - login else it.old + login,
                                )
                            }
                        }
                    }
                    SavedFirst.run(refresh, load = ::fetch) { own ->
                        // GitHub confirmed it, stop tracking locally
                        val confirmedRead = own.value.filter { !it.unread }.map { it.id }.toSet()
                        local.update { it.copy(own = newer(it.own, own), others = it.others.filterKeys(others::contains), missing = it.missing.filter(others::contains), read = it.read - confirmedRead) }
                    }
                }
                local.update { it.copy(loading = false, problem = null) }
                val l = local.value
                // an entry that is missing only tells something when the lists are whole
                val whole = l.missing.isEmpty() && l.old.isEmpty() && graph.session.accounts.value.count { it != Session.UNKNOWN } <= others.size + 1 &&
                    (l.others.values + listOf(l.own?.value.orEmpty())).none { it.size >= LIST_LIMIT }
                val complete = buildSet {
                    l.own?.takeIf { it.stale == null && it.value.size < LIST_LIMIT }?.let { graph.session.account?.let(::add) }
                    l.others.forEach { (account, items) -> if (account !in l.missing && account !in l.old && items.size < LIST_LIMIT) add(account) }
                }
                graph.snoozes.prune(l.items, complete)
                doneForGood(l.items.filter { (it.account ?: graph.session.account) in complete })
                if (l.own?.stale == null) {
                    shade(whole, complete)
                    Widgets.onInboxLoaded()
                }
                if (!quiet || l.items != before) states(l)
                // the check knows what is worth a notification and what was announced already
                if (graph.settings.value.backgroundMinutes > 0 && Arrivals.any(before, l.items)) BackgroundSync.checkNow(graph.context, releases = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { if (quiet) it.copy(loading = false) else it.copy(loading = false, problem = e.problem(graph.context)) }
            }
        }
    }

    /** marked as done here, but GitHub doesn't know */
    private fun doneForGood(items: List<Notification>) {
        val waiting = graph.outbox.state.value.filter { it.kind == Outbox.Kind.DONE }.mapNotNullTo(HashSet()) { it.threadId }
        val again = graph.doneThreads.unsettled(items, waiting)
        if (again.isNotEmpty()) graph.outbox.together { again.forEach { graph.outbox.add(Outbox.Kind.DONE, 0, threadId = it.id, account = it.account) } }
    }

    private suspend fun fetch(refresh: Boolean): Loaded<List<Notification>> {
        // what waits goes first, or the answer is older than what is on screen. The saved list needs no waiting.
        // sending belongs to the app, not to this screen: leaving must never cut a send in half
        val asking = currentCoroutineContext()[SavedOnly] == null
        if (asking && graph.outbox.state.value.any { it.error == null }) withTimeoutOrNull(10_000) { graph.scope.launch { graph.outbox.flush() }.join() }
        return graph.api.notifications(includeRead = true, refresh = refresh)
    }

    // beside the list, it must not wait for this
    private fun states(l: Local) {
        viewModelScope.launch { ThreadStates.load(graph.api, l.own?.value.orEmpty(), "inbox:states") }
        l.others.forEach { (login, items) -> viewModelScope.launch { ThreadStates.load(graph.apiFor(login), items, "inbox:states:$login") } }
    }

    private fun seedDemo(items: List<Notification>) = items.forEach { item ->
        val number = item.number ?: return@forEach
        val thread = Demo.thread(item.repository, number, item.title)
        ThreadSeeds.put(item.repository, number, ThreadSeed(item.title, thread.state, thread.isPullRequest, thread.author))
    }

    private fun otherAccounts(): List<String> {
        if (!graph.settings.value.combinedInbox) return emptyList()
        val active = graph.session.active.value
        return graph.session.accounts.value.filter { it != active && it != Session.UNKNOWN }
    }

    private val undoMillis get() = graph.settings.value.undoSeconds * 1000L

    /** keep the notification shade in sync instead of waiting for the next background check. what is not in the list is gone, when it is the [whole] one or [complete] for that account */
    private fun shade(whole: Boolean = false, complete: Set<String> = emptySet()) {
        if (graph.session.demo) return
        val s = local.value
        if (s.own == null) return
        val (unread, other) = s.items.partition { it.unread && !s.read.covers(it) && !graph.doneThreads.hides(it) && !graph.snoozes.isSnoozed(it) }
        val notifier = Notifier(graph.context)
        if (whole) return notifier.keepOnly(unread.mapTo(HashSet()) { it.id })
        if (complete.isNotEmpty()) notifier.keepOnly(unread.mapTo(HashSet()) { it.id }, complete)
        // threads of accounts that are not in the list keep theirs
        other.forEach { notifier.cancel(it.id) }
        notifier.updateSummary(silent = true, removed = other.map { it.id })
    }

    private fun hide(items: List<Notification>) {
        if (graph.session.demo) local.update { it.copy(demoDone = it.demoDone + items.map { i -> i.id }) }
        else graph.doneThreads.add(items.associate { it.id to it.updatedAt })
    }

    /** real ones come back when the outbox cancels them */
    private fun unhideDemo(ids: Set<String>) = local.update { it.copy(demoDone = it.demoDone - ids) }

    fun done(item: Notification) = done(listOf(item))

    fun read(item: Notification) {
        if (!item.unread) return
        local.update { it.copy(read = it.read + (item.id to item.updatedAt)) }
        // GitHub can't mark unread again, nothing to undo
        if (!graph.session.demo) graph.outbox.add(Outbox.Kind.READ, 0, threadId = item.id, account = item.account)
        shade()
    }

    fun snooze(item: Notification, until: Long) {
        graph.snoozes.snooze(item, until)
        Snacks.show(snoozed(until) { graph.snoozes.wake(item.id) })
        shade()
    }

    /** back in the inbox before its time */
    fun wake(items: List<Notification>) {
        val before = items.mapNotNull { item -> graph.snoozes.state.value[item.id]?.let { item to it } }
        if (before.isEmpty()) return
        before.forEach { (item, _) -> graph.snoozes.wake(item.id) }
        Snacks.show(Snack(R.plurals.snack_woken, action = R.string.undo, quantity = before.size) { before.forEach { (item, until) -> graph.snoozes.snooze(item, until) } })
    }

    /** what the message on show takes back: id in the outbox (demo: of the thread) */
    private class Round(val snack: Snack, val ids: Set<String>)

    private var round: Round? = null

    /** one undo for all, and for the ones done just before while their message still shows */
    fun done(items: List<Notification>) {
        if (items.isEmpty()) return
        hide(items)
        val demo = graph.session.demo
        val sent = if (demo) items.map { it.id } else graph.outbox.together { items.map { graph.outbox.add(Outbox.Kind.DONE, undoMillis, threadId = it.id, account = it.account).id } }
        if (demo || undoMillis > 0) {
            val before = round?.takeIf { it.snack === Snacks.current.value?.snack }?.ids.orEmpty()
            // the earlier ones wait as long as the message that takes them back
            val ids = (if (demo || before.isEmpty()) before else graph.outbox.hold(before, undoMillis)) + sent
            val undo = {
                round = null
                if (demo) unhideDemo(ids)
                // too late once sent, GitHub can't undo done
                else if (ids.count { graph.outbox.cancel(it) != null } < ids.size) Snacks.show(Snack(R.string.too_late_to_undo))
            }
            val snack = if (ids.size == 1) Snack(R.string.snack_done, action = R.string.undo, onAction = undo)
            else Snack(R.plurals.snack_done_many, action = R.string.undo, onAction = undo, quantity = ids.size)
            round = Round(snack, ids)
            Snacks.show(snack)
        } else if (items.size > 1) Snacks.show(Snack(R.plurals.snack_done_many, quantity = items.size))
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
        Snacks.show(snoozed(until) { items.forEach { graph.snoozes.wake(it.id) } })
        shade()
    }

    /** GitHub's "ignore" subscription (= Unsubscribe on the web). Threads leave the inbox */
    fun mute(items: List<Notification>) {
        if (items.isEmpty()) return
        val ids = items.map { it.id }.toSet()
        hide(items)
        val pending = if (graph.session.demo) emptyList() else graph.outbox.together { items.flatMap {
            listOf(
                graph.outbox.add(Outbox.Kind.REQUEST, undoMillis, method = "PUT", path = "/notifications/threads/${it.id}/subscription", body = """{"ignored":true}""", account = it.account),
                graph.outbox.add(Outbox.Kind.DONE, undoMillis, threadId = it.id, account = it.account),
            )
        } }
        val undo = {
            // the done goes first: without it the thread would leave although its mute was taken back
            val late = pending.reversed().count { graph.outbox.cancel(it.id) == null }
            unhideDemo(ids)
            if (late > 0) Snacks.show(Snack(R.string.too_late_to_undo))
        }
        Snacks.show(Snack(R.plurals.snack_muted, action = if (graph.session.demo || undoMillis > 0) R.string.undo else null, onAction = { undo() }, quantity = items.size))
        shade()
    }

    internal companion object {
        // three pages of 50
        const val LIST_LIMIT = 150
    }
}

internal object Arrivals {
    /** something unread is there that was not, or that moved on */
    fun any(before: List<Notification>, now: List<Notification>): Boolean {
        val known = before.filter { it.unread }.associate { (it.account to it.id) to it.updatedAt }
        return now.any { it.unread && known[it.account to it.id].let { at -> at == null || at < it.updatedAt } }
    }
}

private fun snoozed(until: Long, undo: () -> Unit) =
    if (until == Snoozes.UNTIL_NEWS) Snack(R.string.snack_snoozed_news, action = R.string.undo, onAction = undo)
    else Snack(R.string.snack_snoozed, listOf(backAt(AppGraph.context, until)), R.string.undo, onAction = undo)
