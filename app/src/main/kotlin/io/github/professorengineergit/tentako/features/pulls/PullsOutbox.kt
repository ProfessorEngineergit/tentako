package io.github.professorengineergit.tentako.features.pulls

import androidx.annotation.StringRes
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** name is part of the outbox tag */
enum class Change(@StringRes val label: Int, val undoable: Boolean) {
    REVIEW(R.string.pulls_change_review, true),
    DISCARD_REVIEW(R.string.pulls_change_discard_review, true),
    DISMISS_REVIEW(R.string.pulls_dismiss_review, true),
    COMMENT(R.string.pulls_change_comment, true),
    REPLY(R.string.pulls_change_reply, true),
    RESOLVE(R.string.pulls_change_resolve, false),
    VIEWED(R.string.pulls_change_viewed, false),
    MERGE(R.string.pulls_change_merge, true),
    AUTO_MERGE(R.string.pulls_change_auto_merge, true),
    QUEUE(R.string.pulls_change_queue, true),
    UPDATE_BRANCH(R.string.pulls_change_update_branch, true),
    DRAFT(R.string.pulls_change_draft, true),
    REVIEWERS(R.string.pulls_change_reviewers, true),
    DELETE_BRANCH(R.string.pulls_change_delete_branch, true),
    CREATE(R.string.pulls_change_create, true),
    LABELS(R.string.pulls_change_labels, false),
}

/** never resent when [idempotent] is false */
object PullsOutbox {
    private const val PREFIX = "pulls:"

    fun tag(change: Change, target: String) = "$PREFIX${change.name}:$target"

    fun change(item: Outbox.Pending): Change? =
        item.tag?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.substringBefore(':')?.let { n -> Change.entries.firstOrNull { it.name == n } }

    /** "owner/repo#12" or "owner/repo" */
    fun target(item: Outbox.Pending): String? = item.tag?.takeIf { it.startsWith(PREFIX) }?.substringAfter(':')?.substringAfter(':')?.ifEmpty { null }

    private fun mine(item: Outbox.Pending) = item.account == null || item.account == AppGraph.session.active.value

    internal fun isFor(tag: String?, target: String): Boolean =
        tag != null && tag.startsWith(PREFIX) && tag.substringAfter(':').substringAfter(':') == target

    /** target "owner/repo#12" or "owner/repo" */
    fun pending(target: String): Flow<List<Outbox.Pending>> =
        AppGraph.outbox.state.map { items -> items.filter { isFor(it.tag, target) && mine(it) } }

    /** closing and reopening go through the thread screen, without a tag of ours */
    fun closing(repository: String, number: Int): Flow<Outbox.Pending?> = AppGraph.outbox.state.map { items ->
        items.lastOrNull { it.kind in STATES && it.repository == repository && it.number == number && it.error == null && mine(it) }
    }

    fun waiting(change: Change, target: String): Boolean =
        AppGraph.outbox.state.value.any { it.tag == tag(change, target) && it.error == null && mine(it) }

    /** a second try takes the place of the refused one, or both could go out */
    private val replaces = setOf(Change.MERGE, Change.AUTO_MERGE, Change.QUEUE, Change.UPDATE_BRANCH, Change.DRAFT, Change.DELETE_BRANCH)

    fun send(
        change: Change,
        target: String,
        method: String,
        path: String,
        body: String?,
        idempotent: Boolean,
        @StringRes snack: Int? = null,
        onUndo: ((Outbox.Pending) -> Unit)? = null,
    ): Outbox.Pending {
        val tag = tag(change, target)
        val before = AppGraph.outbox.state.value.filter { it.tag == tag && mine(it) }
        // a second tap on the same thing
        before.firstOrNull { it.error == null && it.method == method && it.path == path && it.body == body }?.let { return it }
        if (change in replaces) before.filter { it.error != null }.forEach { AppGraph.outbox.cancel(it.id) }
        val delay = if (change.undoable) AppGraph.settings.value.undoSeconds * 1000L else 0L
        val item = AppGraph.outbox.add(
            Outbox.Kind.REQUEST, delayMillis = delay, method = method, path = path, body = body,
            idempotent = idempotent, tag = tag,
        )
        if (snack != null) {
            Snacks.show(Snack(snack, action = if (delay > 0) R.string.undo else null) {
                val removed = AppGraph.outbox.cancel(item.id)
                if (removed == null) Snacks.show(Snack(R.string.too_late_to_undo)) else onUndo?.invoke(removed)
            })
        }
        return item
    }

    /** mutations just go to /graphql */
    fun mutation(change: Change, target: String, body: String, @StringRes snack: Int? = null): Outbox.Pending =
        send(change, target, "POST", "/graphql", body, idempotent = true, snack = snack)

    /** the item, or null and a word about it when it is on its way already */
    fun take(item: Outbox.Pending): Outbox.Pending? =
        AppGraph.outbox.cancel(item.id).also { if (it == null) Snacks.show(Snack(R.string.too_late_to_undo)) }

    /** undone or discarded: what was typed goes back to where it can be seen and sent again */
    fun putBack(item: Outbox.Pending, repository: String, number: Int) {
        when (change(item)) {
            Change.REVIEW -> ReviewPayload.draftOf(item.body, repository, number)?.let {
                PullsStore.saveReview(ReviewPayload.together(it, PullsStore.review(repository, number)), repository, number)
            }
            Change.COMMENT -> ReviewPayload.commentOf(item.body)?.let { c ->
                PullsStore.editReview(repository, number, c.commitId.orEmpty()) { it.copy(comments = it.comments + c) }
            }
            Change.REPLY -> {
                val root = item.path?.substringAfter("/comments/", "")?.substringBefore('/')?.toLongOrNull() ?: return
                val key = ComposerTarget.replyKey(repository, number, root)
                val typed = AppGraph.drafts.get(key)
                AppGraph.drafts.put(key, listOf(ReviewPayload.textOf(item.body).orEmpty(), typed).filter { it.isNotBlank() }.joinToString("\n\n"))
            }
            Change.DISMISS_REVIEW -> {
                val review = item.path?.substringAfter("/reviews/", "")?.substringBefore('/')?.toLongOrNull() ?: return
                AppGraph.drafts.put(dismissKey(review), ReviewPayload.dismissalOf(item.body).orEmpty())
            }
            else -> Unit
        }
    }

    fun dismissKey(review: Long) = "pulls:dismiss:$review"

    private val STATES = setOf(Outbox.Kind.CLOSE, Outbox.Kind.CLOSE_NOT_PLANNED, Outbox.Kind.REOPEN)
}
