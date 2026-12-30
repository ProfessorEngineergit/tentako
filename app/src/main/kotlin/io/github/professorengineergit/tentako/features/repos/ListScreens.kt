package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.ui.oneLine
import io.github.professorengineergit.tentako.features.people.Collapsible
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import io.github.professorengineergit.tentako.features.issues.MarkdownField
import io.github.professorengineergit.tentako.ui.askForUpdate
import io.github.professorengineergit.tentako.data.Updates
import io.github.professorengineergit.tentako.BuildConfig
import kotlinx.serialization.json.JsonObject
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import io.github.professorengineergit.tentako.features.people.OnSent
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.Loaded
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.FilterChip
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
import io.github.professorengineergit.tentako.ui.CodeFont
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.ToTop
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
import io.github.professorengineergit.tentako.ui.timeText
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
private fun repoModel(repo: String): LoadModel<Repo> = viewModel(key = "repos:repo:$repo") { LoadModel { ReposSource.repo(repo, it) } }

/** branch history, or of one path in it */
@Composable
fun CommitsScreen(repo: String, ref: String, path: String, main: MainViewModel) {
    val model: PagedModel<CommitItem> = viewModel(key = "repos:commits:$repo:$ref:$path") { PagedModel { p, r -> ReposSource.commits(repo, ref, path, p, r).chunk() } }
    var refSheet by rememberSaveable { mutableStateOf(false) }
    ScreenScaffold(
        stringResource(R.string.repos_commits), main, subtitle = listOf(repo, shownRef(ref), path).filter { it.isNotEmpty() }.joinToString(" · "),
        actions = {
            IconButton(onClick = { refSheet = true }) { Icon(RepoIcons.Branch, stringResource(R.string.repos_switch_ref)) }
            WebMenu(main, RepoPaths.webUrl(repo, CodeKind.COMMITS, ref, path))
        },
    ) { padding ->
        PagedList(model, stringResource(R.string.repos_none_yet), Modifier.underBars(padding), key = { it.sha }, icon = TentakoIcons.Commit, onWeb = { main.webLink = RepoPaths.webUrl(repo, CodeKind.COMMITS, ref, path) }) { c ->
            Row(Modifier.fillMaxWidth().clickable { main.openLink("${Hosts.web}/$repo/commit/${c.sha}") }.rowPadding()) {
                Avatar(c.authorLogin ?: c.authorName, c.authorAvatar, 28.dp, profile = c.authorLogin != null)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(Emoji.replace(c.title), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (largeText()) ShortSha(c.sha)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NameAndDate(c.authorLogin ?: c.authorName, timeText(c.date), Modifier.weight(1f, fill = false))
                        if (c.verified) Icon(RepoIcons.Verified, stringResource(R.string.repos_verified), Modifier.size(16.dp), tint = LocalStateColors.current.open)
                    }
                }
                if (!largeText()) ShortSha(c.sha, Modifier.padding(start = 8.dp))
            }
        }
    }
    if (refSheet) RefSheet(repo, ref, onDismiss = { refSheet = false }) { next ->
        refSheet = false
        main.reposInstead(RepoPaths.code(repo, CodeKind.COMMITS, next, path))
    }
}

@Composable
fun ReleasesScreen(repo: String, main: MainViewModel, create: Boolean = false) {
    val model: PagedModel<Release> = viewModel(key = "repos:releases:$repo") { PagedModel { p, r -> ReposSource.releases(repo, p, r).chunk() } }
    val state by model.state.collectAsStateWithLifecycle()
    val latestModel = latestModel(repo)
    val latest = latestModel.state.collectAsStateWithLifecycle().value.loaded?.value
    val info = repoModel(repo).state.collectAsStateWithLifecycle().value.loaded?.value
    val canPush = info.takesChanges()
    var creating by rememberSaveable { mutableStateOf(false) }
    // outlives the sheet, so Undo can bring it back
    var form by rememberSaveable(stateSaver = ReleaseForm.Saver) { mutableStateOf(ReleaseForm()) }
    fun start() {
        if (form.notes.isEmpty()) form = form.copy(notes = AppGraph.drafts.get(releaseKey(repo)))
        creating = true
    }
    // from a link, as soon as it is known that this account may
    var asked by rememberSaveable { mutableStateOf(create) }
    LaunchedEffect(canPush) { if (asked && canPush) { asked = false; start() } }
    listOf(releaseKey(repo), ReposActions.releaseTag(repo, null)).forEach { tag -> OnSent(tag) { model.refresh(); latestModel.load(true) } }
    val pending by AppGraph.outbox.state.collectAsStateWithLifecycle()
    val sent by Freshness.recent.collectAsStateWithLifecycle()
    fun shown(release: Release) = ReposActions.shownRelease(release, pending, sent, repo, state.fetchedAt)
    ScreenScaffold(
        stringResource(R.string.repos_releases), main, subtitle = repo,
        actions = { WebMenu(main, "${Hosts.web}/$repo/releases") },
        floatingActionButton = {
            if (canPush) {
                ExtendedFloatingActionButton(
                    onClick = { start() },
                    icon = { Icon(RepoIcons.Plus, stringResource(R.string.repos_new_release)) },
                    text = { Text(stringResource(R.string.repos_new_release)) },
                )
            }
        },
    ) { padding ->
        PagedList(model, stringResource(R.string.repos_no_releases), Modifier.underBars(padding), key = { "${it.id}:${it.tag}" }, icon = TentakoIcons.Release, visible = { shown(it) != null }, onWeb = { main.webLink = "${Hosts.web}/$repo/releases" }) { loaded ->
            val release = shown(loaded) ?: loaded
            Row(Modifier.fillMaxWidth().clickable { main.repos(if (release.draft) RepoPaths.draft(repo, release.id) else RepoPaths.release(repo, release.tag)) }.rowPadding()) {
                Icon(TentakoIcons.Release, null, Modifier.padding(top = 2.dp).size(20.dp), tint = if (release.tag == latest) LocalStateColors.current.open else MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(Emoji.replace(release.title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        ReleaseBadges(release, latest)
                    }
                    FactRow {
                        // often the title is the tag
                        if (release.title != release.tag) Stat(RepoIcons.Tag, release.tag)
                        NameAndDate(release.author, release.publishedAt?.let { timeText(it) }.orEmpty())
                    }
                }
            }
        }
    }
    if (creating) NewReleaseSheet(repo, info?.defaultBranch ?: "main", latest, form, { main.webLink = "${Hosts.web}/$repo/releases/new" }, { form = it }, onDismiss = { creating = false }) {
        creating = false
        val sent = form
        form = ReleaseForm()
        sendRelease(repo, sent, info?.defaultBranch ?: "main") { form = sent; creating = true }
    }
}

@Composable
private fun latestModel(repo: String): LoadModel<String?> = viewModel(key = "repos:latest:$repo") { LoadModel { ReposSource.latestTag(repo, it) } }

/** orange on github.com too, readable on both themes */
internal val PrereleaseColor @Composable get() = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color(0xFFE3A05C) else Color(0xFF9A5B00)

@Composable
private fun ReleaseBadges(release: Release, latest: String?) {
    when {
        release.draft -> Badge(stringResource(R.string.state_draft))
        release.prerelease -> Badge(stringResource(R.string.repos_prerelease), PrereleaseColor)
        release.tag == latest -> Badge(stringResource(R.string.repos_latest), LocalStateColors.current.open)
    }
}

@Composable
private fun OwnUpdate(release: Release) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var looking by remember { mutableStateOf(false) }
    val newer = Updates.newer(release.tag, BuildConfig.VERSION_NAME)
    Box(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) {
        androidx.compose.material3.Surface(
            color = MaterialTheme.colorScheme.primaryContainer, shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(Modifier.padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.update_from, BuildConfig.VERSION_NAME), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                if (newer) androidx.compose.material3.Button(enabled = !looking, onClick = {
                    looking = true
                    scope.launch { askForUpdate(context); looking = false }
                }) { Text(stringResource(R.string.update_install)) }
            }
        }
    }
}

@Composable
fun ReleaseScreen(repo: String, tag: String?, draft: Long?, main: MainViewModel) {
    val model: LoadModel<Release> = viewModel(key = "repos:release:$repo:$tag:$draft") {
        LoadModel { if (draft != null) ReposSource.release(repo, draft, it) else ReposSource.release(repo, tag, it) }
    }
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val zipName = stringResource(R.string.repos_source_zip)
    val tarName = stringResource(R.string.repos_source_tar)
    var download by remember { mutableStateOf<Asset?>(null) }
    val pending by AppGraph.outbox.state.collectAsStateWithLifecycle()
    val sent by Freshness.recent.collectAsStateWithLifecycle()
    fun shown(release: Release) = ReposActions.shownRelease(release, pending, sent, repo, state.loaded?.fetchedAt) ?: release
    val release = state.loaded?.value?.let(::shown)
    val latestModel = latestModel(repo)
    val latest = latestModel.state.collectAsStateWithLifecycle().value.loaded?.value
    val canPush = repoModel(repo).state.collectAsStateWithLifecycle().value.loaded?.value.takesChanges()
    var edit by rememberSaveable(stateSaver = ReleaseEdit.Saver) { mutableStateOf<ReleaseEdit?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    if (release != null) OnSent(ReposActions.releaseTag(repo, release.id)) { model.load(true); latestModel.load(true) }
    fun fetch(asset: Asset) {
        if (Downloads.enqueue(context, asset.apiUrl.takeIf { release?.draft == true } ?: asset.url, asset.name)) Snacks.show(Snack(R.string.repos_snack_downloading, listOf(asset.name)))
        else main.webLink = asset.url
    }
    ScreenScaffold(
        release?.title?.let(Emoji::replace) ?: tag ?: stringResource(R.string.repos_latest), main, subtitle = repo,
        actions = {
            release?.let { r ->
                IconButton(onClick = { shareText(context, r.webUrl) }) { Icon(Icons.Outlined.Share, stringResource(R.string.share)) }
                WebMenu(main, r.webUrl, extra = { close ->
                    if (canPush) {
                        if (r.draft) ReposMenuItem(R.string.repos_release_publish) { close(); ReposActions.publishRelease(repo, r) }
                        ReposMenuItem(R.string.repos_release_edit) { close(); edit = edit ?: ReleaseEdit.of(r, latest); editing = true }
                    }
                }, last = { close ->
                    if (canPush) ReposMenuItem(R.string.repos_release_delete, danger = true) {
                        close()
                        // with time to take it back there is no need to ask
                        if (AppGraph.settings.value.undoSeconds > 0 || AppGraph.session.demo) { if (ReposActions.deleteRelease(repo, r)) main.back() } else deleting = true
                    }
                })
            }
        },
    ) { padding ->
        Loadable(model, Modifier.underBars(padding), onWeb = { main.webLink = "${Hosts.web}/$repo/releases" }) { loaded ->
            val r = shown(loaded)
            val abis = android.os.Build.SUPPORTED_ABIS.toList()
            val list = rememberLazyListState()
            var kind by rememberSaveable { mutableStateOf<String?>(null) }
            Box(Modifier.fillMaxSize()) {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), list, contentPadding = listEnd(), horizontalAlignment = Alignment.CenterHorizontally) {
                    item {
                        Column(Modifier.readable().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(RepoIcons.Tag, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                // a draft has no tag to look at yet
                                Text(
                                    r.tag, Modifier.weight(1f, fill = false).then(if (r.draft) Modifier else Modifier.clip(CircleShape).clickable(onClickLabel = stringResource(R.string.repos_code)) { main.repos(RepoPaths.code(repo, CodeKind.TREE, r.tag)) }).padding(vertical = 8.dp),
                                    fontFamily = CodeFont, style = MaterialTheme.typography.labelLarge, color = if (r.draft) Color.Unspecified else MaterialTheme.colorScheme.primary,
                                )
                                ReleaseBadges(r, if (tag == null && draft == null) r.tag else latest)
                            }
                            NameAndDate(r.author, r.publishedAt?.let { timeText(it) }.orEmpty())
                        }
                    }
                    // Tentako's own page installs, it doesn't only download
                    val own = Updates.ownRepo(repo) && !r.draft && Updates.supported(context)
                    if (own) item(key = "own-update") { OwnUpdate(r) }
                    ApkPicker.best(r.assets, { it.name }, abis)?.takeUnless { own }?.let { pick ->
                        item(key = "apk-pick") {
                            Box(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) {
                                androidx.compose.material3.Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer, shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                ) {
                                    Row(Modifier.padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(stringResource(R.string.repos_apk_for_device, abis.first()), style = MaterialTheme.typography.labelLarge)
                                            Text(pick.name, style = MaterialTheme.typography.titleSmall)
                                            if (pick.size >= 0) Text(fileSize(context, pick.size), style = MaterialTheme.typography.labelMedium)
                                        }
                                        androidx.compose.material3.Button(onClick = { fetch(pick) }) {
                                            Icon(RepoIcons.Download, null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource(R.string.repos_apk_get))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (r.body.isNotBlank()) item(key = "notes") {
                        Collapsible(360.dp, Modifier.readable().padding(horizontal = 20.dp, vertical = 8.dp)) {
                            MarkdownText(ReadmeLinks.rewrite(r.body, repo, r.tag, "", false), repository = repo)
                        }
                    }
                    item { Box(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) { io.github.professorengineergit.tentako.ui.SectionHeader(stringResource(R.string.repos_assets)) } }
                    // no tag yet, so no source to pack
                    val sources = if (r.draft) emptyList() else listOf(
                        Asset(zipName, -1, -1, "${Hosts.web}/$repo/archive/refs/tags/${RepoPaths.encodePath(r.tag)}.zip"),
                        Asset(tarName, -1, -1, "${Hosts.web}/$repo/archive/refs/tags/${RepoPaths.encodePath(r.tag)}.tar.gz"),
                    )
                    val files = r.assets + sources
                    val kinds = AssetKinds.of(files.map { it.name })
                    val chosen = kind.takeIf { k -> kinds.any { it.first == k } }
                    if (kinds.isNotEmpty()) item(key = "kinds") {
                        Row(Modifier.readable().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(chosen == null, { kind = null }, { Text(stringResource(R.string.filter_all)) })
                            kinds.forEach { (name, count) -> FilterChip(chosen == name, { kind = if (chosen == name) null else name }, { Text(".$name $count") }) }
                        }
                    }
                    val all = if (chosen == null) files else files.filter { AssetKinds.kind(it.name) == chosen }
                    itemsIndexed(all, key = { _, it -> it.url }) { index, asset ->
                        Listed(index, all.size) {
                            Row(Modifier.fillMaxWidth().clickable { download = asset }.rowPadding(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(RepoIcons.Download, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(asset.name, style = MaterialTheme.typography.bodyLarge)
                                    val abi = if (ApkPicker.isApk(asset.name)) ApkPicker.abiOf(asset.name) else null
                                    if (abi != null && abi !in abis) Text(
                                        stringResource(R.string.repos_apk_other_abi, abi), style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                    if (asset.size >= 0) {
                                        Text(
                                            "${fileSize(context, asset.size)} · ${pluralStringResource(R.plurals.repos_downloads, asset.downloads, compactCount(asset.downloads))}",
                                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
            }
        }
    }
    download?.let { asset ->
        AlertDialog(
            onDismissRequest = { download = null },
            title = { Text(stringResource(R.string.repos_download_title, asset.name)) },
            text = { Text(if (!Downloads.saves) stringResource(R.string.repos_download_browser) else if (asset.size >= 0) stringResource(R.string.repos_download_text_size, fileSize(context, asset.size)) else stringResource(R.string.repos_download_text)) },
            confirmButton = {
                TextButton(onClick = {
                    download = null
                    fetch(asset)
                }) { Text(stringResource(R.string.repos_download)) }
            },
            dismissButton = { TextButton(onClick = { download = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    val change = edit
    if (editing && change != null && release != null) EditReleaseSheet(repo, change, release, { main.webLink = release.webUrl }, { edit = it }, onDismiss = { editing = false }, onCancel = { editing = false; edit = null }) {
        editing = false
        edit = null
        ReposActions.editRelease(repo, release, change.body(release)) { edit = change; editing = true }
    }
    if (deleting && release != null) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(stringResource(R.string.repos_release_delete_title, release.title)) },
        text = { Text(stringResource(R.string.repos_release_delete_text)) },
        confirmButton = {
            TextButton(onClick = { deleting = false; if (ReposActions.deleteRelease(repo, release)) main.back() }) { Text(stringResource(R.string.repos_delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** create/compare/delete only for maintainers */
@Composable
fun BranchesScreen(repo: String, tags: Boolean, main: MainViewModel) {
    val repoState by repoModel(repo).state.collectAsStateWithLifecycle()
    val info = repoState.loaded?.value
    val canPush = info.takesChanges()
    val pending by AppGraph.outbox.state.collectAsStateWithLifecycle()
    var create by rememberSaveable { mutableStateOf(false) }
    var delete by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf("") }
    val text = filter.trim()
    if (tags) {
        val model: PagedModel<Tag> = viewModel(key = "repos:tags:$repo") { PagedModel { p, r -> ReposSource.tagList(repo, p, r).chunk() } }
        ScreenScaffold(stringResource(R.string.repos_tags), main, subtitle = repo, actions = { WebMenu(main, "${Hosts.web}/$repo/tags") }) { padding ->
            val row: @Composable (Tag) -> Unit = { t ->
                Row(Modifier.fillMaxWidth().clickable { main.repos(RepoPaths.code(repo, CodeKind.TREE, t.name)) }.rowPadding(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(RepoIcons.Tag, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(t.name, style = MaterialTheme.typography.bodyLarge)
                        if (largeText() && t.sha.isNotEmpty()) ShortSha(t.sha)
                        t.detail?.let { NameAndDate(it.author, timeText(it.date)) }
                    }
                    if (!largeText() && t.sha.isNotEmpty()) ShortSha(t.sha, Modifier.padding(start = 8.dp))
                }
            }
            Filtered(model.isLong(), filter, { filter = it }, R.string.repos_filter_tags, Modifier.underBars(padding)) {
                if (text.isEmpty()) PagedList(model, stringResource(R.string.repos_none_yet), key = { it.name }, icon = RepoIcons.Tag, onWeb = { main.webLink = "${Hosts.web}/$repo/tags" }, row = row)
                else {
                    val state by model.state.collectAsStateWithLifecycle()
                    RefMatches(repo, true, state.items.map { it.name }, state.end, text) { name -> row(state.items.firstOrNull { it.name == name } ?: Tag(name, "")) }
                }
            }
        }
        return
    }
    val model: PagedModel<Branch> = viewModel(key = "repos:branches:$repo") { PagedModel { p, r -> ReposSource.branchList(repo, p, r, details = true).chunk() } }
    val state by model.state.collectAsStateWithLifecycle()
    val changes = ReposActions.pendingBranches(pending, repo)
    val deleting = changes.filter { !it.second }.map { it.first }.toSet()
    val creating = changes.filter { it.second }.map { it.first }.filter { name -> state.items.none { it.name == name } }
    ScreenScaffold(
        stringResource(R.string.repos_branches), main, subtitle = repo,
        actions = { WebMenu(main, "${Hosts.web}/$repo/branches") },
        floatingActionButton = {
            if (canPush) ExtendedFloatingActionButton(onClick = { create = true }, icon = { Icon(RepoIcons.Plus, stringResource(R.string.repos_new_branch)) }, text = { Text(stringResource(R.string.repos_new_branch)) })
        },
    ) { padding ->
        val row: @Composable (Branch, known: Boolean) -> Unit = { b, known ->
            val isDefault = b.name == info?.defaultBranch
            BranchRow(b.name, isDefault, b.protected, note = null, detail = b.detail, menu = { close ->
                ReposMenuItem(R.string.repos_compare) {
                    close()
                    main.openLink("${Hosts.web}/$repo/compare/${RepoPaths.encodePath(info?.defaultBranch ?: "main")}...${RepoPaths.encodePath(b.name)}")
                }
                b.detail?.pull?.let { n -> ReposMenuItem(R.string.repos_open_pull) { close(); main.navigate(Route.Thread(repo, n, "")) } }
                ReposMenuItem(R.string.repos_commits) { close(); main.repos(RepoPaths.code(repo, CodeKind.COMMITS, b.name)) }
                // only a name was found: it may be protected
                if (canPush && known && !isDefault && !b.protected) ReposMenuItem(R.string.repos_delete_branch, danger = true) { close(); delete = b.name }
            }) { main.repos(RepoPaths.code(repo, CodeKind.TREE, b.name)) }
        }
        Filtered(model.isLong(), filter, { filter = it }, R.string.repos_filter_branches, Modifier.underBars(padding)) {
            if (text.isEmpty()) PagedList(
                model, stringResource(R.string.repos_none_yet), key = { it.name },
                icon = RepoIcons.Branch, onWeb = { main.webLink = "${Hosts.web}/$repo/branches" }, visible = { it.name !in deleting },
                header = {
                    items(creating, key = { "new:$it" }) { name ->
                        Listed { BranchRow(name, isDefault = false, protected = false, note = stringResource(R.string.pending_soon), menu = null) {} }
                    }
                },
            ) { row(it, true) }
            else RefMatches(repo, false, state.items.map { it.name }.filter { it !in deleting }, state.end, text) { name ->
                val known = state.items.firstOrNull { it.name == name }
                row(known ?: Branch(name, "", false), known != null)
            }
        }
    }
    if (create) {
        NewBranchDialog(repo, state.items, info?.defaultBranch ?: state.items.firstOrNull()?.name.orEmpty(), onDismiss = { create = false }) { name, sha ->
            create = false
            ReposActions.createBranch(repo, name, sha)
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
private fun PagedModel<*>.isLong(): Boolean = state.collectAsStateWithLifecycle().value.let { it.items.size >= 10 }

/** the field stays above the list, a short list needs none */
@Composable
private fun Filtered(show: Boolean, filter: String, onFilter: (String) -> Unit, placeholder: Int, modifier: Modifier, list: @Composable () -> Unit) {
    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (show || filter.isNotEmpty()) PillField(
            filter, onFilter, stringResource(placeholder), Modifier.readable().padding(horizontal = 16.dp, vertical = 6.dp),
            trailing = if (filter.isEmpty()) null else ({ IconButton(onClick = { onFilter("") }) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_clear_query)) } }),
            imeAction = androidx.compose.ui.text.input.ImeAction.Done,
        )
        Box(Modifier.weight(1f)) { list() }
    }
}

@Composable
private fun BranchRow(name: String, isDefault: Boolean, protected: Boolean, note: String?, detail: RefDetail? = null, menu: (@Composable (close: () -> Unit) -> Unit)?, onClick: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = menu?.let { { open = true } }).padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(RepoIcons.Branch, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            FactRow {
                if (isDefault) Badge(stringResource(R.string.repos_default))
                if (protected) Badge(stringResource(R.string.repos_protected))
                detail?.let { NameAndDate(it.author, timeText(it.date)) }
                detail?.pull?.let { Stat(TentakoIcons.PullRequest, "#$it", stringResource(R.string.repos_open_pull), LocalStateColors.current.open) }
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NewBranchDialog(repo: String, branches: List<Branch>, default: String, onDismiss: () -> Unit, onCreate: (name: String, sha: String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableStateOf(default) }
    var pick by rememberSaveable { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    // the start may be on a page that is not loaded, or a tag
    val sha by androidx.compose.runtime.produceState<Result<String>?>(null, from, attempt) {
        value = null
        value = (branches.firstOrNull { it.name == from }?.sha ?: ReposSource.commitSha(repo, from))?.let { Result.success(it) } ?: Result.failure(java.io.IOException())
    }
    val source = sha?.getOrNull()
    val valid = BranchNames.isValid(name) && branches.none { it.name == name }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.repos_new_branch)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it.oneLine().trim() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.repos_branch_name)) },
                    isError = name.isNotEmpty() && !valid,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                )
                Row(Modifier.fillMaxWidth().clickable { pick = true }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.repos_branch_from, from), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                    if (sha == null) LoadingIndicator(Modifier.size(24.dp)) else Icon(RepoIcons.Down, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                }
                if (sha?.isFailure == true) Text(
                    stringResource(R.string.repos_base_missing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.clickable { attempt++ }.padding(vertical = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(enabled = valid && source != null, onClick = { onCreate(name, source!!) }) { Text(stringResource(R.string.repos_create)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (pick) RefSheet(repo, from, onDismiss = { pick = false }) { from = it; pick = false }
}

@Composable
fun PeopleScreen(repo: String, section: RepoSection, main: MainViewModel) {
    // without an account GitHub only gives the oldest first
    val sortable = section == RepoSection.STARGAZERS && !AppGraph.session.guest
    var oldest by rememberSaveable { mutableStateOf(false) }
    val newest = sortable && !oldest
    val model: PagedModel<Person> = viewModel(key = "repos:people:$repo:${section.key}:$newest") {
        val after = HashMap<Int, String?>()
        PagedModel { p, r ->
            when {
                newest && !ReposSource.demo -> ReposSource.newestStargazers(repo, after[p]).let { (chunk, next) -> after[p + 1] = next; chunk }
                section == RepoSection.CONTRIBUTORS -> ReposSource.contributors(repo, p, r)
                else -> ReposSource.people(repo, section, p, r).chunk().let { if (newest) Loaded(Chunk(it.value.items.reversed()), it.fetchedAt, it.stale) else it }
            }
        }
    }
    val title = when (section) {
        RepoSection.FORKS -> R.string.repos_forks
        RepoSection.STARGAZERS -> R.string.repos_stargazers
        RepoSection.WATCHERS -> R.string.repos_watchers
        else -> R.string.repos_contributors
    }
    val web = "${Hosts.web}/$repo/" + if (section == RepoSection.CONTRIBUTORS) "graphs/contributors" else section.key
    val icon = when (section) {
        RepoSection.FORKS -> RepoIcons.Fork
        RepoSection.STARGAZERS -> RepoIcons.Star
        RepoSection.WATCHERS -> RepoIcons.Eye
        else -> RepoIcons.People
    }
    ScreenScaffold(stringResource(title), main, subtitle = repo, actions = {
        WebMenu(main, web, extra = { close ->
            if (sortable) ReposMenuItem(if (oldest) R.string.repos_newest_first else R.string.repos_oldest_first) { close(); oldest = !oldest }
        })
    }) { padding ->
        PagedList(model, stringResource(R.string.repos_none_yet), Modifier.underBars(padding), key = { it.login }, icon = icon, onWeb = { main.webLink = web }) { person ->
            val detail = when (section) {
                RepoSection.CONTRIBUTORS -> person.contributions?.let { pluralStringResource(R.plurals.repos_contributions, it, it) }
                RepoSection.FORKS -> person.contributions?.let { stringResource(R.string.repos_count_stars, compactCount(it)) }
                RepoSection.STARGAZERS -> person.since?.let { timeText(it) }
                else -> null
            }
            PersonRow(person, detail) {
                if (section == RepoSection.FORKS) main.repos(RepoPaths.repo(person.login)) else main.openLink(profileUrl(person.login))
            }
        }
    }
}

/** what the sheet holds, only the differences are sent */
internal data class ReleaseEdit(
    val title: String, val notes: String, val prerelease: Boolean, val latest: Boolean,
    /** as the sheet opened: which one is the latest may only be known later */
    val wasLatest: Boolean = latest,
) {
    /** GitHub allows neither a draft nor a pre-release as the latest one */
    fun body(before: Release): JsonObject = buildJsonObject {
        if (title.trim() != before.title) put("name", title.trim().ifEmpty { before.tag })
        if (notes.trim() != before.body.trim()) put("body", notes.trim())
        if (prerelease != before.prerelease) put("prerelease", prerelease)
        if (!before.draft && !prerelease && latest != wasLatest) put("make_latest", latest.toString())
    }

    companion object {
        fun of(release: Release, latestTag: String?) = ReleaseEdit(release.title, release.body, release.prerelease, release.tag == latestTag)

        val Saver = androidx.compose.runtime.saveable.listSaver<ReleaseEdit?, Any>(
            save = { if (it == null) emptyList() else listOf(it.title, it.notes, it.prerelease, it.latest, it.wasLatest) },
            restore = { ReleaseEdit(it[0] as String, it[1] as String, it[2] as Boolean, it[3] as Boolean, it[4] as Boolean) },
        )
    }
}

@Composable
private fun EditReleaseSheet(repo: String, form: ReleaseEdit, release: Release, onWeb: () -> Unit, onChange: (ReleaseEdit) -> Unit, onDismiss: () -> Unit, onCancel: () -> Unit, onSave: () -> Unit) {
    FormSheet(
        stringResource(R.string.repos_release_edit), onDismiss,
        buttons = {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            Button(onClick = onSave) { Text(stringResource(R.string.repos_lists_save)) }
        },
    ) {
        OutlinedTextField(form.title, { onChange(form.copy(title = it.oneLine())) }, label = { Text(stringResource(R.string.repos_release_title)) }, placeholder = { Text(release.tag) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        MarkdownField(form.notes, { onChange(form.copy(notes = it)) }, stringResource(R.string.repos_release_notes), repo, onWeb, minLines = 4)
        ReleaseToggle(stringResource(R.string.repos_prerelease), null, form.prerelease) { onChange(form.copy(prerelease = it)) }
        if (!release.draft && !form.prerelease) ReleaseToggle(stringResource(R.string.repos_release_latest), null, form.latest) { onChange(form.copy(latest = it)) }
    }
}

private fun releaseKey(repo: String) = "repos:release-new:$repo"

/** empty [target] = default branch */
internal data class ReleaseForm(
    val tag: String = "", val target: String = "", val title: String = "", val notes: String = "",
    val generate: Boolean = true, val prerelease: Boolean = false, val draft: Boolean = false,
) {
    val validTag get() = tag.isNotBlank() && tag.none { it.isWhitespace() || it in "~^:?*[\\" } && !tag.startsWith('/') && !tag.endsWith('/')

    fun body(defaultBranch: String): String = buildJsonObject {
        put("tag_name", tag)
        put("target_commitish", target.ifBlank { defaultBranch })
        put("name", title.trim().ifEmpty { tag })
        if (notes.isNotBlank()) put("body", notes.trim())
        put("draft", draft)
        put("prerelease", prerelease)
        put("generate_release_notes", generate)
    }.toString()

    companion object {
        val Saver = androidx.compose.runtime.saveable.listSaver<ReleaseForm, Any>(
            save = { listOf(it.tag, it.target, it.title, it.notes, it.generate, it.prerelease, it.draft) },
            restore = { ReleaseForm(it[0] as String, it[1] as String, it[2] as String, it[3] as String, it[4] as Boolean, it[5] as Boolean, it[6] as Boolean) },
        )
    }
}

/** the notes stay a draft until GitHub has taken them, a tag that exists already is refused */
private fun sendRelease(repo: String, form: ReleaseForm, defaultBranch: String, onUndo: () -> Unit) {
    if (AppGraph.session.demo) {
        Snacks.show(Snack(R.string.repos_demo_not_sent))
        return
    }
    val key = releaseKey(repo)
    AppGraph.drafts.put(key, form.notes)
    val wait = AppGraph.settings.value.undoSeconds * 1000L
    val item = AppGraph.outbox.add(Outbox.Kind.REQUEST, wait, method = "POST", path = "/repos/$repo/releases", body = form.body(defaultBranch), idempotent = false, tag = key)
    AppGraph.scope.launch { if (ReposEdits.delivered(item.id) && AppGraph.drafts.get(key) == form.notes) AppGraph.drafts.put(key, "") }
    Snacks.show(Snack(R.string.repos_snack_release, listOf(form.tag), action = if (wait > 0) R.string.undo else null) {
        if (AppGraph.outbox.cancel(item.id) == null) Snacks.show(Snack(R.string.too_late_to_undo)) else onUndo()
    })
}

/** tag is created from the target if it doesn't exist yet */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewReleaseSheet(
    repo: String, defaultBranch: String, latest: String?, form: ReleaseForm, onWeb: () -> Unit, onChange: (ReleaseForm) -> Unit, onDismiss: () -> Unit, onSend: () -> Unit,
) {
    LaunchedEffect(form.notes) { kotlinx.coroutines.delay(300); AppGraph.drafts.put(releaseKey(repo), form.notes) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.repos_new_release), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                form.tag, { onChange(form.copy(tag = it.oneLine().trim())) }, label = { Text(stringResource(R.string.repos_release_tag)) }, singleLine = true,
                placeholder = { Text(latest?.let { stringResource(R.string.repos_release_tag_after, it) } ?: "v1.0.0") },
                isError = form.tag.isNotEmpty() && !form.validTag, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            )
            OutlinedTextField(
                form.target, { onChange(form.copy(target = it.oneLine().trim())) }, label = { Text(stringResource(R.string.repos_release_target)) }, singleLine = true,
                placeholder = { Text(defaultBranch) }, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                supportingText = { Text(stringResource(R.string.repos_release_target_hint)) },
            )
            OutlinedTextField(form.title, { onChange(form.copy(title = it.oneLine())) }, label = { Text(stringResource(R.string.repos_release_title)) }, placeholder = { Text(form.tag.ifBlank { "v1.0.0" }) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            MarkdownField(form.notes, { onChange(form.copy(notes = it)) }, stringResource(R.string.repos_release_notes), repo, onWeb, minLines = 4)
            ReleaseToggle(stringResource(R.string.repos_release_generate), stringResource(R.string.repos_release_generate_hint), form.generate) { onChange(form.copy(generate = it)) }
            ReleaseToggle(stringResource(R.string.repos_prerelease), null, form.prerelease) { onChange(form.copy(prerelease = it)) }
            ReleaseToggle(stringResource(R.string.repos_release_draft), stringResource(R.string.repos_release_draft_hint), form.draft) { onChange(form.copy(draft = it)) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                Spacer(Modifier.width(8.dp))
                Button(enabled = form.validTag, onClick = onSend) { Text(stringResource(if (form.draft) R.string.repos_release_save_draft else R.string.repos_release_publish)) }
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
