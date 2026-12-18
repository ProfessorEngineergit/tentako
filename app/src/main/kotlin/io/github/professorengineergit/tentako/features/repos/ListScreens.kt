package io.github.professorengineergit.tentako.features.repos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.WorkItem
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.timeText
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
private fun repoModel(repo: String): LoadModel<Repo> = viewModel(key = "repos:repo:$repo") { LoadModel { ReposSource.repo(repo, it) } }

/** History of a branch, or of one file or folder in it. */
@Composable
fun CommitsScreen(repo: String, ref: String, path: String, main: MainViewModel) {
    val model: PagedModel<CommitItem> = viewModel(key = "repos:commits:$repo:$ref:$path") { PagedModel { p, r -> ReposSource.commits(repo, ref, path, p, r).chunk() } }
    var refSheet by rememberSaveable { mutableStateOf(false) }
    ScreenScaffold(
        stringResource(R.string.repos_commits), main, subtitle = listOf(repo, ref, path).filter { it.isNotEmpty() }.joinToString(" · "),
        actions = { IconButton(onClick = { refSheet = true }) { Icon(RepoIcons.Branch, stringResource(R.string.repos_switch_ref)) } },
    ) { padding ->
        PagedList(model, stringResource(R.string.repos_none_yet), Modifier.padding(padding), key = { it.sha }, onWeb = { main.webLink = "https://github.com/$repo/commits" }) { c ->
            Row(Modifier.fillMaxWidth().clickable { main.openLink("https://github.com/$repo/commit/${c.sha}") }.rowPadding()) {
                Avatar(c.authorLogin ?: c.authorName, c.authorAvatar, 28.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "${c.authorLogin ?: c.authorName} · ${timeText(c.date)}", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                        )
                        if (c.verified) Badge(stringResource(R.string.repos_verified), LocalStateColors.current.open)
                    }
                }
                Text(c.sha.take(7), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
    if (refSheet) RefSheet(repo, ref, onDismiss = { refSheet = false }) { next ->
        refSheet = false
        main.repos(RepoPaths.code(repo, CodeKind.COMMITS, next, path))
    }
}

/** The pull requests of a repository, with state and sort. */
@Composable
fun PullsScreen(repo: String, main: MainViewModel) {
    var state by rememberSaveable { mutableStateOf("open") }
    var sort by rememberSaveable { mutableStateOf("created") }
    var menu by remember { mutableStateOf(false) }
    val model: PagedModel<PullItem> = viewModel(key = "repos:pulls:$repo:$state:$sort") { PagedModel { p, r -> ReposSource.pulls(repo, state, sort, p, r).chunk() } }
    ScreenScaffold(
        stringResource(R.string.repos_pulls), main, subtitle = repo,
        actions = {
            IconButton(onClick = { menu = true }) { Icon(RepoIcons.Filter, stringResource(R.string.repos_sort)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                listOf(
                    "created" to R.string.repos_sort_newest, "created-asc" to R.string.repos_sort_oldest, "updated" to R.string.repos_sort_updated,
                    "popularity" to R.string.repos_sort_comments, "long-running" to R.string.repos_sort_long_running,
                ).forEach { (value, label) -> ReposMenuItem(label, checked = sort == value) { sort = value; menu = false } }
            }
            IconButton(onClick = { main.webLink = "https://github.com/$repo/pulls" }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { main.openLink("https://github.com/$repo/compare") },
                icon = { Icon(TentakoIcons.PullRequest, null) },
                text = { Text(stringResource(R.string.repos_new_pull)) },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("open" to R.string.state_open, "closed" to R.string.state_closed, "all" to R.string.repos_any)) { (value, label) ->
                    FilterChip(selected = state == value, onClick = { state = value }, label = { Text(stringResource(label)) })
                }
            }
            PagedList(model, stringResource(R.string.repos_no_pulls), key = { it.number }, onWeb = { main.webLink = "https://github.com/$repo/pulls" }) { pr ->
                IssueRow(WorkItem(repo, pr.number, pr.title, pr.state, true, pr.author, pr.updatedAt, 0, "https://github.com/$repo/pull/${pr.number}")) {
                    main.navigate(Route.Thread(repo, pr.number, pr.title))
                }
            }
        }
    }
}

@Composable
fun ReleasesScreen(repo: String, main: MainViewModel) {
    val model: PagedModel<Release> = viewModel(key = "repos:releases:$repo") { PagedModel { p, r -> ReposSource.releases(repo, p, r).chunk() } }
    val state by model.state.collectAsStateWithLifecycle()
    val latest = state.items.firstOrNull { !it.draft && !it.prerelease }?.tag
    val info = repoModel(repo).state.collectAsStateWithLifecycle().value.loaded?.value
    val canPush = info?.canPush == true || AppGraph.session.demo
    var creating by rememberSaveable { mutableStateOf(false) }
    io.github.professorengineergit.tentako.features.people.OnSent("repos:release-new:$repo") { model.refresh() }
    ScreenScaffold(
        stringResource(R.string.repos_releases), main, subtitle = repo,
        actions = { IconButton(onClick = { main.webLink = "https://github.com/$repo/releases" }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) } },
        floatingActionButton = {
            if (canPush) {
                ExtendedFloatingActionButton(
                    onClick = { creating = true },
                    icon = { Icon(RepoIcons.Plus, null) },
                    text = { Text(stringResource(R.string.repos_new_release)) },
                )
            }
        },
    ) { padding ->
        PagedList(model, stringResource(R.string.repos_no_releases), Modifier.padding(padding), key = { it.tag }, onWeb = { main.webLink = "https://github.com/$repo/releases" }) { release ->
            Row(Modifier.fillMaxWidth().clickable { main.repos(RepoPaths.release(repo, release.tag)) }.rowPadding()) {
                Icon(TentakoIcons.Release, null, Modifier.padding(top = 2.dp).size(20.dp), tint = if (release.tag == latest) LocalStateColors.current.open else MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(release.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        ReleaseBadges(release, latest)
                    }
                    Text(
                        listOfNotNull(release.tag, release.author, release.publishedAt?.let { timeText(it) }).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    if (creating) NewReleaseSheet(repo, info?.defaultBranch ?: "main", latest) { creating = false }
}

@Composable
private fun ReleaseBadges(release: Release, latest: String?) {
    when {
        release.draft -> Badge(stringResource(R.string.state_draft))
        release.prerelease -> Badge(stringResource(R.string.repos_prerelease), MaterialTheme.colorScheme.tertiary)
        release.tag == latest -> Badge(stringResource(R.string.repos_latest), LocalStateColors.current.open)
    }
}

/** One release: notes and downloads. Downloads open in the browser, after asking. */
@Composable
fun ReleaseScreen(repo: String, tag: String?, main: MainViewModel) {
    val model: LoadModel<Release> = viewModel(key = "repos:release:$repo:$tag") { LoadModel { ReposSource.release(repo, tag, it) } }
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val zipName = stringResource(R.string.repos_source_zip)
    val tarName = stringResource(R.string.repos_source_tar)
    var download by remember { mutableStateOf<Asset?>(null) }
    val release = state.loaded?.value
    ScreenScaffold(
        release?.title ?: tag ?: stringResource(R.string.repos_latest), main, subtitle = repo,
        actions = {
            release?.let { r ->
                IconButton(onClick = { shareText(context, r.webUrl) }) { Icon(Icons.Outlined.Share, stringResource(R.string.share)) }
                IconButton(onClick = { main.webLink = r.webUrl }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }
            }
        },
    ) { padding ->
        Loadable(model, Modifier.padding(padding), onWeb = { main.webLink = "https://github.com/$repo/releases" }) { r ->
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(RepoIcons.Tag, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(r.tag, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelLarge)
                            ReleaseBadges(r, if (tag == null) r.tag else null)
                        }
                        Text(
                            listOfNotNull(r.author, r.publishedAt?.let { timeText(it) }).joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (r.body.isNotBlank()) MarkdownText(ReadmeLinks.rewrite(r.body, repo, r.tag, "", false), Modifier.padding(top = 8.dp))
                    }
                }
                item { Box(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) { io.github.professorengineergit.tentako.ui.SectionHeader(stringResource(R.string.repos_assets)) } }
                val sources = listOf(
                    Asset(zipName, -1, -1, "https://github.com/$repo/archive/refs/tags/${RepoPaths.encodePath(r.tag)}.zip"),
                    Asset(tarName, -1, -1, "https://github.com/$repo/archive/refs/tags/${RepoPaths.encodePath(r.tag)}.tar.gz"),
                )
                val all = r.assets + sources
                itemsIndexed(all, key = { _, it -> it.url }) { index, asset ->
                    Listed(index, all.size) {
                        Row(Modifier.fillMaxWidth().clickable { download = asset }.rowPadding(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(RepoIcons.Download, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(asset.name, style = MaterialTheme.typography.bodyLarge)
                                if (asset.size >= 0) {
                                    Text(
                                        "${fileSize(context, asset.size)} · ${pluralStringResource(R.plurals.repos_downloads, asset.downloads, asset.downloads)}",
                                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    download?.let { asset ->
        AlertDialog(
            onDismissRequest = { download = null },
            title = { Text(stringResource(R.string.repos_download_title, asset.name)) },
            text = { Text(if (asset.size >= 0) stringResource(R.string.repos_download_text_size, fileSize(context, asset.size)) else stringResource(R.string.repos_download_text)) },
            confirmButton = {
                TextButton(onClick = {
                    download = null
                    if (Downloads.enqueue(context, asset.url, asset.name)) {
                        io.github.professorengineergit.tentako.ui.Snacks.show(io.github.professorengineergit.tentako.ui.Snack(R.string.repos_snack_downloading, listOf(asset.name)))
                    } else main.webLink = asset.url
                }) { Text(stringResource(R.string.repos_download)) }
            },
            dismissButton = { TextButton(onClick = { download = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Branches (with create, compare and delete for maintainers) or tags. */
@Composable
fun BranchesScreen(repo: String, tags: Boolean, main: MainViewModel) {
    val repoState by repoModel(repo).state.collectAsStateWithLifecycle()
    val info = repoState.loaded?.value
    val canPush = info?.canPush == true || AppGraph.session.demo
    val pending by AppGraph.outbox.state.collectAsStateWithLifecycle()
    var create by rememberSaveable { mutableStateOf(false) }
    var delete by rememberSaveable { mutableStateOf<String?>(null) }
    if (tags) {
        val model: PagedModel<Tag> = viewModel(key = "repos:tags:$repo") { PagedModel { p, r -> ReposSource.tags(repo, p, r).chunk() } }
        ScreenScaffold(stringResource(R.string.repos_tags), main, subtitle = repo) { padding ->
            PagedList(model, stringResource(R.string.repos_none_yet), Modifier.padding(padding), key = { it.name }) { t ->
                Row(Modifier.fillMaxWidth().clickable { main.repos(RepoPaths.code(repo, CodeKind.TREE, t.name)) }.rowPadding(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(RepoIcons.Tag, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(t.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 14.dp).weight(1f))
                    Text(t.sha.take(7), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        return
    }
    val model: PagedModel<Branch> = viewModel(key = "repos:branches:$repo") { PagedModel { p, r -> ReposSource.branches(repo, p, r).chunk() } }
    val state by model.state.collectAsStateWithLifecycle()
    val changes = ReposActions.pendingBranches(pending, repo)
    val deleting = changes.filter { !it.second }.map { it.first }.toSet()
    val creating = changes.filter { it.second }.map { it.first }.filter { name -> state.items.none { it.name == name } }
    ScreenScaffold(
        stringResource(R.string.repos_branches), main, subtitle = repo,
        floatingActionButton = {
            if (canPush) ExtendedFloatingActionButton(onClick = { create = true }, icon = { Icon(RepoIcons.Plus, null) }, text = { Text(stringResource(R.string.repos_new_branch)) })
        },
    ) { padding ->
        PagedList(
            model, stringResource(R.string.repos_none_yet), Modifier.padding(padding), key = { it.name },
            header = {
                items(creating, key = { "new:$it" }) { name ->
                    Listed { BranchRow(name, isDefault = false, protected = false, note = stringResource(R.string.pending_soon), menu = null) {} }
                }
            },
        ) { b ->
            if (b.name !in deleting) {
                val isDefault = b.name == info?.defaultBranch
                BranchRow(b.name, isDefault, b.protected, note = null, menu = { close ->
                    ReposMenuItem(R.string.repos_compare) {
                        close()
                        main.openLink("https://github.com/$repo/compare/${RepoPaths.encodePath(info?.defaultBranch ?: "main")}...${RepoPaths.encodePath(b.name)}")
                    }
                    ReposMenuItem(R.string.repos_commits) { close(); main.repos(RepoPaths.code(repo, CodeKind.COMMITS, b.name)) }
                    if (canPush && !isDefault && !b.protected) ReposMenuItem(R.string.repos_delete_branch) { close(); delete = b.name }
                }) { main.repos(RepoPaths.code(repo, CodeKind.TREE, b.name)) }
            }
        }
    }
    if (create) {
        NewBranchDialog(state.items, info?.defaultBranch ?: state.items.firstOrNull()?.name.orEmpty(), onDismiss = { create = false }) { name, from ->
            create = false
            ReposActions.createBranch(repo, name, from.sha)
            if (AppGraph.session.demo) model.refresh(false)
        }
    }
    delete?.let { name ->
        AlertDialog(
            onDismissRequest = { delete = null },
            title = { Text(stringResource(R.string.repos_delete_branch_title, name)) },
            text = { Text(stringResource(R.string.repos_delete_branch_text, repo)) },
            confirmButton = {
                TextButton(onClick = {
                    delete = null
                    ReposActions.deleteBranch(repo, name)
                    if (AppGraph.session.demo) model.refresh(false)
                }) { Text(stringResource(R.string.repos_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { delete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun BranchRow(name: String, isDefault: Boolean, protected: Boolean, note: String?, menu: (@Composable (close: () -> Unit) -> Unit)?, onClick: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = menu?.let { { open = true } }).padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(RepoIcons.Branch, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isDefault) Badge(stringResource(R.string.repos_default))
                if (protected) Badge(stringResource(R.string.repos_protected))
                if (note != null) Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (menu != null) {
            IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) { menu { open = false } }
        } else {
            Spacer(Modifier.size(48.dp))
        }
    }
}

@Composable
private fun NewBranchDialog(branches: List<Branch>, default: String, onDismiss: () -> Unit, onCreate: (String, Branch) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableStateOf(default) }
    var pick by remember { mutableStateOf(false) }
    val source = branches.firstOrNull { it.name == from }
    val valid = BranchNames.isValid(name) && branches.none { it.name == name }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.repos_new_branch)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it.trim() }, singleLine = true, label = { Text(stringResource(R.string.repos_branch_name)) },
                    isError = name.isNotEmpty() && !valid,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                )
                Row(Modifier.clickable { pick = true }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.repos_branch_from, from), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
                DropdownMenu(expanded = pick, onDismissRequest = { pick = false }) {
                    branches.forEach { b -> androidx.compose.material3.DropdownMenuItem(text = { Text(b.name) }, onClick = { from = b.name; pick = false }) }
                }
            }
        },
        confirmButton = { TextButton(enabled = valid && source != null, onClick = { onCreate(name, source!!) }) { Text(stringResource(R.string.repos_create)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Contributors, forks or stargazers. */
@Composable
fun PeopleScreen(repo: String, section: RepoSection, main: MainViewModel) {
    val model: PagedModel<Person> = viewModel(key = "repos:people:$repo:${section.key}") { PagedModel { p, r -> ReposSource.people(repo, section, p, r).chunk() } }
    val title = when (section) {
        RepoSection.FORKS -> R.string.repos_forks
        RepoSection.STARGAZERS -> R.string.repos_stargazers
        else -> R.string.repos_contributors
    }
    ScreenScaffold(stringResource(title), main, subtitle = repo) { padding ->
        PagedList(model, stringResource(R.string.repos_none_yet), Modifier.padding(padding), key = { it.login }) { person ->
            val detail = when (section) {
                RepoSection.CONTRIBUTORS -> person.contributions?.let { pluralStringResource(R.plurals.repos_contributions, it, it) }
                RepoSection.FORKS -> person.contributions?.let { stringResource(R.string.repos_count_stars, compactCount(it)) }
                else -> null
            }
            PersonRow(person, detail) {
                if (section == RepoSection.FORKS) main.repos(RepoPaths.repo(person.login)) else main.openLink("https://github.com/${person.login}")
            }
        }
    }
}

/** A new release: tag (made from the target if it does not exist yet), title, notes, draft or pre-release. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewReleaseSheet(repo: String, defaultBranch: String, latest: String?, onDismiss: () -> Unit) {
    val key = "repos:release-new:$repo"
    var tag by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf(defaultBranch) }
    var title by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf(AppGraph.drafts.get(key)) }
    var generate by rememberSaveable { mutableStateOf(true) }
    var prerelease by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(notes) { kotlinx.coroutines.delay(300); AppGraph.drafts.put(key, notes) }
    val validTag = tag.isNotBlank() && tag.none { it.isWhitespace() || it in "~^:?*[\\" } && !tag.startsWith('/') && !tag.endsWith('/')
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.repos_new_release), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                tag, { tag = it.trim() }, label = { Text(stringResource(R.string.repos_release_tag)) }, singleLine = true,
                placeholder = { Text(latest?.let { stringResource(R.string.repos_release_tag_after, it) } ?: "v1.0.0") },
                isError = tag.isNotEmpty() && !validTag, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(target, { target = it.trim() }, label = { Text(stringResource(R.string.repos_release_target)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.repos_release_target_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.repos_release_title)) }, placeholder = { Text(tag.ifBlank { "v1.0.0" }) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.repos_release_notes)) }, minLines = 4, maxLines = 12, modifier = Modifier.fillMaxWidth())
            ReleaseToggle(stringResource(R.string.repos_release_generate), stringResource(R.string.repos_release_generate_hint), generate) { generate = it }
            ReleaseToggle(stringResource(R.string.repos_prerelease), null, prerelease) { prerelease = it }
            ReleaseToggle(stringResource(R.string.repos_release_draft), stringResource(R.string.repos_release_draft_hint), draft) { draft = it }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                Spacer(Modifier.width(8.dp))
                Button(enabled = validTag && target.isNotBlank(), onClick = {
                    val body = buildJsonObject {
                        put("tag_name", tag)
                        put("target_commitish", target)
                        put("name", title.trim().ifEmpty { tag })
                        if (notes.isNotBlank()) put("body", notes.trim())
                        put("draft", draft)
                        put("prerelease", prerelease)
                        put("generate_release_notes", generate)
                    }.toString()
                    if (AppGraph.session.demo) Snacks.show(Snack(R.string.repos_demo_not_sent))
                    else {
                        AppGraph.outbox.add(Outbox.Kind.REQUEST, AppGraph.settings.value.undoSeconds * 1000L, method = "POST", path = "/repos/$repo/releases", body = body, idempotent = false, tag = key)
                        Snacks.show(Snack(R.string.repos_snack_release, listOf(tag)))
                    }
                    AppGraph.drafts.put(key, "")
                    onDismiss()
                }) { Text(stringResource(if (draft) R.string.repos_release_save_draft else R.string.repos_release_publish)) }
            }
        }
    }
}

@Composable
private fun ReleaseToggle(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked, onChange)
    }
}
