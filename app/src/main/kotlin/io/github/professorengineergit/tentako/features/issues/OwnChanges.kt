package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.Comment
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Label
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.core.WorkItem
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.features.pulls.Change as PullChange
import io.github.professorengineergit.tentako.features.pulls.PullsOutbox
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** our own changes that loaded data may not contain yet. [waiting] are in the outbox, [delivered] reached GitHub lately */
data class OwnChanges(
    val waiting: List<Outbox.Pending> = emptyList(),
    val delivered: List<Freshness.Delivered> = emptyList(),
) {
    /** in order, without refused ones. data from before [fetchedAt] also lacks what was delivered after it */
    fun since(fetchedAt: Long): List<Outbox.Pending> =
        (delivered.filter { it.at >= fetchedAt }.map { it.item } + waiting.filter { it.error == null }).distinctBy { it.id }.sortedBy { it.createdAt }

    companion object {
        val flow: Flow<OwnChanges> get() = combine(AppGraph.outbox.state, Freshness.recent, ::OwnChanges)
        val now: OwnChanges get() = OwnChanges(AppGraph.outbox.state.value, Freshness.recent.value)
    }
}

fun Outbox.Pending.isFor(repository: String, number: Int): Boolean =
    (this.repository == repository && this.number == number) || PullsOutbox.change(this) != null && tag.orEmpty().endsWith(":$repository#$number")

/** open or closed once this is sent, null = does not change that. Close and reopen exist as own kinds and as [Change] */
fun Outbox.Pending.nextState(): ItemState? = when (kind) {
    Outbox.Kind.CLOSE -> ItemState.CLOSED
    Outbox.Kind.CLOSE_NOT_PLANNED -> ItemState.NOT_PLANNED
    Outbox.Kind.REOPEN -> ItemState.OPEN
    Outbox.Kind.REQUEST -> when (val change = Change.fromTag(tag)) {
        is Change.Close -> if (change.reason == "completed" || change.reason.isEmpty()) ItemState.CLOSED else ItemState.NOT_PLANNED
        is Change.Reopen -> ItemState.OPEN
        null -> ItemState.MERGED.takeIf { PullsOutbox.change(this) == PullChange.MERGE }
        else -> null
    }
    else -> null
}

fun List<Outbox.Pending>.stateOf(repository: String, number: Int): ItemState? =
    filter { it.isFor(repository, number) }.mapNotNull { it.nextState() }.lastOrNull()

fun Change.applyTo(thread: Thread): Thread = when (this) {
    is Change.EditThread -> thread.copy(title = title ?: thread.title, body = body?.let { TaskList.follow(thread.body, thread.written, it) } ?: thread.body, raw = body ?: thread.raw)
    is Change.EditComment -> thread.copy(comments = thread.comments.map { if (it.id == commentId) it.copy(body = TaskList.follow(it.body, it.written, body), raw = body, edited = true) else it })
    is Change.DeleteComment -> thread.copy(comments = thread.comments.filterNot { it.id == commentId })
    is Change.SetLabels -> thread.copy(labels = labels.mapIndexed { i, name -> thread.labels.firstOrNull { it.name == name } ?: Label(name, colors.getOrElse(i) { "888888" }) })
    is Change.AddLabels -> thread.copy(labels = thread.labels + labels.filter { n -> thread.labels.none { it.name.equals(n, true) } }.map { Label(it, colorOf(it)) })
    is Change.RemoveLabel -> thread.copy(labels = thread.labels.filterNot { it.name.equals(label, true) })
    is Change.Lock -> thread.copy(locked = true)
    is Change.Unlock -> thread.copy(locked = false)
    else -> thread
}

/** [me] signs a comment that was sent but not loaded yet */
fun OwnChanges.applyTo(thread: Thread, fetchedAt: Long, me: String?): Thread {
    val mine = since(fetchedAt).filter { it.isFor(thread.repository, thread.number) }
    if (mine.isEmpty()) return thread
    val sent = delivered.filter { it.at >= fetchedAt }.map { it.item.id }.toSet()
    return mine.fold(thread) { t, item ->
        when {
            item.kind == Outbox.Kind.COMMENT && item.id in sent && me != null &&
                t.comments.none { it.author == me && it.body.trim() == item.body?.trim() && it.createdAt >= item.createdAt - 60_000 } ->
                t.copy(comments = t.comments + Comment(me, item.body.orEmpty(), item.createdAt))
            else -> {
                val next = item.nextState()
                if (next != null) t.copy(state = next) else Change.fromTag(item.tag)?.applyTo(t) ?: t
            }
        }
    }
}

fun OwnChanges.applyTo(row: IssueRow, fetchedAt: Long): IssueRow =
    since(fetchedAt).filter { it.isFor(row.repository, row.number) }.fold(row) { r, item ->
        val next = item.nextState()
        if (next != null) r.copy(state = next) else when (val change = Change.fromTag(item.tag)) {
            is Change.EditThread -> r.copy(title = change.title ?: r.title, body = change.body ?: r.body)
            is Change.SetLabels -> r.copy(labels = change.labels.mapIndexed { i, n -> r.labels.firstOrNull { it.name == n } ?: LabelInfo(n, change.colors.getOrElse(i) { "888888" }) })
            is Change.AddLabels -> r.copy(labels = r.labels + change.labels.filter { n -> r.labels.none { it.name.equals(n, true) } }.map { LabelInfo(it, change.colorOf(it)) })
            is Change.RemoveLabel -> r.copy(labels = r.labels.filterNot { it.name.equals(change.label, true) })
            is Change.SetAssignees -> r.copy(assignees = change.logins.map(Change::avatarOf))
            is Change.AddAssignees -> r.copy(assignees = (r.assignees + change.logins.map(Change::avatarOf)).distinctBy { it.login })
            is Change.RemoveAssignees -> r.copy(assignees = r.assignees.filterNot { it.login in change.logins })
            is Change.SetMilestone -> r.copy(milestone = change.title.takeIf { change.milestone != null })
            is Change.Lock -> r.copy(locked = true)
            is Change.Unlock -> r.copy(locked = false)
            else -> r
        }
    }

fun OwnChanges.applyTo(item: WorkItem, fetchedAt: Long): WorkItem =
    since(fetchedAt).filter { it.isFor(item.repository, item.number) }.fold(item) { w, p ->
        val next = p.nextState()
        if (next != null) w.copy(state = next) else (Change.fromTag(p.tag) as? Change.EditThread)?.title?.let { w.copy(title = it) } ?: w
    }

// GitHub's search shows a change some seconds after it was made
private const val SEARCH_LAG = 60_000L

/** search results with our own changes in them. A changed row for which [keep] says no is left out */
fun OwnChanges.over(rows: List<IssueRow>, fetchedAt: Long, keep: (before: IssueRow, now: IssueRow) -> Boolean): List<IssueRow> {
    val from = fetchedAt - SEARCH_LAG
    if (since(from).isEmpty()) return rows
    return rows.mapNotNull { row ->
        val now = applyTo(row, from)
        if (gone(row.repository, row.number, from) || now !== row && !keep(row, now)) null else now
    }
}

/** the same for searches across repositories. With [openOnly] what was closed since drops out */
fun OwnChanges.over(items: List<WorkItem>, fetchedAt: Long, openOnly: Boolean = true): List<WorkItem> {
    val from = fetchedAt - SEARCH_LAG
    if (since(from).isEmpty()) return items
    return items.mapNotNull { item ->
        val now = applyTo(item, from)
        if (gone(item.repository, item.number, from) || openOnly && now !== item && now.state != ItemState.OPEN && now.state != ItemState.DRAFT) null else now
    }
}

/** transferred or deleted, does not belong in a list any more */
fun OwnChanges.gone(repository: String, number: Int, fetchedAt: Long): Boolean =
    since(fetchedAt).any { it.isFor(repository, number) && Change.fromTag(it.tag).let { c -> c is Change.Transfer || c is Change.DeleteIssue } }

/** pinned issues of [repository]. When [loaded] was asked is not known, our own word counts as long as it is remembered */
fun OwnChanges.pins(repository: String, loaded: Set<Int>): Set<Int> =
    since(0).mapNotNull { Change.fromTag(it.tag) as? Change.Pin }.filter { it.repository == repository }
        .fold(loaded) { pins, change -> if (change.pinned) pins + change.number else pins - change.number }
