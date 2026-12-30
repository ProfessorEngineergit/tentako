package io.github.professorengineergit.tentako.features.people

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.buildAnnotatedString
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import io.github.professorengineergit.tentako.features.issues.IssueActions
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.features.repos.copyText
import io.github.professorengineergit.tentako.features.repos.CodeText
import io.github.professorengineergit.tentako.features.repos.Highlighter
import io.github.professorengineergit.tentako.features.repos.codeColors
import io.github.professorengineergit.tentako.features.repos.CodeColors
import io.github.professorengineergit.tentako.features.repos.SyntaxTheme
import io.github.professorengineergit.tentako.features.repos.ReposSettings
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.layout.widthIn
import io.github.professorengineergit.tentako.ui.CodeFont
import io.github.professorengineergit.tentako.ui.PopIcon
import io.github.professorengineergit.tentako.features.repos.ReadableWidth
import io.github.professorengineergit.tentako.features.repos.StarColor
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.features.repos.profileTap
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.repos.Avatar
import io.github.professorengineergit.tentako.ui.GroupGap
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownFile
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.Marked
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.groupShape
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.timeText
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Composable
fun GistsScreen(owner: String?, main: MainViewModel) {
    val who = owner?.takeIf { it != PeopleDemo.ME || !PeopleApi.demo }
    var starred by rememberSaveable { mutableStateOf(false) }
    val pager = rememberPager("gists:${who ?: "@me"}", PeopleParse::gists, demo = { p -> PeopleDemo.gists(who, p == PeopleApi.STARRED_GISTS) })
    val path = if (who == null && starred) PeopleApi.STARRED_GISTS else PeopleApi.gistsPath(who)
    LaunchedEffect(path) { pager.show(path) }
    val deleted = pendingWith("gist-delete:").map { it.tag!!.removePrefix("gist-delete:") }.toSet()
    OnSent("gist-") { pager.refresh() }
    ScreenScaffold(
        stringResource(R.string.people_gists), main, subtitle = who,
        actions = {
            IconButton(onClick = { main.webLink = if (who == null) "https://gist.github.com/" else "https://gist.github.com/$who" }) {
                Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web))
            }
        },
        floatingActionButton = {
            if (who == null) {
                ExtendedFloatingActionButton(onClick = { main.navigate(PeopleFeature.screen("gist-new")) }, icon = { Icon(Icons.Outlined.Add, stringResource(R.string.people_new_gist)) }, text = {
                    Text(stringResource(R.string.people_new_gist))
                })
            }
        },
    ) { padding ->
        Box(Modifier.underBars(padding)) {
            PagedList(
                pager, main, "https://gist.github.com/", R.string.people_no_gists, key = { it.id },
                visible = { it.id !in deleted },
                header = {
                    Column {
                        if (who == null) {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item { FilterChip(selected = !starred, onClick = { starred = false }, label = { Text(stringResource(R.string.people_yours)) }) }
                                item { FilterChip(selected = starred, onClick = { starred = true }, label = { Text(stringResource(R.string.people_starred)) }) }
                            }
                        }
                        FailedChanges("gist-", Modifier.padding(horizontal = 16.dp))
                    }
                },
            ) { gist -> GistRow(gist) { main.navigate(PeopleFeature.screen("gist", gist.id)) } }
        }
    }
}

@Composable
private fun GistRow(gist: Gist, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                listOfNotNull(gist.owner, gist.files.firstOrNull()?.filename).joinToString(" / "),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
            if (!gist.public) Badge(stringResource(R.string.people_secret))
        }
        Text(Emoji.replace(gist.title), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                listOf(
                    androidx.compose.ui.res.pluralStringResource(R.plurals.people_files, gist.files.size, gist.files.size),
                    timeText(gist.updatedAt),
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (gist.comments > 0) io.github.professorengineergit.tentako.ui.Counted(
                io.github.professorengineergit.tentako.ui.TentakoIcons.Discussion, gist.comments,
                androidx.compose.ui.res.pluralStringResource(R.plurals.repos_comments, gist.comments, gist.comments), 14.dp,
            )
        }
    }
}

/** [revision] = older version */
@Composable
fun GistScreen(id: String, revision: String?, main: MainViewModel) {
    val loader = rememberLoader("gist:$id:${revision.orEmpty()}") { PeopleApi.gist(id, revision, it) }
    val state by loader.state.collectAsStateWithLifecycle()
    val gist = state.loaded?.value
    val me by rememberLoader("me") { PeopleApi.me(it) }.state.collectAsStateWithLifecycle()
    val mine = gist != null && gist.owner != null && gist.owner == me.loaded?.value?.login
    val starLoader = rememberLoader("gist-star:$id") { Loaded(PeopleApi.gistStarred(id), System.currentTimeMillis(), null) }
    val starState by starLoader.state.collectAsStateWithLifecycle()
    val isStarred = ownChanges("gist-star:$id", starState.loaded?.fetchedAt).lastOrNull()?.let { it.method == "PUT" } ?: starState.loaded?.value ?: false
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val webUrl = gist?.url ?: "https://gist.github.com/$id"
    OnSent("gist-edit:$id") {
        // a refused one still needs its text
        if (AppGraph.outbox.state.value.none { it.tag == "gist-edit:$id" }) AppGraph.drafts.put(PeopleDrafts.sentGist(id), "")
        loader.load(true)
    }
    OnSent("gist-star:$id") { starLoader.load(true) }
    val comments = rememberLoader("gist-comments:$id") { PeopleApi.gistComments(id, it) }
    OnSent("gist-comment:$id") { comments.load(true) }
    var composing by rememberSaveable { mutableStateOf(false) }
    // the comment that gets a new text
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }

    ScreenScaffold(
        // the description stands below in full
        gist?.files?.firstOrNull()?.filename ?: stringResource(R.string.people_gist), main,
        subtitle = revision?.let { stringResource(R.string.people_revision, it.take(7)) } ?: gist?.owner,
        actions = {
            if (revision == null) {
                IconButton(onClick = {
                    val next = !isStarred
                    if (PeopleApi.demo) starLoader.edit { next }
                    PeopleWrites.send(if (next) "PUT" else "DELETE", "/gists/$id/star", null, "gist-star:$id",
                        if (next) R.string.people_snack_starred else R.string.people_snack_unstarred)
                }) {
                    PopIcon(isStarred, RepoIcons.StarFilled, RepoIcons.Star, StarColor, MaterialTheme.colorScheme.onSurfaceVariant, stringResource(if (isStarred) R.string.people_unstar else R.string.people_star))
                }
            }
            IconButton(onClick = {
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, webUrl), null))
            }) { Icon(Icons.Filled.Share, stringResource(R.string.share)) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (mine && revision == null) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.people_edit)) }, onClick = { menu = false; main.navigate(PeopleFeature.screen("gist", id, "edit")) })
                    }
                    if (!mine && gist != null) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.people_fork)) }, onClick = {
                            menu = false
                            PeopleWrites.send("POST", "/gists/$id/forks", null, "gist-fork:$id", R.string.people_snack_forking, idempotent = false)
                        })
                    }
                    DropdownMenuItem(text = { Text(stringResource(R.string.people_revisions)) }, onClick = { menu = false; main.navigate(PeopleFeature.screen("gist", id, "revisions")) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.open_in_web)) }, onClick = { menu = false; main.webLink = webUrl })
                    DropdownMenuItem(text = { Text(stringResource(R.string.copy_link)) }, onClick = {
                        menu = false
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("link", webUrl))
                    })
                    if (mine && revision == null) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.people_delete), color = MaterialTheme.colorScheme.error) }, onClick = {
                            menu = false; confirmDelete = true
                        })
                    }
                }
            }
        },
    ) { padding ->
        LoadedBody(loader, main, webUrl, Modifier.underBars(padding)) { g -> GistBody(g, main, if (revision == null) comments else null, me.loaded?.value?.login, edit = { editing = it }) { composing = true } }
    }
    if (composing) CommentSheet("gist-comment:$id", stringResource(R.string.comment), onDismiss = { composing = false }) { body, _ ->
        val key = "gist-comment:$id"
        if (PeopleApi.demo) comments.edit { it + GistComment(System.currentTimeMillis(), PeopleDemo.ME, body, System.currentTimeMillis()) }
        PeopleWrites.send("POST", "/gists/$id/comments", PeopleBodies.gistComment(body), key, R.string.snack_sending, idempotent = false,
            onUndo = { AppGraph.drafts.put(key, body) })
    }
    val old = editing?.let { id -> comments.state.collectAsStateWithLifecycle().value.loaded?.value?.firstOrNull { it.id == id } }
    if (old != null) {
        val tag = "gist-comment:$id"
        val key = PeopleDrafts.edit(tag, old.id.toString())
        val shown = listOf(old).with(ownChanges(tag, comments.state.collectAsStateWithLifecycle().value.loaded?.fetchedAt)).firstOrNull() ?: old
        CommentSheet(key, stringResource(R.string.people_save), stringResource(R.string.issues_edit_comment), start = shown.body, onDismiss = { editing = null }) { body, _ ->
            if (PeopleApi.demo) comments.edit { list -> list.map { if (it.id == old.id) it.copy(body = body) else it } }
            PeopleWrites.send("PATCH", "/gists/$id/comments/${old.id}", PeopleBodies.gistComment(body), tag, R.string.issues_snack_comment_saved,
                onUndo = { AppGraph.drafts.put(key, body) })
        }
    }
    if (confirmDelete && gist != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.people_delete_gist_title)) },
            text = { Text(stringResource(R.string.people_delete_gist_text, gist.title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    PeopleWrites.send("DELETE", "/gists/$id", null, "gist-delete:$id", R.string.people_snack_gist_deleted)
                    main.back()
                }) { Text(stringResource(R.string.people_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun GistBody(g: Gist, main: MainViewModel, comments: Loader<List<GistComment>>?, me: String?, edit: (Long) -> Unit, compose: () -> Unit) {
    val options by PeopleSettings.state.collectAsStateWithLifecycle()
    val readable = Modifier.widthIn(max = ReadableWidth).fillMaxWidth()
    val list = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = LocalCoveredEnd.current + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            item {
                Column(readable.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    g.description?.takeIf { it.isNotBlank() }?.let { Text(Emoji.replace(it), style = MaterialTheme.typography.bodyLarge) }
                    Text(
                        listOfNotNull(
                            g.owner, stringResource(if (g.public) R.string.people_public else R.string.people_secret),
                            stringResource(R.string.people_updated, timeText(g.updatedAt)),
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    g.forkOf?.let { TextButton(onClick = { main.navigate(PeopleFeature.screen("gist", it)) }) { Text(stringResource(R.string.people_forked_from)) } }
                }
            }
            items(g.files, key = { it.filename }) { file -> Box(readable) { GistFileCard(file, options.wrapCode, main) } }
            if (comments != null) gistComments(readable, comments, g, me, edit, compose)
        }
        ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
    }
}

@Composable
private fun GistFileCard(file: GistFile, wrap: Boolean, main: MainViewModel) {
    val context = LocalContext.current
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(file.filename, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
                file.language?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp)) }
                // half a file must not pass for the whole
                if (file.content != null && !file.truncated) IconButton(onClick = { copyText(context, file.filename, file.content) }) {
                    Icon(TentakoIcons.Copy, stringResource(R.string.people_copy_file, file.filename), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                } else Spacer(Modifier.width(12.dp))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val content = file.content
            when {
                content == null -> Text(stringResource(R.string.people_file_not_loaded), Modifier.padding(12.dp))
                file.isMarkdown -> Box(Modifier.padding(12.dp)) { MarkdownFile(content) }
                else -> CodeView(content, file.filename, wrap)
            }
            if (file.truncated && file.rawUrl != null) {
                TextButton(onClick = { main.webLink = file.rawUrl }, modifier = Modifier.padding(4.dp)) { Text(stringResource(R.string.people_file_truncated)) }
            }
        }
    }
}

/** very long files only show the start, full raw file is on the web */
@Composable
fun CodeView(code: String, fileName: String, wrap: Boolean, maxLines: Int = 3000) {
    val lines = remember(code) { code.removeSuffix("\n").split('\n') }
    val shown = if (lines.size > maxLines) lines.take(maxLines) else lines
    val numbers = remember(shown.size) { AnnotatedString((1..shown.size).joinToString("\n")) }
    val text = remember(code, shown.size) { shown.joinToString("\n") }
    val settings by ReposSettings.state.collectAsStateWithLifecycle()
    val colors = blockColors(settings.theme)
    // plain first, the colours follow
    val coloured by produceState(AnnotatedString(text), text, fileName, colors, settings.highlight) {
        value = if (settings.highlight) withContext(Dispatchers.Default) { highlighted(text, fileName, colors) } else AnnotatedString(text)
    }
    // a changed text must not wait for its colours
    val current = if (coloured.text == text) coloured else AnnotatedString(text)
    val style = MaterialTheme.typography.bodySmall.copy(fontFamily = CodeFont, color = colors.text)
    Row(Modifier.fillMaxWidth().background(colors.background).padding(vertical = 8.dp)) {
        // a wrapped line takes several rows, numbers beside it would count wrong
        if (!wrap) Text(
            numbers, style = style.copy(textAlign = TextAlign.End, color = colors.lineNumber),
            softWrap = false, modifier = Modifier.padding(start = 8.dp),
        )
        SelectionContainer(Modifier.weight(1f)) {
            if (wrap) Text(current, style = style, modifier = Modifier.padding(horizontal = 12.dp))
            else Text(current, style = style, softWrap = false, modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = 10.dp, end = 12.dp))
        }
    }
    if (lines.size > maxLines) {
        Text(
            androidx.compose.ui.res.pluralStringResource(R.plurals.people_file_cut, maxLines, maxLines), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp),
        )
    }
}

/** on the app's own theme code would melt into the page, there it takes the colour of the card */
@Composable
private fun blockColors(theme: SyntaxTheme): CodeColors {
    val scheme = MaterialTheme.colorScheme
    return codeColors(theme).let { if (it.background == scheme.surface) it.copy(background = scheme.surfaceContainerLow) else it }
}

/** the text itself stays as it is, tabs included, so copying gives back the file */
internal fun highlighted(text: String, fileName: String, colors: CodeColors): AnnotatedString {
    val language = Highlighter.languageFor(fileName)?.takeIf { text.length <= CodeText.HIGHLIGHT_LIMIT } ?: return AnnotatedString(text)
    val tokens = runCatching { Highlighter.tokenize(text, language) }.getOrDefault(emptyList())
    return buildAnnotatedString {
        append(text)
        tokens.forEach { t -> if (t.end <= text.length) addStyle(colors.of(t.type), t.start, t.end) }
    }
}

@Composable
fun GistRevisionsScreen(id: String, main: MainViewModel) {
    val loader = rememberLoader("gist-revisions:$id") { PeopleApi.revisions(id, it) }
    ScreenScaffold(stringResource(R.string.people_revisions), main) { padding ->
        LoadedBody(loader, main, "https://gist.github.com/$id/revisions", Modifier.underBars(padding)) { revisions ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalCoveredEnd.current + 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                itemsIndexed(revisions, key = { _, it -> it.version }) { index, r ->
                    Column(
                        Modifier.widthIn(max = ReadableWidth).fillMaxWidth().grouped(index, revisions.size).clickable { main.navigate(PeopleFeature.screen("gist", id, "rev", r.version)) }
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        Text(r.version.take(7), style = MaterialTheme.typography.bodyLarge, fontFamily = CodeFont)
                        Text(
                            listOfNotNull(r.user, timeText(r.committedAt), "+${r.additions} −${r.deletions}").joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** newest last; can delete your own */
private fun LazyListScope.gistComments(readable: Modifier, loader: Loader<List<GistComment>>, gist: Gist, me: String?, edit: (Long) -> Unit, compose: () -> Unit) {
    val id = gist.id
    item(key = "comments-header") {
        val loaded = loader.state.collectAsStateWithLifecycle().value.loaded
        val list = loaded?.value.orEmpty().with(ownChanges("gist-comment:$id", loaded?.fetchedAt))
        Text(
            androidx.compose.ui.res.pluralStringResource(R.plurals.people_gist_comments, list.size, list.size),
            style = MaterialTheme.typography.titleMedium, modifier = readable.padding(start = 8.dp, top = 12.dp),
        )
    }
    item(key = "comments") {
        val state by loader.state.collectAsStateWithLifecycle()
        val own = ownChanges("gist-comment:$id", state.loaded?.fetchedAt)
        val list = state.loaded?.value.orEmpty().with(own)
        val pending = own.filter { it.method == "POST" }
        Column(readable, verticalArrangement = Arrangement.spacedBy(GroupGap), horizontalAlignment = Alignment.CenterHorizontally) {
            FailedChanges("gist-comment:$id")
            val count = list.size + pending.size
            list.forEachIndexed { i, c -> GistCommentItem(c, mine = c.author == me, gist = gist, loader = loader, edit = edit, reply = compose, modifier = Modifier.groupedHere(i, count)) }
            pending.forEachIndexed { i, p ->
                val body = remember(p.body) { p.sentText().orEmpty() }
                Column(Modifier.groupedHere(list.size + i, count).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(if (p.notBefore > System.currentTimeMillis()) R.string.pending_soon else R.string.pending_sending), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MarkdownText(body)
                }
            }
            if (state.loading && list.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 8.dp))
            state.problem?.takeIf { list.isEmpty() }?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(it.message(), Modifier.weight(1f).padding(horizontal = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { loader.load(true) }) { Text(stringResource(R.string.retry)) }
                }
            }
            if (!AppGraph.session.guest) FilledTonalButton(onClick = compose, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.write_comment))
            }
        }
    }
}

@Composable
private fun GistCommentItem(c: GistComment, mine: Boolean, gist: Gist, loader: Loader<List<GistComment>>, edit: (Long) -> Unit, reply: () -> Unit, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    var confirm by rememberSaveable(c.id) { mutableStateOf(false) }
    val context = LocalContext.current
    val tag = "gist-comment:${gist.id}"
    Column(modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(c.author, null, 24.dp, Modifier.profileTap(c.author, true, if (AppGraph.session.guest) null else { login ->
                AppGraph.drafts.put(tag, IssueActions.withMention(AppGraph.drafts.get(tag), login))
                reply()
            }))
            FlowRow(Modifier.weight(1f).padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(c.author, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(timeText(c.createdAt), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    @Composable
                    fun entry(text: Int, color: Color = Color.Unspecified, action: () -> Unit) =
                        DropdownMenuItem(text = { Text(stringResource(text), color = color) }, onClick = { menu = false; action() })
                    if (!AppGraph.session.guest) entry(R.string.issues_quote_reply) {
                        AppGraph.drafts.put(tag, IssueActions.withQuote(AppGraph.drafts.get(tag), IssueActions.quoted(Marked.partOf(c.body))))
                        reply()
                    }
                    entry(R.string.copy_text) { copyText(context, "comment", c.body) }
                    entry(R.string.copy_link) { copyText(context, "link", "${gist.url}?permalink_comment_id=${c.id}#gistcomment-${c.id}") }
                    if (mine) {
                        entry(R.string.people_edit) { edit(c.id) }
                        entry(R.string.people_delete, MaterialTheme.colorScheme.error) { confirm = true }
                    }
                }
            }
        }
        Box(Modifier.padding(end = 12.dp)) { MarkdownText(c.body) }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.issues_delete_comment_title)) },
        text = { Text(stringResource(R.string.people_delete_comment_text, c.author)) },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                if (PeopleApi.demo) loader.edit { list -> list.filter { it.id != c.id } }
                PeopleWrites.send("DELETE", "/gists/${gist.id}/comments/${c.id}", null, tag, R.string.people_snack_comment_deleted)
            }) { Text(stringResource(R.string.people_delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** our edits and deletions GitHub's list does not know yet. An undone or refused one is gone by itself */
@JvmName("commentsWith")
internal fun List<GistComment>.with(own: List<Outbox.Pending>): List<GistComment> = own.fold(this) { list, p ->
    val id = p.path?.substringAfterLast('/')?.toLongOrNull() ?: return@fold list
    when (p.method) {
        "DELETE" -> list.filter { it.id != id }
        "PATCH" -> p.sentText()?.let { text -> list.map { if (it.id == id) it.copy(body = text) else it } } ?: list
        else -> list
    }
}

internal fun Outbox.Pending.sentText(): String? =
    runCatching { ((GitHubApi.decoder.parseToJsonElement(body.orEmpty()) as JsonObject)["body"] as? JsonPrimitive)?.content }.getOrNull()

/** the list already keeps the distance from the screen edge */
@Composable
private fun Modifier.groupedHere(index: Int, count: Int): Modifier =
    fillMaxWidth().clip(groupShape(index, count)).background(MaterialTheme.colorScheme.surfaceContainerLow)
