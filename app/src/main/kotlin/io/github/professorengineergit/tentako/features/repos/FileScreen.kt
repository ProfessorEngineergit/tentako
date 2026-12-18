package io.github.professorengineergit.tentako.features.repos

import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.svg.SvgDecoder
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.isDark
import kotlinx.coroutines.launch

@Composable
fun ReposMenuItem(@StringRes text: Int, checked: Boolean? = null, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(text)) },
        trailingIcon = checked?.let { { Checkbox(checked = it, onCheckedChange = null) } },
        onClick = onClick,
    )
}

/** Top bar actions shared by folders and files: branch switcher, history and an overflow menu. */
@Composable
fun CodeActions(
    repo: String, ref: String, path: String, isFile: Boolean, main: MainViewModel,
    onBranches: () -> Unit,
    extra: @Composable (close: () -> Unit) -> Unit = {},
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val kind = if (isFile) CodeKind.BLOB else CodeKind.TREE
    IconButton(onClick = onBranches) { Icon(RepoIcons.Branch, stringResource(R.string.repos_switch_ref)) }
    IconButton(onClick = { main.repos(RepoPaths.code(repo, CodeKind.COMMITS, ref, path)) }) { Icon(RepoIcons.History, stringResource(R.string.repos_history)) }
    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
        extra { menu = false }
        ReposMenuItem(R.string.copy_link) { menu = false; copyText(context, "link", RepoPaths.webUrl(repo, kind, ref, path)) }
        ReposMenuItem(R.string.share) { menu = false; shareText(context, RepoPaths.webUrl(repo, kind, ref, path)) }
        ReposMenuItem(R.string.open_in_web) { menu = false; main.webLink = RepoPaths.webUrl(repo, kind, ref, path) }
        ReposMenuItem(R.string.repos_settings) { menu = false; main.repos(listOf("settings")) }
    }
}

/** A file: code with colours and line numbers, Markdown, images, or a note for binary files. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FileScreen(repo: String, ref: String, path: String, blob: FileBlob, lines: LineRange?, model: LoadModel<Contents>, main: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by ReposSettings.state.collectAsStateWithLifecycle()
    val modelState by model.state.collectAsStateWithLifecycle()
    val repoModel: LoadModel<Repo> = viewModel(key = "repos:repo:$repo") { LoadModel { ReposSource.repo(repo, it) } }
    val repoState by repoModel.state.collectAsStateWithLifecycle()
    val canPush = repoState.loaded?.value?.canPush == true || AppGraph.session.demo
    val kind = CodeText.kindOf(blob.name, blob.bytes)
    var rendered by rememberSaveable { mutableStateOf(true) }
    var selection by remember { mutableStateOf(lines) }
    var finding by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var current by rememberSaveable { mutableIntStateOf(0) }
    var refSheet by rememberSaveable { mutableStateOf(false) }
    var deleteDialog by rememberSaveable { mutableStateOf(false) }
    var renameDialog by remember { mutableStateOf(false) }
    var blame by rememberSaveable { mutableStateOf(false) }
    var loadLarge by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()

    // Text of the file; for files over 1 MB only after the person asks for it.
    val large: LoadModel<String>? = if (blob.bytes == null && loadLarge) viewModel(key = "repos:raw:$repo:$ref:$path") { LoadModel { ReposSource.rawText(repo, ref, path) } } else null
    val largeState = large?.state?.collectAsStateWithLifecycle()?.value
    val text: String? = remember(blob, largeState?.loaded) {
        blob.bytes?.let { String(it, Charsets.UTF_8) } ?: largeState?.loaded?.value
    }
    var prepared by remember { mutableStateOf<PreparedCode?>(null) }
    LaunchedEffect(text, settings.tabWidth, settings.highlight) {
        prepared = text?.let { prepareCode(it, blob.name, settings.tabWidth, settings.highlight) }
    }
    val showCode = text != null && (kind == CodeText.Kind.TEXT || (!rendered && (kind == CodeText.Kind.MARKDOWN || kind == CodeText.Kind.SVG)))
    val matches = remember(prepared, query) { prepared?.let { CodeText.find(it.lines, query) }.orEmpty() }
    LaunchedEffect(matches, current) {
        matches.getOrNull(current)?.let { listState.animateScrollToItem((it.line - 3).coerceAtLeast(0)) }
    }
    if (showCode && prepared != null) ScrollToLine(listState, lines?.first)

    fun link(r: String = ref, range: LineRange? = selection) = RepoPaths.webUrl(repo, CodeKind.BLOB, r, path, range)

    if (blame && text != null) BlameView(repo, ref, path, remember(text) { text.lines() }, main) { blame = false }

    ScreenScaffold(
        blob.name, main, subtitle = "$repo · $ref",
        actions = {
            if (showCode) IconButton(onClick = { finding = !finding }) { Icon(Icons.Outlined.Search, stringResource(R.string.repos_find)) }
            CodeActions(repo, ref, path, isFile = true, main, onBranches = { refSheet = true }) { close ->
                if (kind == CodeText.Kind.MARKDOWN || kind == CodeText.Kind.SVG) {
                    ReposMenuItem(if (rendered) R.string.repos_show_source else R.string.repos_show_rendered) { close(); rendered = !rendered }
                }
                if (showCode) {
                    ReposMenuItem(R.string.repos_wrap, checked = settings.wrap) { ReposSettings.update { it.copy(wrap = !it.wrap) } }
                    ReposMenuItem(R.string.repos_line_numbers, checked = settings.lineNumbers) { ReposSettings.update { it.copy(lineNumbers = !it.lineNumbers) } }
                    ReposMenuItem(R.string.repos_font_bigger) { ReposSettings.update { it.copy(fontSize = it.fontSize + 1) } }
                    ReposMenuItem(R.string.repos_font_smaller) { ReposSettings.update { it.copy(fontSize = it.fontSize - 1) } }
                }
                if (text != null && (kind == CodeText.Kind.TEXT || kind == CodeText.Kind.MARKDOWN || kind == CodeText.Kind.SVG)) ReposMenuItem(R.string.repos_blame) { close(); blame = true }
                ReposMenuItem(R.string.repos_copy_permalink) {
                    close()
                    scope.launch { copyText(context, "link", link(ReposSource.commitSha(repo, ref) ?: ref)) }
                }
                if (canPush && (kind == CodeText.Kind.TEXT || kind == CodeText.Kind.MARKDOWN || kind == CodeText.Kind.SVG) && blob.bytes != null) {
                    ReposMenuItem(R.string.repos_edit) { close(); main.repos(RepoPaths.code(repo, CodeKind.EDIT, ref, path)) }
                }
                if (canPush) {
                    if (blob.bytes != null) ReposMenuItem(R.string.repos_rename_file) { close(); renameDialog = true }
                    else ReposMenuItem(R.string.repos_rename_web) { close(); main.webLink = RepoPaths.webUrl(repo, CodeKind.EDIT, ref, path) }
                    ReposMenuItem(R.string.repos_delete_file) { close(); deleteDialog = true }
                } else {
                    ReposMenuItem(R.string.repos_propose_web) { close(); main.webLink = RepoPaths.webUrl(repo, CodeKind.EDIT, ref, path) }
                }
            }
        },
        bottomBar = {
            val range = selection
            if (range != null) {
                BottomAppBar {
                    Text(
                        if (range.first == range.last) stringResource(R.string.repos_line, range.first) else stringResource(R.string.repos_lines, range.first, range.last),
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 16.dp).weight(1f),
                    )
                    TextButton(onClick = {
                        prepared?.let { p -> copyText(context, "code", p.lines.subList(range.first - 1, minOf(range.last, p.lines.size)).joinToString("\n")) }
                    }) { Text(stringResource(R.string.repos_copy)) }
                    TextButton(onClick = { copyText(context, "link", link()) }) { Text(stringResource(R.string.copy_link)) }
                    IconButton(onClick = { shareText(context, link()) }) { Icon(Icons.Outlined.Share, stringResource(R.string.share)) }
                    IconButton(onClick = { selection = null }) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_clear_selection)) }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val loaded = modelState.loaded
            StaleBanner(loaded?.stale, loaded?.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if (finding && showCode) {
                FindBar(query, { query = it; current = 0 }, matches.size, current, onMove = { step ->
                    if (matches.isNotEmpty()) current = (current + step + matches.size) % matches.size
                }) { finding = false; query = "" }
            }
            when {
                kind == CodeText.Kind.IMAGE || (kind == CodeText.Kind.SVG && rendered) -> {
                    if (blob.bytes == null) TooLarge(blob, main, canLoad = false) {}
                    else ImageView(blob.bytes, kind == CodeText.Kind.SVG)
                }
                kind == CodeText.Kind.PDF || kind == CodeText.Kind.BINARY -> EmptyState(
                    RepoIcons.File, stringResource(R.string.repos_binary), stringResource(R.string.repos_binary_text, fileSize(context, blob.size)),
                    stringResource(R.string.open_in_web),
                ) { main.webLink = link(range = null) }
                text == null && blob.bytes == null && largeState?.loading != true -> TooLarge(blob, main, canLoad = true) { loadLarge = true }
                text == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                kind == CodeText.Kind.MARKDOWN && rendered -> {
                    val dark = isDark(LocalSettings.current, isSystemInDarkTheme())
                    val markdown = remember(text, dark) { ReadmeLinks.rewrite(text, repo, ref, path.substringBeforeLast('/', ""), dark) }
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) { MarkdownText(markdown) }
                }
                prepared == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                else -> CodeView(
                    prepared!!, settings, codeColors(settings.theme), listState, selection, matches, current,
                    onLineClick = { line -> selection?.let { s -> selection = LineRange(minOf(s.first, line), maxOf(s.last, line)) } },
                    onLineLongClick = { line -> selection = LineRange(line) },
                    onZoom = { size -> ReposSettings.update { it.copy(fontSize = size) } },
                )
            }
        }
    }

    if (refSheet) RefSheet(repo, ref, onDismiss = { refSheet = false }) { next ->
        refSheet = false
        main.repos(RepoPaths.code(repo, CodeKind.BLOB, next, path))
    }
    if (deleteDialog) DeleteFileDialog(repo, ref, blob, main) { deleteDialog = false }
    if (renameDialog) RenameFileDialog(repo, ref, blob, main) { renameDialog = false }
}

@Composable
private fun FindBar(query: String, onQuery: (String) -> Unit, count: Int, current: Int, onMove: (Int) -> Unit, onClose: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            PillField(query, onQuery, stringResource(R.string.repos_find_hint), Modifier.weight(1f).padding(vertical = 6.dp), onAction = { onMove(1) })
            Text(
                if (query.isEmpty()) "" else if (count == 0) stringResource(R.string.repos_no_matches) else "${current + 1}/$count",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(onClick = { onMove(-1) }, enabled = count > 0) { Icon(RepoIcons.Up, stringResource(R.string.repos_previous)) }
            IconButton(onClick = { onMove(1) }, enabled = count > 0) { Icon(RepoIcons.Down, stringResource(R.string.repos_next)) }
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_close_find)) }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/** Shows image bytes; SVG through Coil's SVG decoder, so it renders instead of failing. */
@Composable
private fun ImageView(bytes: ByteArray, svg: Boolean) {
    val context = LocalContext.current
    val request = remember(bytes, svg) {
        ImageRequest.Builder(context).data(bytes).apply { if (svg) decoderFactory(SvgDecoder.Factory()) }.build()
    }
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), contentAlignment = Alignment.TopCenter) {
        AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun TooLarge(blob: FileBlob, main: MainViewModel, canLoad: Boolean, onLoad: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Icon(RepoIcons.File, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.repos_large_file, fileSize(context, blob.size)), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.repos_large_file_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (canLoad) Button(onClick = onLoad) { Text(stringResource(R.string.repos_load_anyway)) }
        OutlinedButton(onClick = { main.webLink = blob.webUrl ?: "https://github.com" }) { Text(stringResource(R.string.open_in_web)) }
    }
}

@Composable
private fun DeleteFileDialog(repo: String, ref: String, blob: FileBlob, main: MainViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.repos_delete_file_title, blob.name)) },
        text = { Text(stringResource(R.string.repos_delete_file_text, blob.path, ref)) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                ReposEdits.deleteFile(repo, ref, blob.path, blob.sha)
                main.back()
            }) { Text(stringResource(R.string.repos_delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Rename or move: the new path may name other folders. One commit adds it there and removes the old one. */
@Composable
private fun RenameFileDialog(repo: String, ref: String, blob: FileBlob, main: MainViewModel, onDismiss: () -> Unit) {
    var target by rememberSaveable { mutableStateOf(blob.path) }
    var message by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clean = target.trim().trim('/')
    val valid = clean.isNotEmpty() && clean != blob.path && clean.split('/').none { it.isEmpty() || it == "." || it == ".." }
    val defaultMessage = stringResource(R.string.repos_rename_message, blob.name, clean.substringAfterLast('/'))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.repos_rename_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(target, { target = it }, label = { Text(stringResource(R.string.repos_rename_path)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.repos_rename_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(message, { message = it }, label = { Text(stringResource(R.string.repos_commit_message)) }, placeholder = { Text(defaultMessage) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !busy, onClick = {
                busy = true
                scope.launch {
                    val head = ReposSource.commitSha(repo, ref)
                    busy = false
                    if (head == null) {
                        Snacks.show(Snack(R.string.problem_offline))
                        return@launch
                    }
                    ReposEdits.commitChanges(
                        repo, ref, head, message.trim().ifEmpty { defaultMessage },
                        listOf(clean to blob.bytes!!), listOf(blob.path), R.string.repos_snack_renaming_file, clean.substringAfterLast('/'),
                    )
                    onDismiss()
                    main.back()
                }
            }) { Text(stringResource(R.string.repos_rename_do)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
