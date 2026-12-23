package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.ui.LocalWindowShape
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.underBars
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.ui.TentakoLoader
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import io.github.professorengineergit.tentako.features.people.markdown.SvgPictures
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
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.ui.isDark
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.TentakoIcons

@Composable
fun ReposMenuItem(@StringRes text: Int, checked: Boolean? = null, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(text)) },
        trailingIcon = checked?.let { { Checkbox(checked = it, onCheckedChange = null) } },
        onClick = onClick,
    )
}

/** branch switcher, history, overflow */
@Composable
fun CodeActions(
    repo: String, ref: String, path: String, isFile: Boolean, main: MainViewModel,
    onBranches: () -> Unit,
    /** false until it is clear whether this is a file or a folder */
    known: Boolean = true,
    extra: @Composable (close: () -> Unit) -> Unit = {},
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val kind = if (isFile) CodeKind.BLOB else CodeKind.TREE
    val history = { main.repos(RepoPaths.code(repo, CodeKind.COMMITS, ref, path)) }
    // the name needs the room on a phone
    val narrow = narrowBar()
    if (!narrow) {
        IconButton(onClick = onBranches) { Icon(RepoIcons.Branch, stringResource(R.string.repos_switch_ref)) }
        IconButton(onClick = history) { Icon(RepoIcons.History, stringResource(R.string.repos_history)) }
    }
    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
        if (narrow) {
            ReposMenuItem(R.string.repos_switch_ref) { menu = false; onBranches() }
            ReposMenuItem(R.string.repos_history) { menu = false; history() }
        }
        extra { menu = false }
        if (path.isNotEmpty() && known) {
            val mark = CodeBookmark(repo, ref, path, folder = !isFile)
            val saved = CodeBookmarks.state.collectAsStateWithLifecycle().value.any { it.same(mark) }
            ReposMenuItem(if (saved) R.string.repos_bookmark_remove else R.string.repos_bookmark_add) { menu = false; CodeBookmarks.toggleWithSnack(mark) }
        }
        ReposMenuItem(R.string.copy_link) { menu = false; copyText(context, "link", RepoPaths.webUrl(repo, kind, ref, path)) }
        if (path.isNotEmpty()) ReposMenuItem(R.string.repos_copy_path) { menu = false; copyText(context, "path", path) }
        ReposMenuItem(R.string.share) { menu = false; shareText(context, RepoPaths.webUrl(repo, kind, ref, path)) }
        if (isFile) {
            if (known) ReposMenuItem(R.string.repos_download_file) { menu = false; downloadFile(context, repo, ref, path, main) }
        } else {
            ReposMenuItem(R.string.repos_download_zip) {
                menu = false
                val name = repo.substringAfter('/') + "-" + ref.replace('/', '-') + ".zip"
                if (Downloads.enqueue(context, Downloads.repoZip(repo, ref), name)) {
                    io.github.professorengineergit.tentako.ui.Snacks.show(io.github.professorengineergit.tentako.ui.Snack(R.string.repos_snack_downloading, listOf(name)))
                } else main.webLink = "${Hosts.web}/$repo/archive/$ref.zip"
            }
        }
        ReposMenuItem(R.string.open_in_web) { menu = false; main.webLink = RepoPaths.webUrl(repo, kind, ref, path) }
        ReposMenuItem(R.string.repos_settings) { menu = false; main.repos(listOf("settings")) }
    }
}

@Composable
fun narrowBar(): Boolean = LocalConfiguration.current.screenWidthDp < 480 || largeText()

private val RangeSaver = listSaver<LineRange?, Int>(save = { r -> r?.let { listOf(it.first, it.last) }.orEmpty() }, restore = { it.takeIf { l -> l.size == 2 }?.let { (a, b) -> LineRange(a, b) } })

/** a bigger text would not fit in memory as one piece */
private const val MAX_TEXT = 5_000_000L

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FileScreen(repo: String, ref: String, path: String, blob: FileBlob, lines: LineRange?, model: LoadModel<Contents>, main: MainViewModel, startWithBlame: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by ReposSettings.state.collectAsStateWithLifecycle()
    val modelState by model.state.collectAsStateWithLifecycle()
    val repoModel: LoadModel<Repo> = viewModel(key = "repos:repo:$repo") { LoadModel { ReposSource.repo(repo, it) } }
    val repoState by repoModel.state.collectAsStateWithLifecycle()
    val canPush = repoState.loaded?.value?.let { it.canPush && !it.archived } == true || AppGraph.session.demo
    val branchModel: LoadModel<Boolean> = viewModel(key = RepoModels.branchKey(repo, ref)) { RepoModels.isBranch(repo, ref) }
    val isBranch = branchModel.state.collectAsStateWithLifecycle().value.loaded?.value == true
    // follows own commits
    KeepFresh(model)
    val kind = CodeText.kindOf(blob.name, blob.bytes)
    var rendered by rememberSaveable { mutableStateOf(true) }
    var selection by rememberSaveable(stateSaver = RangeSaver) { mutableStateOf(lines) }
    var finding by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var current by rememberSaveable { mutableIntStateOf(0) }
    var refSheet by rememberSaveable { mutableStateOf(false) }
    var deleteDialog by rememberSaveable { mutableStateOf(false) }
    var renameDialog by rememberSaveable { mutableStateOf(false) }
    var blame by rememberSaveable { mutableStateOf(startWithBlame) }
    var loadLarge by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()

    // files over 1 MB only load on request
    val large: LoadModel<String>? = if (blob.bytes == null && loadLarge) viewModel(key = "repos:raw:$repo:$ref:$path") { LoadModel { ReposSource.rawText(repo, ref, path) } } else null
    val largeState = large?.state?.collectAsStateWithLifecycle()?.value
    val lfs = remember(blob) { CodeText.lfsSize(blob.bytes) }
    val special = blob.type != EntryType.FILE || lfs != null
    val text: String? = remember(blob, largeState?.loaded) {
        blob.bytes?.let { String(it, Charsets.UTF_8) } ?: largeState?.loaded?.value
    }
    var prepared by remember { mutableStateOf<PreparedCode?>(null) }
    LaunchedEffect(text, settings.tabWidth, settings.highlight) {
        prepared = text?.let { prepareCode(it, blob.name, settings.tabWidth, settings.highlight) }
    }
    // a link can point past the end, and the file can get shorter
    LaunchedEffect(prepared) { prepared?.let { p -> selection = selection?.within(p.lines.size) } }
    val showCode = text != null && !special && (kind == CodeText.Kind.TEXT || (!rendered && (kind == CodeText.Kind.MARKDOWN || kind == CodeText.Kind.SVG)))
    val matches = remember(prepared, query) { prepared?.let { CodeText.find(it.lines, query) }.orEmpty() }
    // only when the search moved on, not after a rotation
    var foundAt by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(matches, current) {
        val at = "$query#$current"
        val match = matches.getOrNull(current)
        if (match != null && at != foundAt) listState.animateScrollToItem((match.line - 3).coerceAtLeast(0))
        if (match != null || query.isEmpty()) foundAt = at
    }
    if (showCode && prepared != null) ScrollToLine(listState, lines?.first)

    fun link(r: String = ref, range: LineRange? = selection) = RepoPaths.webUrl(repo, CodeKind.BLOB, r, path, range)

    val download = { downloadFile(context, repo, ref, path, main) }

    if (blame && text != null) BlameView(repo, ref, path, remember(text) { text.lines() }, main) { blame = false }

    ScreenScaffold(
        blob.name, main, subtitle = "$repo · $ref",
        onUp = { main.reposUp(RepoPaths.parent(repo, ref, path)) },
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
                if (text != null && !special && (kind == CodeText.Kind.TEXT || kind == CodeText.Kind.MARKDOWN || kind == CodeText.Kind.SVG)) ReposMenuItem(R.string.repos_blame) { close(); blame = true }
                ReposMenuItem(R.string.repos_copy_permalink) {
                    close()
                    scope.launch { copyText(context, "link", link(ReposSource.commitSha(repo, ref) ?: ref)) }
                }
                if (canPush && !special && (kind == CodeText.Kind.TEXT || kind == CodeText.Kind.MARKDOWN || kind == CodeText.Kind.SVG) && blob.bytes != null) {
                    ReposMenuItem(R.string.repos_edit) { close(); main.repos(RepoPaths.code(repo, CodeKind.EDIT, ref, path)) }
                }
                if (canPush && isBranch && blob.type != EntryType.SUBMODULE) {
                    if (blob.bytes != null && blob.type == EntryType.FILE) ReposMenuItem(R.string.repos_rename_file) { close(); renameDialog = true }
                    else ReposMenuItem(R.string.repos_rename_web) { close(); main.webLink = RepoPaths.webUrl(repo, CodeKind.EDIT, ref, path) }
                    ReposMenuItem(R.string.repos_delete_file) { close(); deleteDialog = true }
                } else if (!canPush && repoState.loaded?.value?.archived != true && !special) {
                    ReposMenuItem(R.string.repos_propose_web) { close(); main.webLink = RepoPaths.webUrl(repo, CodeKind.EDIT, ref, path) }
                }
            }
        },
        bottomBar = {
            val range = selection
            if (range != null) {
                val tight = narrowBar()
                BottomAppBar {
                    Text(
                        if (range.first == range.last) stringResource(R.string.repos_line, range.first) else stringResource(R.string.repos_lines, range.first, range.last),
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 16.dp).weight(1f),
                    )
                    // tabs as they are in the file
                    val copy = { text?.let { copyText(context, "code", CodeText.slice(it, range)) }; Unit }
                    val copyLink = { copyText(context, "link", link()) }
                    if (tight) {
                        IconButton(onClick = copy) { Icon(TentakoIcons.Copy, stringResource(R.string.repos_copy)) }
                        IconButton(onClick = copyLink) { Icon(RepoIcons.Link, stringResource(R.string.copy_link)) }
                    } else {
                        TextButton(onClick = copy) { Text(stringResource(R.string.repos_copy)) }
                        TextButton(onClick = copyLink) { Text(stringResource(R.string.copy_link)) }
                    }
                    IconButton(onClick = { shareText(context, link()) }) { Icon(Icons.Outlined.Share, stringResource(R.string.share)) }
                    IconButton(onClick = { selection = null }) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_clear_selection)) }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().underBars(padding)) {
            // the title is the file itself, on its side the code needs the height
            if ('/' in path && LocalWindowShape.current.height >= 480) Breadcrumbs(repo, ref, path.substringBeforeLast('/'), main)
            val loaded = modelState.loaded
            StaleBanner(loaded?.stale, loaded?.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if (finding && showCode) {
                FindBar(query, { query = it; current = 0 }, matches.size, current, onMove = { step ->
                    if (matches.isNotEmpty()) current = (current + step + matches.size) % matches.size
                }) { finding = false; query = "" }
            }
            Box(Modifier.fillMaxSize()) { when {
                blob.type == EntryType.SUBMODULE -> EmptyState(RepoIcons.Submodule, stringResource(R.string.repos_submodule), stringResource(R.string.repos_submodule_text), stringResource(R.string.open_in_web)) {
                    main.webLink = link(range = null)
                }
                blob.type == EntryType.SYMLINK -> {
                    val target = blob.target.orEmpty()
                    val inside = RepoPaths.follow(path, target)
                    EmptyState(RepoIcons.Link, stringResource(R.string.repos_symlink), target, stringResource(if (inside != null) R.string.repos_symlink_open else R.string.open_in_web)) {
                        if (inside != null) main.repos(RepoPaths.code(repo, CodeKind.BLOB, ref, inside)) else main.webLink = link(range = null)
                    }
                }
                lfs != null -> EmptyState(RepoIcons.File, stringResource(R.string.repos_lfs, fileSize(context, lfs)), stringResource(R.string.repos_lfs_text), stringResource(R.string.open_in_web)) {
                    main.webLink = link(range = null)
                }
                kind == CodeText.Kind.IMAGE || (kind == CodeText.Kind.SVG && rendered) -> {
                    if (blob.bytes == null) TooLarge(blob, null, main, onDownload = download, onLoad = null)
                    else ImageView(blob.bytes, kind == CodeText.Kind.SVG)
                }
                kind == CodeText.Kind.PDF || kind == CodeText.Kind.BINARY -> EmptyState(
                    RepoIcons.File, stringResource(R.string.repos_binary), stringResource(R.string.repos_binary_text, fileSize(context, blob.size)),
                    stringResource(R.string.open_in_web),
                ) { main.webLink = link(range = null) }
                text == null && blob.bytes == null && largeState?.loading != true -> TooLarge(
                    blob, largeState?.problem, main, onDownload = download,
                    onLoad = if (blob.size > MAX_TEXT) null else ({ if (large == null) loadLarge = true else large.load(true) }),
                )
                text == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                kind == CodeText.Kind.MARKDOWN && rendered -> {
                    val dark = isDark(LocalSettings.current, isSystemInDarkTheme())
                    val markdown = remember(text, dark) { ReadmeLinks.rewrite(text, repo, ref, path.substringBeforeLast('/', ""), dark) }
                    val scroll = rememberScrollState()
                    io.github.professorengineergit.tentako.ui.ProvideAnchors(scroll) {
                        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp).padding(bottom = LocalCoveredEnd.current)) { MarkdownText(markdown, repository = null) }
                    }
                    ToTop(scroll, Modifier.align(Alignment.BottomEnd))
                }
                prepared == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                else -> CodeView(
                    prepared!!, settings, codeColors(settings.theme), listState, selection, matches, current,
                    onLineClick = { line -> selection?.let { s -> selection = LineRange(minOf(s.first, line), maxOf(s.last, line)) } },
                    onLineLongClick = { line -> selection = LineRange(line) },
                    onZoom = { size -> ReposSettings.update { it.copy(fontSize = size) } },
                )
            }
            if (showCode && prepared != null) ToTop(listState, Modifier.align(Alignment.BottomEnd)) }
        }
    }

    if (refSheet) RefSheet(repo, ref, onDismiss = { refSheet = false }) { next ->
        refSheet = false
        main.repos(RepoPaths.code(repo, CodeKind.BLOB, next, path))
    }
    if (deleteDialog) DeleteFileDialog(repo, ref, blob, main) { deleteDialog = false }
    if (renameDialog) RenameSheet(repo, ref, path, onDismiss = { renameDialog = false }) { renameDialog = false; main.back() }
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

// SVG via Coil's SVG decoder, otherwise it just fails
@Composable
private fun ImageView(bytes: ByteArray, svg: Boolean) {
    val context = LocalContext.current
    val request = remember(bytes, svg) {
        ImageRequest.Builder(context).data(bytes).apply { if (svg) decoderFactory(SvgPictures()) }.build()
    }
    // whole picture at once, small icons aren't blown up
    AsyncImage(model = request, contentDescription = null, contentScale = if (svg) ContentScale.Fit else ContentScale.Inside, modifier = Modifier.fillMaxSize().padding(16.dp))
}

@Composable
private fun TooLarge(blob: FileBlob, problem: Problem?, main: MainViewModel, onDownload: () -> Unit, onLoad: (() -> Unit)?) {
    val context = LocalContext.current
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(RepoIcons.File, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.repos_large_file, fileSize(context, blob.size)), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(
                problem?.message() ?: stringResource(if (onLoad != null) R.string.repos_large_file_text else R.string.repos_large_file_download), style = MaterialTheme.typography.bodyMedium,
                color = if (problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            if (onLoad != null) Button(onClick = onLoad) { Text(stringResource(if (problem != null) R.string.retry else R.string.repos_load_anyway)) }
            OutlinedButton(onClick = onDownload) { Text(stringResource(R.string.repos_download_file)) }
            TextButton(onClick = { main.webLink = blob.webUrl ?: Hosts.web }) { Text(stringResource(R.string.open_in_web)) }
        }
    }
}

private fun downloadFile(context: android.content.Context, repo: String, ref: String, path: String, main: MainViewModel) {
    val name = path.substringAfterLast('/')
    if (Downloads.enqueue(context, Downloads.rawFile(repo, ref, path), name, Downloads.RAW)) Snacks.show(Snack(R.string.repos_snack_downloading, listOf(name)))
    else main.webLink = "${Hosts.web}/$repo/raw/${RepoPaths.encodePath(ref)}/${RepoPaths.encodePath(path)}"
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
