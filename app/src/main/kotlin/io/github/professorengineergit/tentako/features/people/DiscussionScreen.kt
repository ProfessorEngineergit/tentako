package io.github.professorengineergit.tentako.features.people

import androidx.compose.foundation.text.selection.SelectionContainer
import io.github.professorengineergit.tentako.features.translate.translatedTitle
import androidx.compose.runtime.LaunchedEffect
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.ui.rememberCommentList
import io.github.professorengineergit.tentako.ui.FoldButton
import io.github.professorengineergit.tentako.ui.LongComment
import io.github.professorengineergit.tentako.ui.isLong
import io.github.professorengineergit.tentako.ui.rememberLongComment
import io.github.professorengineergit.tentako.ui.RoleBadge
import io.github.professorengineergit.tentako.ui.LabelChip
import io.github.professorengineergit.tentako.features.repos.shareText
import io.github.professorengineergit.tentako.features.repos.copyText
import io.github.professorengineergit.tentako.features.repos.ReadableWidth
import io.github.professorengineergit.tentako.features.issues.hideReasonText
import io.github.professorengineergit.tentako.features.issues.ReactionBar
import io.github.professorengineergit.tentako.features.issues.Reaction
import io.github.professorengineergit.tentako.features.issues.IssueActions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.lazy.rememberLazyListState
import io.github.professorengineergit.tentako.features.repos.profileTap
import io.github.professorengineergit.tentako.core.Hosts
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
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import io.github.professorengineergit.tentako.features.issues.rememberTextTicks
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.Marked
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.timeText
import io.github.professorengineergit.tentako.ui.timeWithin

/** what is being written: a comment, a reply under [comment], or a new text for it or for the discussion itself. Everything null = nothing */
private data class Writing(val comment: String? = null, val author: String? = null, val edit: Boolean = false)

private val writingSaver = listSaver<Writing?, String>(
    save = { w -> if (w == null) emptyList() else listOf(w.comment.orEmpty(), w.author.orEmpty(), w.edit.toString()) },
    restore = { l -> if (l.isEmpty()) null else Writing(l[0].ifEmpty { null }, l[1].ifEmpty { null }, l[2].toBoolean()) },
)

@Composable
fun DiscussionScreen(repository: String, number: Int, main: MainViewModel, comment: String? = null) {
    val loader = rememberLoader("discussion:$repository#$number") { PeopleApi.discussion(repository, number, it) }
    val state by loader.state.collectAsStateWithLifecycle()
    val tag = "discussion:$repository#$number"
    val own = ownChanges(tag, state.loaded?.fetchedAt)
    val loaded = state.loaded?.value
    val discussion = remember(loaded, own) { loaded?.with(own.map { it.body }) }
    val webUrl = "${Hosts.web}/$repository/discussions/$number"
    // for the menu, so that it is complete when it opens
    if (discussion?.canWrite == true) rememberPins(repository)
    var writing by rememberSaveable(stateSaver = writingSaver) { mutableStateOf(null) }
    var menu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    OnSent(tag) { loader.load(true) }
    if (loaded != null) io.github.professorengineergit.tentako.ui.MarksRead(repository, number, state.loaded?.fetchedAt, answered = own.isNotEmpty(), discussion = loaded.title) { loader.revalidate(true) }
    var deleting by rememberSaveable { mutableStateOf(false) }

    fun send(body: String, snack: Int, idempotent: Boolean = true, onUndo: () -> Unit = {}) {
        PeopleWrites.graphql(body, tag, snack, idempotent, onUndo = onUndo)
        if (PeopleApi.demo) loader.edit { it.with(listOf(body)) }
    }

    ScreenScaffold(
        // the number first, a long repository name would push it out
        "#$number", main, subtitle = repository,
        actions = {
            IconButton(onClick = { main.webLink = webUrl }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }
            IconButton(onClick = { shareText(context, webUrl) }) { Icon(Icons.Filled.Share, stringResource(R.string.share)) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.copy_link)) }, onClick = { menu = false; copyText(context, "link", webUrl) })
                    if (discussion?.canWrite == true) PinEntry(repository, number) { menu = false; main.webLink = webUrl }
                    if (discussion != null) OwnEntries(discussion, close = { menu = false }, ::send, edit = { writing = Writing(discussion.id, edit = true) }) { deleting = true }
                }
            }
        },
        bottomBar = { if (discussion != null) CommentBar(discussion, tag) { writing = it } },
    ) { padding ->
        LoadedBody(loader, main, webUrl, Modifier.padding(padding)) { d -> DiscussionBody(discussion ?: d, own, tag, main, comment, state.loaded?.fetchedAt, ::send) { writing = it } }
    }
    if (deleting && discussion != null) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(stringResource(R.string.people_delete_discussion_title)) },
        text = { Text(stringResource(R.string.people_delete_discussion_text, discussion.title)) },
        confirmButton = {
            TextButton(onClick = {
                deleting = false
                PeopleWrites.graphql(
                    PeopleBodies.subject(PeopleBodies.DELETE_DISCUSSION, "id", discussion.id), "discussion-delete:$repository#$number",
                    R.string.people_snack_discussion_deleted, idempotent = true,
                )
                main.back()
            }) { Text(stringResource(R.string.people_delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
    )
    val target = writing ?: return
    val d = discussion ?: return
    val key = if (target.edit) PeopleDrafts.edit(tag, target.comment.orEmpty()) else PeopleDrafts.comment(tag, target.comment)
    val whole = target.edit && target.comment == d.id
    CommentSheet(
        key, stringResource(if (target.edit) R.string.people_save else if (target.comment == null) R.string.comment else R.string.people_reply),
        title = if (whole) stringResource(R.string.people_edit_discussion) else if (target.edit) stringResource(R.string.issues_edit_comment) else target.author?.let { stringResource(R.string.people_replying_to, it) },
        start = if (whole) d.body else if (target.edit) d.all().firstOrNull { it.id == target.comment }?.body.orEmpty() else "",
        repository = d.repository, subject = d.title.takeIf { whole }, onWeb = { main.webLink = webUrl }, onDismiss = { writing = null },
    ) { text, title ->
        val undo = {
            AppGraph.drafts.put(key, text)
            if (whole) AppGraph.drafts.put(PeopleDrafts.subject(key), title)
        }
        if (whole) send(PeopleBodies.editDiscussion(d.id, title, text), R.string.people_snack_discussion_saved, onUndo = undo)
        else if (target.edit) send(PeopleBodies.editComment(target.comment.orEmpty(), text), R.string.issues_snack_comment_saved, onUndo = undo)
        // never sent again by itself, GitHub would post it twice
        else send(PeopleBodies.discussionComment(d.id, text, target.comment), R.string.snack_sending, idempotent = false, onUndo = undo)
        if (PeopleApi.demo && !target.edit) loader.edit { x ->
            val mine = DiscussionComment("local-${System.currentTimeMillis()}", PeopleDemo.ME, text, System.currentTimeMillis(), viewerCanUpdate = true, viewerCanDelete = true)
            if (target.comment == null) x.copy(comments = x.comments + mine)
            else x.copy(comments = x.comments.map { c -> if (c.id == target.comment) c.copy(replies = c.replies + mine) else c })
        }
    }
}

private val closeReasons = listOf("RESOLVED" to R.string.people_close_resolved, "OUTDATED" to R.string.people_close_outdated, "DUPLICATE" to R.string.issues_close_duplicate)

/** what GitHub lets this person do with the whole discussion */
@Composable
private fun OwnEntries(d: Discussion, close: () -> Unit, send: Send, edit: () -> Unit, delete: () -> Unit) {
    @Composable
    fun entry(text: Int, color: Color = Color.Unspecified, action: () -> Unit) =
        DropdownMenuItem(text = { Text(stringResource(text), color = color) }, onClick = { close(); action() })
    if (d.viewerCanUpdate) entry(R.string.people_edit, action = edit)
    if (d.closed) {
        if (d.viewerCanReopen) entry(R.string.issues_reopen_short) {
            send(PeopleBodies.subject(PeopleBodies.REOPEN_DISCUSSION, "discussionId", d.id), R.string.people_snack_discussion_reopened, true) {}
        }
    } else if (d.viewerCanClose) closeReasons.forEach { (reason, text) ->
        entry(text) { send(PeopleBodies.closeDiscussion(d.id, reason), R.string.people_snack_discussion_closed, true) {} }
    }
    if (d.viewerCanDelete) entry(R.string.people_delete, MaterialTheme.colorScheme.error, delete)
}

/** GitHub lets apps read what is pinned, but only its website can change it */
@Composable
private fun PinEntry(repository: String, number: Int, open: () -> Unit) {
    val pins = rememberPins(repository)
    val pinned = pins.state.collectAsStateWithLifecycle().value.loaded?.value ?: return
    // it may have been changed on the website since
    LaunchedEffect(Unit) { pins.revalidate(true) }
    DropdownMenuItem(text = { Text(stringResource(if (pinned.any { it.number == number }) R.string.people_unpin_on_web else R.string.people_pin_on_web)) }, onClick = open)
}

private fun Discussion.all() = comments.flatMap { listOf(it) + it.replies }

private val Discussion.readOnly get() = locked && !canWrite

@Composable
private fun CommentBar(d: Discussion, tag: String, write: (Writing) -> Unit) {
    val changes by AppGraph.drafts.changes.collectAsStateWithLifecycle()
    val draft = remember(changes, tag) { AppGraph.drafts.get(PeopleDrafts.comment(tag, null)).isNotBlank() }
    // a quote waits as a reply to its comment, which may be far away by now
    val reply = remember(changes, tag, d.comments) { d.comments.lastOrNull { AppGraph.drafts.get(PeopleDrafts.comment(tag, it.id)).isNotBlank() } }
    Surface(tonalElevation = 3.dp, modifier = Modifier.navigationBarsPadding()) {
        if (d.readOnly) Text(
            stringResource(R.string.issues_locked_notice), Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else Column {
            if (reply != null) {
                Row(
                    Modifier.fillMaxWidth().clickable { write(Writing(reply.id, reply.author)) }.padding(horizontal = 20.dp, vertical = 12.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.continue_draft), color = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.people_replying_to, reply.author), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Outlined.Edit, null, tint = MaterialTheme.colorScheme.primary)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            Row(Modifier.fillMaxWidth().clickable { write(Writing()) }.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (draft) R.string.continue_draft else R.string.write_comment), modifier = Modifier.weight(1f),
                    color = if (draft) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(Icons.AutoMirrored.Filled.Send, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

private typealias Send = (body: String, snack: Int, idempotent: Boolean, onUndo: () -> Unit) -> Unit

/** at once, a second tap takes a tick back */
private fun sendTick(body: String, tag: String, snack: Int, send: Send) {
    if (PeopleApi.demo) send(body, snack, true) {} else PeopleWrites.graphql(body, tag, snack, idempotent = true, undo = false)
}

/** into a reply below [parent], or a new comment without one */
private fun mentioning(d: Discussion, tag: String, parent: DiscussionComment?, write: (Writing) -> Unit): ((String) -> Unit)? = if (d.readOnly) null else ({ login ->
    val key = PeopleDrafts.comment(tag, parent?.id)
    AppGraph.drafts.put(key, IssueActions.withMention(AppGraph.drafts.get(key), login))
    write(Writing(parent?.id, parent?.author))
})

private fun vote(id: String, up: Boolean, send: Send) = send(
    PeopleBodies.subject(if (up) PeopleBodies.ADD_UPVOTE else PeopleBodies.REMOVE_UPVOTE, "subjectId", id),
    if (up) R.string.people_snack_upvoted else R.string.people_snack_upvote_removed, true,
) {}

private fun react(id: String, reaction: Reaction, add: Boolean, send: Send) =
    send(PeopleBodies.react(id, reaction, add), if (add) R.string.issues_snack_reacted else R.string.issues_snack_unreacted, true) {}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiscussionBody(d: Discussion, own: List<Outbox.Pending>, tag: String, main: MainViewModel, comment: String?, fetchedAt: Long?, send: Send, write: (Writing) -> Unit) {
    val list = rememberLazyListState()
    // body and the comment it answers
    val waiting = remember(own) { own.mapNotNull { p -> OwnMutation.of(p.body)?.takeIf { it.query == PeopleBodies.ADD_COMMENT }?.let { p to it } } }
    val readable = Modifier.widthIn(max = ReadableWidth).fillMaxWidth()
    // the link leads to one comment, once
    val opened = remember { System.currentTimeMillis() }
    var there by rememberSaveable { mutableStateOf(comment == null) }
    LaunchedEffect(d, there) {
        if (there || comment == null) return@LaunchedEffect
        val row = d.rowOf(comment) { id -> waiting.count { it.second["replyToId"] == id } }
        if (row != null) {
            list.scrollToItem(row)
            there = true
        } else if ((fetchedAt ?: 0) > opened - 60_000) {
            // a saved copy may just be older than the comment, GitHub's answer is not
            there = true
            Snacks.show(Snack(R.string.people_comment_not_loaded, action = R.string.open_in_web) { main.webLink = "${d.url}#discussioncomment-$comment" })
        }
    }
    val comments = rememberCommentList(list)
    val changes by AppGraph.drafts.changes.collectAsStateWithLifecycle()
    val drafted = remember(changes, tag, d.comments) { d.comments.filter { AppGraph.drafts.get(PeopleDrafts.comment(tag, it.id)).isNotBlank() }.mapTo(HashSet()) { it.id } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().then(comments.viewport), state = list, contentPadding = PaddingValues(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            item(key = "head", contentType = "head") {
                Column(readable) {
                    Head(d, tag, main, send, write)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            d.comments.forEachIndexed { index, c ->
                if (d.missing > 0 && index == d.gap) item(key = "gap", contentType = "more") { MoreOnWeb(R.plurals.people_more_comments, d.missing, readable) { main.webLink = d.url } }
                item(key = c.id, contentType = "comment") { Box(readable) { CommentItem(c, d, c, rememberLongComment(comments, c.id), tag, send, write) } }
                items(c.replies, key = { it.id }, contentType = { "comment" }) { r -> Box(readable) { CommentItem(r, d, c, rememberLongComment(comments, r.id), tag, send, write) } }
                items(waiting.filter { it.second["replyToId"] == c.id }, key = { it.first.id }, contentType = { "waiting" }) { (p, m) -> Box(readable) { PendingNote(p, m["body"].orEmpty(), d.repository, 1) } }
                item(key = "end:${c.id}", contentType = "end") {
                    Column(readable) {
                        if (c.moreReplies > 0) MoreOnWeb(R.plurals.people_more_replies, c.moreReplies, Modifier.padding(start = 32.dp)) { main.webLink = c.url ?: d.url }
                        if (!d.readOnly) TextButton(onClick = { write(Writing(c.id, c.author)) }, modifier = Modifier.padding(start = 44.dp)) { Text(stringResource(if (c.id in drafted) R.string.continue_draft else R.string.people_reply)) }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
            items(waiting.filter { it.second["replyToId"] == null }, key = { it.first.id }, contentType = { "waiting" }) { (p, m) -> Box(readable) { PendingNote(p, m["body"].orEmpty(), d.repository, 0) } }
        }
        ToTop(list, Modifier.align(Alignment.BottomEnd), downFromStart = true)
    }
}

@Composable
private fun MoreOnWeb(text: Int, count: Int, modifier: Modifier, open: () -> Unit) {
    Box(modifier.padding(horizontal = 8.dp)) { TextButton(onClick = open) { Text(pluralStringResource(text, count, count)) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Head(d: Discussion, tag: String, main: MainViewModel, send: Send, write: (Writing) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SelectionContainer { Text(codeText(translatedTitle(d.title)), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Avatar(d.author, null, 24.dp, Modifier.profileTap(d.author, true, mentioning(d, tag, null, write)))
            Text(
                listOfNotNull(
                    d.category?.let { c -> listOfNotNull(d.categoryEmoji?.let(Emoji::replace), c).joinToString(" ") },
                    stringResource(R.string.opened_by, d.author, timeWithin(d.createdAt)), if (d.edited) stringResource(R.string.comment_edited) else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (d.labels.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                d.labels.forEach { (name, color) -> LabelChip(name, color) }
            }
        }
        if (d.answered) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp), tint = LocalStateColors.current.open)
                Text(stringResource(R.string.people_answered), color = LocalStateColors.current.open, modifier = Modifier.padding(start = 6.dp))
            }
        }
        if (d.closed) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp), tint = muted)
                Text(stringResource(closedText(d.closeReason)), color = muted, modifier = Modifier.padding(start = 6.dp))
            }
        }
        val save = remember(d.id, tag) { { body: String, title: String? -> sendTick(PeopleBodies.editDiscussion(d.id, title, body), tag, R.string.people_snack_discussion_saved, send) } }
        if (d.body.isNotBlank()) MarkdownText(d.body, repository = d.repository, title = d.title, ticks = rememberTextTicks(d.id, d.body, d.viewerCanUpdate, save))
        d.poll?.let { Poll(it, main, d.url) }
        FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Upvote(d.upvotes, d.viewerHasUpvoted, d.viewerCanUpvote) { vote(d.id, it, send) }
            ReactionBar(d.reactions, enabled = d.viewerCanReact) { r, add -> react(d.id, r, add, send) }
        }
        FailedChanges(tag)
    }
}

private fun closedText(reason: String?) = when (reason) {
    "RESOLVED" -> R.string.people_closed_resolved
    "OUTDATED" -> R.string.people_closed_outdated
    "DUPLICATE" -> R.string.people_closed_duplicate
    else -> R.string.people_closed
}

@Composable
private fun PendingNote(item: Outbox.Pending, text: String, repository: String, depth: Int) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(16.dp),
        modifier = Modifier.padding(start = 12.dp + 32.dp * depth, end = 12.dp, top = 6.dp, bottom = 6.dp).fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                stringResource(if (item.notBefore > System.currentTimeMillis()) R.string.pending_soon else R.string.pending_sending),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            MarkdownText(text, repository = repository, translate = false)
        }
    }
}

/** [parent] is [c] itself for a comment, for a reply the comment above it: GitHub has one level only */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommentItem(c: DiscussionComment, d: Discussion, parent: DiscussionComment, long: LongComment, tag: String, send: Send, write: (Writing) -> Unit) {
    val answerColor = LocalStateColors.current.open
    val reply = c.id != parent.id
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    var open by rememberSaveable(c.id) { mutableStateOf(false) }
    val foldable = c.hidden == null && isLong(c.body)
    val side = Modifier.padding(start = if (reply) 52.dp else 20.dp, end = 8.dp)
    val mention = mentioning(d, tag, parent, write)
    Column(long.block.fillMaxWidth().padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(long.header(MaterialTheme.colorScheme.background).then(side).padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(c.author, null, 24.dp, Modifier.profileTap(c.author, true, mention))
            FlowRow(Modifier.weight(1f).padding(start = 8.dp), itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(c.author, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.profileTap(c.author, true, mention))
                RoleBadge(c.association, author = c.author == d.author)
                Text(
                    listOfNotNull(timeText(c.createdAt), if (c.edited) stringResource(R.string.comment_edited) else null).joinToString(" · "),
                    style = MaterialTheme.typography.labelLarge, color = muted,
                )
                if (c.isAnswer) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.CheckCircle, null, Modifier.size(16.dp), tint = answerColor)
                    Text(stringResource(R.string.people_answer), color = answerColor, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp))
                }
            }
            if (foldable) FoldButton(long)
            CommentMenu(c, d, parent, tag, send, write)
        }
        if (foldable && long.folded) return@Column
        if (c.isAnswer) HorizontalDivider(side.padding(end = 12.dp), thickness = 2.dp, color = answerColor)
        if (c.hidden != null) Row(side, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.issues_hidden_as, hideReasonText(c.hidden)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = muted)
            TextButton(onClick = { open = !open }) { Text(stringResource(if (open) R.string.issues_hide_again else R.string.issues_show_hidden)) }
        }
        if (c.hidden == null || open) {
            val save = remember(c.id, tag) { { body: String, _: String? -> sendTick(PeopleBodies.editComment(c.id, body), tag, R.string.issues_snack_comment_saved, send) } }
            Box(side.padding(end = 12.dp)) { MarkdownText(c.body, repository = d.repository, ticks = rememberTextTicks(c.id, c.body, c.viewerCanUpdate, save)) }
            FlowRow(side, itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!reply) Upvote(c.upvotes, c.viewerHasUpvoted, c.viewerCanUpvote) { vote(c.id, it, send) }
                ReactionBar(c.reactions, enabled = c.viewerCanReact) { r, add -> react(c.id, r, add, send) }
                if (!reply && d.answerable && (c.viewerCanMarkAsAnswer || c.viewerCanUnmarkAsAnswer)) {
                    val mark = !c.isAnswer
                    TextButton(onClick = {
                        send(
                            PeopleBodies.subject(if (mark) PeopleBodies.MARK_ANSWER else PeopleBodies.UNMARK_ANSWER, "id", c.id),
                            if (mark) R.string.people_snack_marked_answer else R.string.people_snack_unmarked_answer, true,
                        ) {}
                    }) { Text(stringResource(if (mark) R.string.people_mark_answer else R.string.people_unmark_answer)) }
                }
            }
        }
    }
}

@Composable
private fun CommentMenu(c: DiscussionComment, d: Discussion, parent: DiscussionComment, tag: String, send: Send, write: (Writing) -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var confirm by rememberSaveable(c.id) { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            @Composable
            fun entry(text: Int, color: Color = Color.Unspecified, action: () -> Unit) =
                DropdownMenuItem(text = { Text(stringResource(text), color = color) }, onClick = { menu = false; action() })
            if (!d.readOnly) entry(R.string.issues_quote_reply) {
                val key = PeopleDrafts.comment(tag, parent.id)
                AppGraph.drafts.put(key, IssueActions.withQuote(AppGraph.drafts.get(key), IssueActions.quoted(Marked.partOf(c.body))))
                write(Writing(parent.id, parent.author))
            }
            entry(R.string.copy_text) { copyText(context, "comment", c.body) }
            c.url?.let { url -> entry(R.string.copy_link) { copyText(context, "link", url) } }
            if (c.viewerCanUpdate) entry(R.string.people_edit) { write(Writing(c.id, c.author, edit = true)) }
            if (c.viewerCanDelete) entry(R.string.people_delete, MaterialTheme.colorScheme.error) { confirm = true }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.issues_delete_comment_title)) },
        text = { Text(stringResource(R.string.people_delete_comment_text, c.author)) },
        confirmButton = {
            TextButton(onClick = { confirm = false; send(PeopleBodies.subject(PeopleBodies.DELETE_COMMENT, "id", c.id), R.string.issues_snack_comment_deleted, true) {} }) {
                Text(stringResource(R.string.people_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Upvote(count: Int, mine: Boolean, can: Boolean, vote: (Boolean) -> Unit) {
    val label = stringResource(if (mine) R.string.people_remove_upvote else R.string.people_upvote)
    val content: @Composable () -> Unit = {
        Icon(Icons.Outlined.KeyboardArrowUp, label, Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(count.toString())
    }
    val onClick = { vote(!mine) }
    if (mine) FilledTonalButton(onClick = onClick, enabled = can || mine, contentPadding = PaddingValues(horizontal = 12.dp)) { content() }
    else OutlinedButton(onClick = onClick, enabled = can, contentPadding = PaddingValues(horizontal = 12.dp)) { content() }
}

/** read-only, the API can't vote */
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
