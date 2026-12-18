package io.github.professorengineergit.tentako.features.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.timeText
import kotlinx.coroutines.delay

/** Where a reply goes: the discussion itself (null) or a top-level comment. */
private data class ReplyTarget(val commentId: String?, val author: String?)

/** One discussion with its comments and threaded replies. */
@Composable
fun DiscussionScreen(repository: String, number: Int, main: MainViewModel) {
    val loader = rememberLoader("discussion:$repository#$number") { PeopleApi.discussion(repository, number, it) }
    val state by loader.state.collectAsStateWithLifecycle()
    val discussion = state.loaded?.value
    val webUrl = "https://github.com/$repository/discussions/$number"
    val tag = "discussion:$repository#$number"
    var replyTo by remember { mutableStateOf<ReplyTarget?>(null) }
    OnSent(tag) { loader.load(true) }
    ScreenScaffold(
        "$repository #$number", main,
        actions = { IconButton(onClick = { main.webLink = webUrl }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) } },
        bottomBar = {
            if (discussion != null && !discussion.locked) {
                Surface(tonalElevation = 3.dp, modifier = Modifier.navigationBarsPadding()) {
                    Row(
                        Modifier.fillMaxWidth().clickable { replyTo = ReplyTarget(null, null) }.padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.write_comment), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Icon(Icons.AutoMirrored.Filled.Send, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
    ) { padding ->
        LoadedBody(loader, main, webUrl, Modifier.padding(padding)) { d -> DiscussionBody(d, loader, tag, main) { replyTo = it } }
    }
    replyTo?.let { target ->
        if (discussion != null) CommentComposer(discussion, target, tag, loader) { replyTo = null }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiscussionBody(d: Discussion, loader: Loader<Discussion>, tag: String, main: MainViewModel, reply: (ReplyTarget) -> Unit) {
    val pending = pendingWith(tag)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp).widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(d.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    listOfNotNull(d.category?.let { c -> listOfNotNull(d.categoryEmoji?.let(Emoji::replace), c).joinToString(" ") }, d.author, timeText(d.createdAt))
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (d.labels.isNotEmpty()) {
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        d.labels.forEach { (name, color) -> io.github.professorengineergit.tentako.ui.LabelChip(name, color) }
                    }
                }
                if (d.answered) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp), tint = LocalStateColors.current.open)
                        Text(stringResource(R.string.people_answered), color = LocalStateColors.current.open, modifier = Modifier.padding(start = 6.dp))
                    }
                }
                if (d.body.isNotBlank()) MarkdownText(d.body, repository = d.repository)
                d.poll?.let { Poll(it, main, d.url) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Upvote(d.id, d.upvotes, d.viewerHasUpvoted, d.viewerCanUpvote, tag) { up -> loader.edit { it.copy(viewerHasUpvoted = up, upvotes = it.upvotes + if (up) 1 else -1) } }
                    Reactions(d.reactions)
                }
                FailedChanges(tag)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        items(d.comments, key = { it.id }) { c ->
            CommentItem(c, d, loader, tag, depth = 0)
            c.replies.forEach { r -> CommentItem(r, d, loader, tag, depth = 1) }
            pending.filter { it.error == null && it.body?.contains("\"replyToId\":\"${c.id}\"") == true }.forEach { PendingNote(it, 1) }
            if (!d.locked) {
                TextButton(onClick = { reply(ReplyTarget(c.id, c.author)) }, modifier = Modifier.padding(start = 44.dp)) {
                    Text(stringResource(R.string.people_reply))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        items(pending.filter { it.error == null && it.body?.contains("addDiscussionComment") == true && !it.body.contains("replyToId") }, key = { it.id }) {
            PendingNote(it, 0)
        }
    }
}

@Composable
private fun PendingNote(item: Outbox.Pending, depth: Int) {
    val text = remember(item.body) {
        runCatching {
            io.github.professorengineergit.tentako.core.GitHubApi.decoder.parseToJsonElement(item.body.orEmpty())
                .let { (it as kotlinx.serialization.json.JsonObject)["variables"] as kotlinx.serialization.json.JsonObject }
                .let { (it["input"] as kotlinx.serialization.json.JsonObject)["body"] }
                .let { (it as kotlinx.serialization.json.JsonPrimitive).content }
        }.getOrDefault("")
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(16.dp),
        modifier = Modifier.padding(start = 12.dp + 32.dp * depth, end = 12.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                stringResource(if (item.notBefore > System.currentTimeMillis()) R.string.pending_soon else R.string.pending_sending),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            MarkdownText(text)
        }
    }
}

@Composable
private fun CommentItem(c: DiscussionComment, d: Discussion, loader: Loader<Discussion>, tag: String, depth: Int) {
    val answerColor = LocalStateColors.current.open
    Column(
        Modifier.fillMaxWidth().padding(start = 20.dp + 32.dp * depth, end = 20.dp, top = 12.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(c.author, null, 24.dp)
            Text(c.author, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
            Text(" · " + timeText(c.createdAt), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (c.isAnswer) {
                Icon(Icons.Outlined.CheckCircle, null, Modifier.size(16.dp), tint = answerColor)
                Text(stringResource(R.string.people_answer), color = answerColor, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp))
            }
        }
        if (c.isAnswer) {
            HorizontalDivider(thickness = 2.dp, color = answerColor)
        }
        MarkdownText(c.body, repository = d.repository)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (depth == 0) {
                Upvote(c.id, c.upvotes, c.viewerHasUpvoted, c.viewerCanUpvote, tag) { up ->
                    loader.edit { it.copy(comments = it.comments.map { x -> if (x.id == c.id) x.copy(viewerHasUpvoted = up, upvotes = x.upvotes + if (up) 1 else -1) else x }) }
                }
            }
            Reactions(c.reactions)
            Spacer(Modifier.weight(1f))
            if (depth == 0 && d.answerable && (c.viewerCanMarkAsAnswer || c.viewerCanUnmarkAsAnswer)) {
                val mark = !c.isAnswer
                TextButton(onClick = {
                    PeopleWrites.graphql(
                        PeopleBodies.subject(if (mark) PeopleBodies.MARK_ANSWER else PeopleBodies.UNMARK_ANSWER, "id", c.id), tag,
                        if (mark) R.string.people_snack_marked_answer else R.string.people_snack_unmarked_answer, idempotent = true,
                    )
                    loader.edit {
                        it.copy(answered = mark, comments = it.comments.map { x ->
                            x.copy(isAnswer = if (x.id == c.id) mark else x.isAnswer && !mark, viewerCanMarkAsAnswer = if (x.id == c.id) !mark else x.viewerCanMarkAsAnswer || mark, viewerCanUnmarkAsAnswer = x.id == c.id && mark)
                        })
                    }
                }) { Text(stringResource(if (mark) R.string.people_mark_answer else R.string.people_unmark_answer)) }
            }
        }
    }
}

@Composable
private fun Upvote(subjectId: String, count: Int, mine: Boolean, can: Boolean, tag: String, local: (Boolean) -> Unit) {
    val label = stringResource(if (mine) R.string.people_remove_upvote else R.string.people_upvote)
    val content: @Composable () -> Unit = {
        Icon(Icons.Outlined.KeyboardArrowUp, label, Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(count.toString())
    }
    val onClick = {
        val up = !mine
        local(up)
        PeopleWrites.graphql(
            PeopleBodies.subject(if (up) PeopleBodies.ADD_UPVOTE else PeopleBodies.REMOVE_UPVOTE, "subjectId", subjectId), tag,
            if (up) R.string.people_snack_upvoted else R.string.people_snack_upvote_removed, idempotent = true,
        )
        Unit
    }
    if (mine) FilledTonalButton(onClick = onClick, enabled = can || mine, contentPadding = PaddingValues(horizontal = 12.dp)) { content() }
    else OutlinedButton(onClick = onClick, enabled = can, contentPadding = PaddingValues(horizontal = 12.dp)) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Reactions(reactions: List<Reaction>) {
    if (reactions.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        reactions.forEach { r ->
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text("${r.emoji} ${r.count}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
            }
        }
    }
}

/** Polls are read-only here: GitHub's API cannot vote. */
@Composable
private fun Poll(poll: Poll, main: MainViewModel, url: String) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(poll.question, style = MaterialTheme.typography.titleSmall)
            poll.options.forEach { (option, votes) ->
                val share = if (poll.total > 0) votes.toFloat() / poll.total else 0f
                Column {
                    Row {
                        Text(option, modifier = Modifier.weight(1f))
                        Text("${(share * 100).toInt()} %", style = MaterialTheme.typography.labelMedium)
                    }
                    LinearProgressIndicator(progress = { share }, modifier = Modifier.fillMaxWidth())
                }
            }
            Text(
                androidx.compose.ui.res.pluralStringResource(R.plurals.people_votes, poll.total, poll.total),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { main.webLink = url }) { Text(stringResource(R.string.people_vote_on_web)) }
        }
    }
}

/**
 * Writing a comment or reply. Autosaved as a draft; one deliberate tap sends it, and it can be
 * undone for a few seconds. GitHub would post it twice if sent twice, so it is never resent on its own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CommentComposer(d: Discussion, target: ReplyTarget, tag: String, loader: Loader<Discussion>, onDismiss: () -> Unit) {
    val key = "discussion:${d.repository}#${d.number}:${target.commentId ?: "top"}"
    var text by rememberSaveable(key) { mutableStateOf(AppGraph.drafts.get(key)) }
    var preview by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(text) {
        delay(300)
        AppGraph.drafts.put(key, text)
    }
    ModalBottomSheet(onDismissRequest = { AppGraph.drafts.put(key, text); onDismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            target.author?.let { Text(stringResource(R.string.people_replying_to, it), style = MaterialTheme.typography.labelLarge) }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(selected = !preview, onClick = { preview = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.write)) }
                SegmentedButton(selected = preview, onClick = { preview = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.preview)) }
            }
            if (preview) {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    if (text.isBlank()) Text(stringResource(R.string.nothing_to_preview), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else MarkdownText(text, repository = d.repository)
                }
            } else {
                OutlinedTextField(
                    text, { text = it }, minLines = 6, maxLines = 14, placeholder = { Text(stringResource(R.string.comment_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (text.isBlank()) "" else stringResource(R.string.draft_saved), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                Button(onClick = {
                    val body = text.trim()
                    AppGraph.drafts.put(key, "")
                    if (PeopleApi.demo) {
                        val mine = DiscussionComment("local-${System.currentTimeMillis()}", PeopleDemo.ME, body, System.currentTimeMillis())
                        loader.edit { x ->
                            if (target.commentId == null) x.copy(comments = x.comments + mine)
                            else x.copy(comments = x.comments.map { c -> if (c.id == target.commentId) c.copy(replies = c.replies + mine) else c })
                        }
                    }
                    PeopleWrites.graphql(
                        PeopleBodies.discussionComment(d.id, body, target.commentId), tag, R.string.snack_sending, idempotent = false,
                        onUndo = { AppGraph.drafts.put(key, body) },
                    )
                    text = ""
                    onDismiss()
                }, enabled = text.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (target.commentId == null) R.string.comment else R.string.people_reply))
                }
            }
        }
    }
}
