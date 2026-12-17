package io.github.professorengineergit.tentako.features.repos

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold

/** Works out ref and path of a github.com link, then shows the page. */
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
                if (problem != null) ProblemState(problem, { main.webLink = "https://github.com/${page.repo}" }) { model.load(true) } else LoadingIndicator()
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
        else -> CodeScreen(page.repo, ref, path, page.lines, main)
    }
}

/** A folder or a file at a ref. GitHub answers both under the same address. */
@Composable
fun CodeScreen(repo: String, ref: String, path: String, lines: LineRange?, main: MainViewModel) {
    val model: LoadModel<Contents> = viewModel(key = "repos:contents:$repo:$ref:$path") { LoadModel { ReposSource.contents(repo, ref, path, it) } }
    val state by model.state.collectAsStateWithLifecycle()
    val contents = state.loaded?.value
    if (contents is Contents.File) {
        FileScreen(repo, ref, path, contents.blob, lines, model, main)
    } else {
        FolderScreen(repo, ref, path, model, main)
    }
}

@Composable
private fun FolderScreen(repo: String, ref: String, path: String, model: LoadModel<Contents>, main: MainViewModel) {
    var refSheet by rememberSaveable { mutableStateOf(false) }
    var upload by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    ScreenScaffold(
        path.substringAfterLast('/').ifEmpty { repo.substringAfter('/') }, main, subtitle = "$repo · $ref",
        actions = {
            CodeActions(
                repo, ref, path, isFile = false, main,
                onBranches = { refSheet = true },
                extra = { close ->
                    ReposMenuItem(R.string.repos_new_file) { close(); main.repos(RepoPaths.code(repo, CodeKind.NEW, ref, path)) }
                    ReposMenuItem(R.string.repos_upload_files) { close(); upload = true }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Breadcrumbs(repo, ref, path, main)
            Loadable(model, onWeb = { main.webLink = RepoPaths.webUrl(repo, CodeKind.TREE, ref, path) }) { contents ->
                val entries = (contents as? Contents.Folder)?.entries.orEmpty()
                androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (entries.isEmpty()) item { Text(stringResource(R.string.repos_empty_folder), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(entries.size, key = { entries[it].path }) { i ->
                        val entry = entries[i]
                        Listed(i, entries.size) {
                            Row(
                                Modifier.fillMaxWidth().clickable {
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
                                if (entry.type == EntryType.FILE) Text(fileSize(context, entry.size), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
    if (refSheet) RefSheet(repo, ref, onDismiss = { refSheet = false }) { next ->
        refSheet = false
        main.repos(RepoPaths.code(repo, CodeKind.TREE, next, path))
    }
    if (upload) UploadSheet(repo, ref, path, onDismiss = { upload = false }) { model.load(true) }
}

/** The path as tappable parts: repository root, then each folder. */
@Composable
fun Breadcrumbs(repo: String, ref: String, path: String, main: MainViewModel) {
    val parts = path.split('/').filter { it.isNotEmpty() }
    val state = rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(parts.size) { if (parts.isNotEmpty()) state.scrollToItem(parts.size) }
    LazyRow(state = state, contentPadding = PaddingValues(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        item {
            Text(
                repo.substringAfter('/'), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { main.repos(RepoPaths.code(repo, CodeKind.TREE, ref)) }.padding(vertical = 8.dp),
            )
        }
        itemsIndexed(parts) { i, part ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(" / ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val last = i == parts.lastIndex
                Text(
                    part, style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (last) FontWeight.SemiBold else null,
                    color = if (last) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.then(
                        if (last) Modifier else Modifier.clickable { main.repos(RepoPaths.code(repo, CodeKind.TREE, ref, parts.take(i + 1).joinToString("/"))) },
                    ).padding(vertical = 8.dp),
                )
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/** Switches between branches and tags, with a filter. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefSheet(repo: String, current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf("") }
    val branches: PagedModel<Branch> = viewModel(key = "repos:refsheet:branches:$repo") { PagedModel { p, r -> ReposSource.branches(repo, p, r).chunk() } }
    val tags: PagedModel<Tag> = viewModel(key = "repos:refsheet:tags:$repo") { PagedModel { p, r -> ReposSource.tags(repo, p, r).chunk() } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxSize(0.85f)) {
            Text(stringResource(R.string.repos_switch_ref), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            PillField(
                filter, { filter = it }, stringResource(R.string.repos_filter_refs),
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), imeAction = ImeAction.Done,
            )
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text(stringResource(R.string.repos_branches)) })
                Tab(tab == 1, { tab = 1 }, text = { Text(stringResource(R.string.repos_tags)) })
            }
            val row: @Composable (String) -> Unit = { name ->
                Row(Modifier.fillMaxWidth().clickable { onPick(name) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (tab == 0) RepoIcons.Branch else RepoIcons.Tag, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = if (name == current) FontWeight.Bold else null, modifier = Modifier.padding(start = 14.dp).weight(1f))
                    if (name == current) Icon(io.github.professorengineergit.tentako.ui.TentakoIcons.Done, stringResource(R.string.repos_current), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
            Box(Modifier.weight(1f)) {
                if (tab == 0) FilteredRefs(branches, filter, { it.name }, row) else FilteredRefs(tags, filter, { it.name }, row)
            }
        }
    }
}

@Composable
private fun <T> FilteredRefs(model: PagedModel<T>, filter: String, name: (T) -> String, row: @Composable (String) -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    if (filter.isBlank()) {
        PagedList(model, stringResource(R.string.repos_none_yet), key = { name(it) }) { row(name(it)) }
    } else {
        val shown = state.items.filter { name(it).contains(filter.trim(), ignoreCase = true) }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize()) {
            items(shown.size) { i -> Column { row(name(shown[i])); HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) } }
            if (!state.end) item {
                Text(stringResource(R.string.repos_filter_loaded_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
                androidx.compose.runtime.LaunchedEffect(Unit) { model.more() }
            }
        }
    }
}
