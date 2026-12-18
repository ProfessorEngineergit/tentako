package io.github.professorengineergit.tentako.features.pulls

import androidx.annotation.StringRes
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The kinds of change this feature sends. Their name is part of the outbox tag. */
enum class Change(@StringRes val label: Int, val undoable: Boolean) {
    REVIEW(R.string.pulls_change_review, true),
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

/**
 * Sends this feature's changes through the app's outbox: they wait for the undo window, survive
 * the app being closed and are never sent twice when [idempotent] is false.
 */
object PullsOutbox {
    private const val PREFIX = "pulls:"

    fun tag(change: Change, target: String) = "$PREFIX${change.name}:$target"

    fun change(item: Outbox.Pending): Change? =
        item.tag?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.substringBefore(':')?.let { n -> Change.entries.firstOrNull { it.name == n } }

    /** Pending changes of one pull request (target "owner/repo#12") or one repository ("owner/repo"). */
    fun pending(target: String): Flow<List<Outbox.Pending>> =
        AppGraph.outbox.state.map { items -> items.filter { val t = it.tag.orEmpty(); t.startsWith(PREFIX) && t.substringAfter(':').substringAfter(':') == target } }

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
        val delay = if (change.undoable) AppGraph.settings.value.undoSeconds * 1000L else 0L
        val item = AppGraph.outbox.add(
            Outbox.Kind.REQUEST, delayMillis = delay, method = method, path = path, body = body,
            idempotent = idempotent, tag = tag(change, target),
        )
        if (snack != null) {
            Snacks.show(Snack(snack, action = if (delay > 0) R.string.undo else null) {
                val removed = AppGraph.outbox.cancel(item.id)
                if (removed == null) Snacks.show(Snack(R.string.too_late_to_undo)) else onUndo?.invoke(removed)
            })
        }
        return item
    }

    /** GraphQL mutations go to /graphql like any other request. */
    fun mutation(change: Change, target: String, body: String, @StringRes snack: Int? = null): Outbox.Pending =
        send(change, target, "POST", "/graphql", body, idempotent = true, snack = snack)
}
