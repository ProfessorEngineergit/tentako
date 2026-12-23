package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.features.pulls.PullsOutbox
import io.github.professorengineergit.tentako.features.pulls.WRITTEN
import io.github.professorengineergit.tentako.features.issues.changeText
import io.github.professorengineergit.tentako.features.issues.IssuesStore
import io.github.professorengineergit.tentako.features.issues.Change
import io.github.professorengineergit.tentako.data.Session
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Drafts
import io.github.professorengineergit.tentako.data.Outbox

/** what a waiting change is, in words */
fun Outbox.Pending.describe(context: Context): String {
    val parts = path.orEmpty().substringBefore('?').trim('/').split('/')
    val repo = repository ?: if (parts.size >= 3 && parts[0] == "repos") parts[1] + "/" + parts[2] else null
    val where = when {
        repo != null && number != null -> "$repo #$number"
        else -> repo ?: PullsOutbox.target(this)?.replace("#", " #")
    }
    // "Labels · owner/repo #12" says more than "Change in owner/repo #12"
    val name = Change.fromTag(tag)?.let(::changeText) ?: PullsOutbox.change(this)?.label
    return when (kind) {
        Outbox.Kind.READ -> context.getString(R.string.outbox_read)
        Outbox.Kind.DONE -> context.getString(R.string.outbox_done)
        Outbox.Kind.COMMENT -> context.getString(R.string.outbox_comment, where)
        Outbox.Kind.CLOSE, Outbox.Kind.CLOSE_NOT_PLANNED -> context.getString(R.string.outbox_close, where)
        Outbox.Kind.REOPEN -> context.getString(R.string.outbox_reopen, where)
        Outbox.Kind.REQUEST -> if (name != null) listOfNotNull(context.getString(name), where).joinToString(" · ") else if (where == null) context.getString(R.string.outbox_change) else context.getString(R.string.outbox_change_in, where)
    }
}

/** one waiting or refused change, with a way on for each */
@Composable
internal fun PendingRow(item: Outbox.Pending) {
    val context = LocalContext.current
    val online by AppGraph.connectivity.state.collectAsStateWithLifecycle()
    val account = item.account?.takeIf { it != AppGraph.account }?.let(Session::loginOf)
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)) {
        Text(item.describe(context), style = MaterialTheme.typography.bodyLarge)
        item.body?.takeIf { item.kind == Outbox.Kind.COMMENT }?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        account?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Text(
            when {
                item.error != null -> stringResource(R.string.pending_failed, item.error)
                !online.online -> stringResource(R.string.pending_offline)
                else -> stringResource(R.string.pending_soon)
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (item.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row {
            if (item.error != null) TextButton(onClick = { AppGraph.outbox.retry(item.id) }) { Text(stringResource(R.string.retry)) }
            TextButton(onClick = { discard(item) }) {
                Text(stringResource(if (item.holdsText()) R.string.back_to_draft else R.string.discard))
            }
        }
    }
}

private fun Outbox.Pending.mine() = account == null || account == AppGraph.account

/** something typed is in it that finds its way back into a draft */
private fun Outbox.Pending.holdsText(): Boolean = kind == Outbox.Kind.COMMENT || mine() && (
    Change.fromTag(tag).let { it is Change.EditThread || it is Change.EditComment || it is Change.Create } ||
        PullsOutbox.change(this) in WRITTEN
    )

/** what was typed goes back to its draft, behind what was written there since */
private fun discard(item: Outbox.Pending) {
    if (item.mine() && Change.fromTag(item.tag) != null) return IssuesStore.discard(item.id)
    if (AppGraph.outbox.cancel(item.id) == null) return Unit.also { Snacks.show(Snack(R.string.too_late_to_undo)) }
    val target = PullsOutbox.target(item)?.takeIf { item.mine() && '#' in it }
    if (target != null) return PullsOutbox.putBack(item, target.substringBefore('#'), target.substringAfter('#').toIntOrNull() ?: return)
    if (item.kind != Outbox.Kind.COMMENT || item.repository == null || item.number == null) return
    val key = Drafts.comment(item.repository, item.number)
    val since = if (item.account == null || item.account == AppGraph.account) AppGraph.drafts.get(key) else ""
    AppGraph.drafts.put(key, listOf(since, item.body.orEmpty()).filter { it.isNotBlank() }.joinToString("\n\n"), item.account)
}
