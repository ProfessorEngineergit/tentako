package io.github.professorengineergit.tentako.features.actions

import androidx.annotation.StringRes
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** part of the tag, don't rename */
enum class Change(val key: String) {
    RERUN("rerun"), RERUN_FAILED("rerun-failed"), RERUN_JOB("rerun-job"), CANCEL("cancel"), FORCE_CANCEL("force-cancel"),
    APPROVE("approve"), DEPLOYMENTS("deployments"), DELETE_LOGS("delete-logs"), DELETE_RUN("delete-run"),
    ENABLE("enable"), DISABLE("disable"), DISPATCH("dispatch"),
}

/** all through the outbox (undo window, survives restarts, never twice). Pending ones are found by tag, e.g. `actions:owner/repo:cancel:123` */
object ActionsWrites {
    private const val PREFIX = "actions:"

    fun tag(repo: String, change: Change, id: Long) = "$PREFIX$repo:${change.key}:$id"

    /** "cancel:123", or null if the tag isn't for [repo] */
    fun keyOf(repo: String, tag: String?): String? = tag?.takeIf { it.startsWith("$PREFIX$repo:") }?.removePrefix("$PREFIX$repo:")

    fun key(change: Change, id: Long) = "${change.key}:$id"

    fun send(
        repo: String,
        change: Change,
        id: Long,
        method: String,
        path: String,
        body: String? = null,
        idempotent: Boolean = true,
        @StringRes snack: Int,
        snackArgs: List<Any> = emptyList(),
        onUndo: () -> Unit = {},
    ) {
        val tag = tag(repo, change, id)
        if (AppGraph.session.demo) {
            ActionsDemo.apply(tag)
            Snacks.show(Snack(snack, snackArgs))
            return
        }
        val delay = AppGraph.settings.value.undoSeconds * 1000L
        val pending = AppGraph.outbox.add(Outbox.Kind.REQUEST, delay, method = method, path = path, body = body, idempotent = idempotent, tag = tag)
        Snacks.show(Snack(snack, snackArgs, action = if (delay > 0) R.string.undo else null) {
            if (AppGraph.outbox.cancel(pending.id) == null) Snacks.show(Snack(R.string.too_late_to_undo)) else onUndo()
        })
    }

    /** in flight, or done in the demo */
    fun active(repo: String): Flow<Set<String>> = combine(AppGraph.outbox.state, ActionsDemo.applied) { items, demo ->
        val waiting = items.filter { it.error == null }.mapNotNull { keyOf(repo, it.tag) }
        (waiting + demo.mapNotNull { keyOf(repo, it) }).toSet()
    }

    /** once an id disappears it was sent */
    fun waitingIds(repo: String): Flow<Set<String>> = AppGraph.outbox.state.map { items ->
        items.filter { it.error == null && keyOf(repo, it.tag) != null }.map { it.id }.toSet()
    }

    fun failed(repo: String): Flow<List<Outbox.Pending>> = AppGraph.outbox.state.map { items ->
        items.filter { it.error != null && keyOf(repo, it.tag) != null }
    }

    fun retry(id: String) = AppGraph.outbox.retry(id)
    fun discard(id: String) = AppGraph.outbox.cancel(id)
}
