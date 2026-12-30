package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.ui.EmptyState
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.Icons
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.remember
import io.github.professorengineergit.tentako.core.Hosts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.problem

/** resolves ref/path of a github.com link first */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ResolveScreen(page: RepoPage.Code, main: MainViewModel) {
    val model: LoadModel<Pair<String, List<String>>> = viewModel(key = "repos:resolve:${page.repo}:${page.kind}:${page.segments}") {
        LoadModel { Loaded(ReposSource.resolve(page.repo, page.segments), System.currentTimeMillis(), null) }
    }
    val state by model.state.collectAsStateWithLifecycle()
    val resolved = state.loaded?.value
    if (resolved == null) {
        ScreenScaffold(page.segments.lastOrNull() ?: page.repo, main, subtitle = page.repo) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                val problem = state.problem
                if (problem != null) ProblemState(problem, { main.webLink = "${Hosts.web}/${page.repo}" }) { model.load(true) } else LoadingIndicator()
            }
        }
        return
    }
    val (ref, rest) = resolved
    val path = rest.joinToString("/")
    when (page.kind) {
        CodeKind.COMMITS -> CommitsScreen(page.repo, ref, path, main)
        CodeKind.EDIT -> EditorScreen(page.repo, ref, path, isNew = false, main)
        CodeKind.NEW -> EditorScreen(page.repo, ref, path, isNew = true, main)
        else -> CodeScreen(page.repo, ref, path, page.lines, main, blame = page.kind == CodeKind.BLAME)
    }
}

/** where the arrow leads. Back goes through what was open, the path jumps to one of its folders */
internal fun codeUp(repo: String, ref: String, path: String, leaves: Boolean): List<String> = if (leaves) RepoPaths.repo(repo) else RepoPaths.parent(repo, ref, path)

/** GitHub answers both on the same URL */
@Composable
fun CodeScreen(repo: String, ref: String, path: String, lines: LineRange?, main: MainViewModel, blame: Boolean = false) {
    val model: LoadModel<Contents> = viewModel(key = "repos:contents:$repo:$ref:$path") { LoadModel { ReposSource.contents(repo, ref, path, it) } }
    val state by model.state.collectAsStateWithLifecycle()
    val contents = state.loaded?.value
    if (contents is Contents.File) {
        FileScreen(repo, ref, path, contents.blob, lines, model, main, blame)
    } else {
        FolderScreen(repo, ref, path, model, main)
    }
}

@Composable
private fun FolderScreen(repo: String, ref: String, path: String, model: LoadModel<Contents>, main: MainViewModel) {
    var refSheet by rememberSaveable { mutableStateOf(false) }
    var upload by rememberSaveable { mutableStateOf(false) }
    var goTo by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val repoModel: LoadModel<Repo> = viewModel(key = "repos:repo:$repo") { LoadModel { ReposSource.repo(repo, it) } }
    val info = repoModel.state.collectAsStateWithLifecycle().value.loaded?.value
    // no writes on archived repos or without push; branch-only refs like tags can't take commits either
    val branchModel: LoadModel<Boolean> = viewModel(key = RepoModels.branchKey(repo, ref)) { RepoModels.isBranch(repo, ref) }
    val isBranch = branchModel.state.collectAsStateWithLifecycle().value.loaded?.value == true
    val canWrite = AppGraph.session.demo || (isBranch && info != null && info.canPush && !info.archived)
    val uploads: UploadModel = viewModel(key = "repos:upload:$repo:$ref:$path") { UploadModel(repo, ref, path) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            uploads.add(uris)
            upload = true
        }
    }
    val codeSettings by ReposSettings.state.collectAsStateWithLifecycle()
    val doubleTapUp = codeSettings.doubleTapUp
    val haptics = LocalHapticFeedback.current
    val bookmarks by CodeBookmarks.state.collectAsStateWithLifecycle()
    ScreenScaffold(
        path.substringAfterLast('/').ifEmpty { repo.substringAfter('/') }, main, subtitle = "$repo · ${shownRef(ref)}",
        onUp = { main.reposUp(codeUp(repo, ref, path, codeSettings.arrowLeavesCode)) },
        actions = {
            IconButton(onClick = { goTo = true }) { Icon(Icons.Outlined.Search, stringResource(R.string.repos_go_to_file)) }
            CodeActions(
                repo, ref, path, isFile = false, main,
                onBranches = { refSheet = true },
                known = model.state.collectAsStateWithLifecycle().value.loaded != null,
                extra = { close ->
                    if (!AppGraph.session.guest) ReposMenuItem(R.string.repos_search_code) { close(); main.repos(RepoPaths.search(SearchScope.CODE, "repo:$repo ${if (path.isEmpty() || path.any { it.isWhitespace() }) "" else "path:$path "}")) }
                    if (canWrite) {
                        ReposMenuItem(R.string.repos_new_file) { close(); main.repos(RepoPaths.code(repo, CodeKind.NEW, ref, path)) }
                        ReposMenuItem(R.string.repos_upload_files) { close(); upload = true }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().underBars(padding)) {
            // the title already names the folder itself
            if ('/' in path) Breadcrumbs(repo, ref, path.substringBeforeLast('/'), main)
            val now by model.state.collectAsStateWithLifecycle()
            val gone = now.loaded == null && now.problem?.text == R.string.problem_not_found
            val dead = if (gone) bookmarks.firstOrNull { it.repo == repo && it.ref == ref && it.path == path } else null
            if (dead != null) {
                EmptyState(
                    RepoIcons.Bookmark, stringResource(R.string.repos_bookmark_dead), stringResource(R.string.repos_bookmark_dead_text, shownRef(ref)),
                    stringResource(R.string.repos_bookmark_remove),
                ) { CodeBookmarks.toggleWithSnack(dead); main.back() }
                return@Column
            }
            Loadable(model, onWeb = { main.webLink = RepoPaths.webUrl(repo, CodeKind.TREE, ref, path) }) { contents ->
                val entries = (contents as? Contents.Folder)?.entries.orEmpty()
                val list = rememberLazyListState()
                Box(Modifier.fillMaxSize()) {
                    androidx.compose.foundation.lazy.LazyColumn(
                        // rows take their own taps, so this only sees the empty space
                        state = list,
                        modifier = Modifier.fillMaxSize().then(
                            if (!doubleTapUp || path.isEmpty()) Modifier else Modifier.pointerInput(repo, ref, path) {
                                detectTapGestures(onDoubleTap = { haptics.performHapticFeedback(HapticFeedbackType.ContextClick); main.reposUp(RepoPaths.parent(repo, ref, path)) })
                            },
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        // leaves room to tap below a long list
                        contentPadding = listEnd(if (doubleTapUp && path.isNotEmpty()) 120.dp else 24.dp),
                    ) {
                        if (entries.isEmpty()) item { Text(stringResource(R.string.repos_empty_folder), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(entries.size, key = { entries[it].path }) { i ->
                            val entry = entries[i]
                            Listed(i, entries.size) {
                                Row(
                                    Modifier.fillMaxWidth().combinedClickable(
                                        onLongClickLabel = stringResource(R.string.repos_bookmark_add),
                                        onLongClick = if (entry.type == EntryType.SUBMODULE) null else {
                                            {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                CodeBookmarks.toggleWithSnack(CodeBookmark(repo, ref, entry.path, entry.type == EntryType.DIR))
                                            }
                                        },
                                    ) {
                                        when (entry.type) {
                                            EntryType.DIR -> main.repos(RepoPaths.code(repo, CodeKind.TREE, ref, entry.path))
                                            EntryType.SUBMODULE -> main.webLink = RepoPaths.webUrl(repo, CodeKind.TREE, ref, entry.path)
                                            else -> main.repos(RepoPaths.code(repo, CodeKind.BLOB, ref, entry.path))
                                        }
                                    }.padding(horizontal = 20.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val (icon, tint) = when (entry.type) {
                                        EntryType.DIR -> RepoIcons.Folder to MaterialTheme.colorScheme.primary
                                        EntryType.SUBMODULE -> RepoIcons.Submodule to MaterialTheme.colorScheme.primary
                                        else -> RepoIcons.File to MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    Icon(icon, stringResource(if (entry.type == EntryType.DIR) R.string.repos_folder else R.string.repos_file), Modifier.size(20.dp), tint = tint)
                                    Spacer(Modifier.width(16.dp))
                                    Text(entry.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                    if (bookmarks.any { it.repo == repo && it.ref == ref && it.path == entry.path }) {
                                        Icon(RepoIcons.Bookmark, stringResource(R.string.repos_bookmarked), Modifier.padding(horizontal = 8.dp).size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                    }
                                    if (entry.type == EntryType.FILE) Text(fileSize(context, entry.size), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        // GitHub stops there
                        if (entries.size >= 1000) item {
                            Column(Modifier.widthIn(max = ReadableWidth).padding(horizontal = 20.dp, vertical = 12.dp)) {
                                Text(stringResource(R.string.repos_folder_cut), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = { main.webLink = RepoPaths.webUrl(repo, CodeKind.TREE, ref, path) }) { Text(stringResource(R.string.open_in_web)) }
                            }
                        }
                    }
                    ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
                }
            }
        }
    }
    if (goTo) GoToFileSheet(repo, ref, main) { goTo = false }
    if (refSheet) RefSheet(repo, ref, onDismiss = { refSheet = false }) { next ->
        refSheet = false
        main.reposInstead(RepoPaths.code(repo, CodeKind.TREE, next, path))
    }
    if (upload) {
        val entries = (model.state.collectAsStateWithLifecycle().value.loaded?.value as? Contents.Folder)?.entries.orEmpty()
        UploadSheet(uploads, ref, path, entries.mapTo(mutableSetOf()) { it.name }, onPick = { picker.launch("*/*") }) { upload = false }
    }
}

/** the way down to [path], every step can be tapped */
@Composable
fun Breadcrumbs(repo: String, ref: String, path: String, main: MainViewModel) {
    val parts = path.split('/').filter { it.isNotEmpty() }
    val state = rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(parts.size) { state.scrollToItem(parts.size) }
    LazyRow(state = state, contentPadding = PaddingValues(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        item {
            Box(
                Modifier.size(40.dp).clip(CircleShape).clickable { main.reposUp(RepoPaths.code(repo, CodeKind.TREE, ref)) }, contentAlignment = Alignment.Center,
            ) { Icon(RepoIcons.Repo, repo, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) }
        }
        itemsIndexed(parts) { i, part ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("/", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    part, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clip(CircleShape).clickable { main.reposUp(RepoPaths.code(repo, CodeKind.TREE, ref, parts.take(i + 1).joinToString("/"))) }.padding(horizontal = 6.dp, vertical = 12.dp),
                )
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefSheet(repo: String, current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf("") }
    val branches: PagedModel<Branch> = viewModel(key = "repos:refsheet:branches:$repo") { PagedModel { p, r -> ReposSource.branchList(repo, p, r, details = false).chunk() } }
    val tags: PagedModel<Tag> = viewModel(key = "repos:refsheet:tags:$repo") { PagedModel { p, r -> ReposSource.tags(repo, p, r).chunk() } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxSize(0.85f)) {
            // on its side there is only room for the field and the list above the keyboard
            val low = LocalConfiguration.current.screenHeightDp < 480
            if (!low) Text(stringResource(R.string.repos_switch_ref), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            val tabs: @Composable (Modifier) -> Unit = { modifier ->
                PrimaryTabRow(selectedTabIndex = tab, modifier = modifier, containerColor = androidx.compose.ui.graphics.Color.Transparent) {
                    Tab(tab == 0, { tab = 0 }, text = { Text(stringResource(R.string.repos_branches)) }, unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                    Tab(tab == 1, { tab = 1 }, text = { Text(stringResource(R.string.repos_tags)) }, unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                PillField(
                    filter, { filter = it }, stringResource(R.string.repos_filter_refs),
                    Modifier.weight(1f).padding(horizontal = 16.dp, vertical = if (low) 0.dp else 8.dp), imeAction = ImeAction.Done,
                )
                if (low) tabs(Modifier.weight(1f))
            }
            if (!low) tabs(Modifier)
            val default = viewModel<LoadModel<Repo>>(key = "repos:repo:$repo") { LoadModel { ReposSource.repo(repo, it) } }
                .state.collectAsStateWithLifecycle().value.loaded?.value?.defaultBranch
            val locked = branches.state.collectAsStateWithLifecycle().value.items.filter { it.protected }.map { it.name }
            val row: @Composable (String) -> Unit = { name ->
                Row(Modifier.fillMaxWidth().clickable { onPick(name) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (tab == 0) RepoIcons.Branch else RepoIcons.Tag, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = if (name == current) FontWeight.Bold else null, modifier = Modifier.padding(start = 14.dp).weight(1f))
                    if (tab == 0 && name == default) Badge(stringResource(R.string.repos_default))
                    if (tab == 0 && name in locked) Mark(RepoIcons.Lock, stringResource(R.string.repos_protected))
                    if (name == current) Icon(io.github.professorengineergit.tentako.ui.TentakoIcons.Done, stringResource(R.string.repos_current), Modifier.padding(start = 6.dp).size(24.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
            Box(Modifier.weight(1f)) {
                if (tab == 0) FilteredRefs(repo, false, branches, filter, { it.name }, row) else FilteredRefs(repo, true, tags, filter, { it.name }, row)
            }
        }
    }
}

/** [names] null = still asking */
private class FoundRefs(val names: List<String>? = null, val problem: Problem? = null)

/** GitHub looks through all of them, the list may be hundreds of pages long */
@Composable
private fun <T> FilteredRefs(repo: String, tags: Boolean, model: PagedModel<T>, filter: String, name: (T) -> String, row: @Composable (String) -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val text = filter.trim()
    if (text.isEmpty()) {
        PagedList(model, stringResource(R.string.repos_none_yet), key = { name(it) }, icon = if (tags) RepoIcons.Tag else RepoIcons.Branch) { row(name(it)) }
        return
    }
    RefMatches(repo, tags, state.items.map(name), state.end, text, row)
}

/** [known] are the names already here, [all] when there are no others */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RefMatches(repo: String, tags: Boolean, known: List<String>, all: Boolean, text: String, row: @Composable (String) -> Unit) {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    val found by androidx.compose.runtime.produceState(FoundRefs(), repo, tags, text, all, attempt) {
        value = FoundRefs()
        if (all) { value = FoundRefs(emptyList()); return@produceState }
        kotlinx.coroutines.delay(300)
        value = try {
            FoundRefs(ReposSource.findRefs(repo, tags, text))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            FoundRefs(emptyList(), e.problem(context))
        }
    }
    val shown = (known.filter { it.contains(text, ignoreCase = true) } + found.names.orEmpty()).distinct()
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize().imePadding(), rememberListStateOf(tags, text), horizontalAlignment = Alignment.CenterHorizontally, contentPadding = listEnd()) {
        items(shown.size, key = { shown[it] }) { i -> Listed(i, shown.size) { row(shown[i]) } }
        item {
            val problem = found.problem
            when {
                problem != null -> ProblemLine(problem) { attempt++ }
                found.names == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) }
                shown.isEmpty() -> Text(stringResource(R.string.repos_no_refs), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
            }
            if (!all && AppGraph.session.guest) Text(
                stringResource(R.string.repos_filter_loaded_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
    }
}
