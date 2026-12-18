package io.github.professorengineergit.tentako.features.repos

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.GroupCard
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.isDark
import io.github.professorengineergit.tentako.ui.timeText

private fun <T> now(value: T) = Loaded(value, System.currentTimeMillis(), null)

/** A repository: header, actions, entries to its parts, and the README. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoScreen(repo: String, main: MainViewModel) {
    val model: LoadModel<Repo> = viewModel(key = "repos:repo:$repo") { LoadModel { ReposSource.repo(repo, it) } }
    val state by model.state.collectAsStateWithLifecycle()
    val loaded = state.loaded?.value
    val context = LocalContext.current
    val history by ReposHistory.state.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var watchSheet by rememberSaveable { mutableStateOf(false) }
    var forkDialog by rememberSaveable { mutableStateOf(false) }
    val star: LoadModel<Boolean> = viewModel(key = "repos:star:$repo") { LoadModel { now(ReposSource.isStarred(repo)) } }
    val watch: LoadModel<WatchState> = viewModel(key = "repos:watch:$repo") { LoadModel { now(ReposSource.watchState(repo)) } }
    val pending by AppGraph.outbox.state.collectAsStateWithLifecycle()
    val starState by star.state.collectAsStateWithLifecycle()
    val watchState by watch.state.collectAsStateWithLifecycle()
    val starred = ReposActions.pendingStar(pending, repo) ?: starState.loaded?.value
    val watching = ReposActions.pendingWatch(pending, repo) ?: watchState.loaded?.value

    LaunchedEffect(loaded?.fullName) { loaded?.let(ReposHistory::visited) }

    fun toggleStar() {
        val next = starred != true
        ReposActions.star(repo, next)
        if (AppGraph.session.demo) star.edit { next }
    }

    ScreenScaffold(
        repo.substringAfter('/'), main, subtitle = repo.substringBefore('/'),
        actions = {
            if (starred != null) {
                IconButton(onClick = ::toggleStar) {
                    Icon(
                        if (starred) RepoIcons.StarFilled else RepoIcons.Star,
                        stringResource(if (starred) R.string.repos_unstar else R.string.repos_star),
                        tint = if (starred) StarColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = { shareText(context, "https://github.com/$repo") }) { Icon(Icons.Outlined.Share, stringResource(R.string.share)) }
            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                val pinned = repo in history.pinned
                DropdownMenuItem(text = { Text(stringResource(if (pinned) R.string.repos_unpin else R.string.repos_pin)) }, onClick = {
                    menu = false
                    ReposHistory.togglePin(repo)
                })
                DropdownMenuItem(text = { Text(stringResource(R.string.repos_watch)) }, onClick = { menu = false; watchSheet = true })
                DropdownMenuItem(text = { Text(stringResource(R.string.repos_fork)) }, onClick = { menu = false; forkDialog = true })
                DropdownMenuItem(text = { Text(stringResource(R.string.copy_link)) }, onClick = {
                    menu = false
                    copyText(context, "link", "https://github.com/$repo")
                })
                loaded?.defaultBranch?.let { branch ->
                    DropdownMenuItem(text = { Text(stringResource(R.string.repos_download_zip)) }, onClick = {
                        menu = false
                        val name = repo.substringAfter('/') + "-" + branch + ".zip"
                        if (Downloads.enqueue(context, Downloads.repoZip(repo, branch), name)) {
                            io.github.professorengineergit.tentako.ui.Snacks.show(io.github.professorengineergit.tentako.ui.Snack(R.string.repos_snack_downloading, listOf(name)))
                        } else main.webLink = "https://github.com/$repo/archive/refs/heads/$branch.zip"
                    })
                }
                if (loaded?.isAdmin == true) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.repos_settings_repo)) }, leadingIcon = { Icon(Icons.Outlined.Settings, null) }, onClick = {
                        menu = false
                        main.repos(listOf(repo, "settings"))
                    })
                }
                DropdownMenuItem(text = { Text(stringResource(R.string.open_in_web)) }, onClick = {
                    menu = false
                    main.webLink = "https://github.com/$repo"
                })
            }
        },
    ) { padding ->
        Loadable(model, Modifier.padding(padding), onWeb = { main.webLink = "https://github.com/$repo" }) { r ->
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= 720.dp
                val header: @Composable () -> Unit = {
                    RepoHeader(r, starred, watching, main, onStar = ::toggleStar, onWatch = { watchSheet = true }, onFork = { forkDialog = true })
                    Entries(r, main)
                }
                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        Column(Modifier.weight(0.42f).fillMaxSize().verticalScroll(rememberScrollState())) { header() }
                        Column(Modifier.weight(0.58f).fillMaxSize().verticalScroll(rememberScrollState()).padding(end = 8.dp)) { Readme(r) }
                    }
                } else {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        header()
                        Readme(r)
                    }
                }
            }
        }
    }

    if (watchSheet) {
        WatchSheet(repo, watching ?: WatchState.PARTICIPATING, main, onDismiss = { watchSheet = false }) { choice ->
            watchSheet = false
            ReposActions.watch(repo, choice)
            if (AppGraph.session.demo) watch.edit { choice }
        }
    }
    if (forkDialog) ForkDialog(repo, main) { forkDialog = false }
}

val StarColor = androidx.compose.ui.graphics.Color(0xFFE3B341)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RepoHeader(r: Repo, starred: Boolean?, watching: WatchState?, main: MainViewModel, onStar: () -> Unit, onWatch: () -> Unit, onFork: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val loadedStar = remember(r.fullName) { mutableStateOf<Boolean?>(null) }
    if (loadedStar.value == null && starred != null) loadedStar.value = starred
    // The count follows a star given or taken here right away.
    val stars = r.stars + when {
        starred == null || loadedStar.value == null || starred == loadedStar.value -> 0
        starred -> 1
        else -> -1
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { main.openLink("https://github.com/${r.owner}") }) {
            Avatar(r.owner, r.ownerAvatar, 24.dp)
            Text(r.owner, style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(r.fullName.substringAfter('/'), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(8.dp))
            if (r.isPrivate) Badge(stringResource(R.string.repos_private))
            if (r.archived) Badge(stringResource(R.string.repos_archived), colors.error)
        }
        r.parent?.let { parent ->
            Text(
                stringResource(R.string.repos_forked_from, parent), style = MaterialTheme.typography.bodySmall, color = colors.primary,
                modifier = Modifier.clickable { main.repos(RepoPaths.repo(parent)) },
            )
        }
        r.description?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        r.homepage?.let { site ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { main.openLink(if (site.startsWith("http")) site else "https://$site") }) {
                Icon(RepoIcons.Link, null, Modifier.size(16.dp), tint = colors.primary)
                Text(site.removePrefix("https://").removePrefix("http://"), style = MaterialTheme.typography.bodyMedium, color = colors.primary, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 6.dp))
            }
        }
        if (r.topics.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                r.topics.forEach { topic ->
                    Surface(
                        shape = CircleShape, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer,
                        modifier = Modifier.clip(CircleShape).clickable { main.repos(RepoPaths.search(SearchScope.REPOSITORIES, "topic:$topic")) },
                    ) {
                        Text(topic, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StatLink(RepoIcons.Star, stringResource(R.string.repos_count_stars, compactCount(stars))) { main.repos(RepoPaths.section(r.fullName, RepoSection.STARGAZERS)) }
            StatLink(RepoIcons.Fork, stringResource(R.string.repos_count_forks, compactCount(r.forks))) { main.repos(RepoPaths.section(r.fullName, RepoSection.FORKS)) }
            StatLink(RepoIcons.Eye, stringResource(R.string.repos_count_watchers, compactCount(r.watchers))) { main.webLink = "https://github.com/${r.fullName}/watchers" }
            r.license?.let { StatLink(RepoIcons.Law, it) { main.repos(RepoPaths.code(r.fullName, CodeKind.TREE, r.defaultBranch)) } }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onStar, enabled = starred != null) {
                Icon(if (starred == true) RepoIcons.StarFilled else RepoIcons.Star, null, Modifier.size(18.dp), tint = if (starred == true) StarColor else colors.onSecondaryContainer)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if (starred == true) R.string.repos_starred_button else R.string.repos_star))
            }
            OutlinedButton(onClick = onWatch) {
                Icon(RepoIcons.Eye, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if (watching == WatchState.ALL) R.string.repos_watching else if (watching == WatchState.IGNORING) R.string.repos_ignoring else R.string.repos_watch))
            }
            OutlinedButton(onClick = onFork) {
                Icon(RepoIcons.Fork, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.repos_fork))
            }
        }
        LanguageBar(r.fullName)
        r.pushedAt?.let { Text(stringResource(R.string.repos_pushed, timeText(it)), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant) }
    }
}

@Composable
private fun StatLink(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp))
    }
}

/** The languages of the repository as one bar, like github.com. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageBar(repo: String) {
    val model: LoadModel<List<Pair<String, Long>>> = viewModel(key = "repos:languages:$repo") { LoadModel { ReposSource.languages(repo, it) } }
    val state by model.state.collectAsStateWithLifecycle()
    val languages = state.loaded?.value.orEmpty()
    val total = languages.sumOf { it.second }.toDouble()
    if (total <= 0) return
    val shown = languages.filter { it.second / total >= 0.005 }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)) {
            shown.forEach { (name, bytes) -> Spacer(Modifier.weight((bytes / total).toFloat()).fillMaxSize().background(Languages.color(name))) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            shown.take(6).forEach { (name, bytes) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LanguageDot(name, 8.dp)
                    Text(
                        "$name ${"%.1f".format(bytes * 100 / total)}%", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Entries(r: Repo, main: MainViewModel) {
    val counts: LoadModel<Pair<Int, Int>?> = viewModel(key = "repos:counts:${r.fullName}") { LoadModel { now(ReposSource.counts(r.fullName)) } }
    val countState by counts.state.collectAsStateWithLifecycle()
    val (issues, pulls) = countState.loaded?.value ?: (null to null)
    val repo = r.fullName
    val web = "https://github.com/$repo"
    GroupCard {
        Entry(RepoIcons.Code, stringResource(R.string.repos_code), r.defaultBranch) { main.repos(RepoPaths.code(repo, CodeKind.TREE, r.defaultBranch)) }
        if (r.hasIssues) Entry(TentakoIcons.IssueOpen, stringResource(R.string.repos_issues), issues?.toString()) { main.navigate(Route.Screen("issues", listOf(repo, "issues"))) }
        Entry(TentakoIcons.PullRequest, stringResource(R.string.repos_pulls), pulls?.toString()) { main.repos(RepoPaths.section(repo, RepoSection.PULLS)) }
        Entry(TentakoIcons.Checks, stringResource(R.string.repos_actions)) { main.navigate(Route.Screen("actions", listOf(repo))) }
        Entry(TentakoIcons.Release, stringResource(R.string.repos_releases)) { main.repos(RepoPaths.section(repo, RepoSection.RELEASES)) }
        if (r.hasDiscussions) Entry(TentakoIcons.Discussion, stringResource(R.string.repos_discussions)) { main.openLink("$web/discussions") }
        if (r.hasWiki) Entry(RepoIcons.Wiki, stringResource(R.string.repos_wiki)) { main.repos(listOf(repo, "wiki")) }
        Entry(TentakoIcons.Commit, stringResource(R.string.repos_commits)) { main.repos(RepoPaths.code(repo, CodeKind.COMMITS, r.defaultBranch)) }
        Entry(RepoIcons.Branch, stringResource(R.string.repos_branches)) { main.repos(RepoPaths.section(repo, RepoSection.BRANCHES)) }
        Entry(RepoIcons.Tag, stringResource(R.string.repos_tags)) { main.repos(RepoPaths.section(repo, RepoSection.TAGS)) }
        Entry(RepoIcons.People, stringResource(R.string.repos_contributors)) { main.repos(RepoPaths.section(repo, RepoSection.CONTRIBUTORS)) }
        Entry(RepoIcons.Shield, stringResource(R.string.repos_security)) { main.repos(listOf(repo, "security")) }
        Entry(RepoIcons.Graph, stringResource(R.string.repos_insights)) { main.repos(listOf(repo, "insights")) }
        if (r.isAdmin) Entry(Icons.Outlined.Settings, stringResource(R.string.repos_settings_repo)) { main.repos(listOf(repo, "settings")) }
    }
}

@Composable
private fun Entry(icon: ImageVector, title: String, detail: String? = null, web: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp).weight(1f))
        if (detail != null) Text(detail, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (web) Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Readme(r: Repo) {
    val model: LoadModel<Pair<String, String>?> = viewModel(key = "repos:readme:${r.fullName}") { LoadModel { ReposSource.readme(r.fullName, it) } }
    val state by model.state.collectAsStateWithLifecycle()
    val readme = state.loaded?.value ?: return
    val dark = isDark(LocalSettings.current, isSystemInDarkTheme())
    val text = remember(readme, dark) {
        ReadmeLinks.rewrite(readme.second, r.fullName, r.defaultBranch, readme.first.substringBeforeLast('/', ""), dark)
    }
    SectionHeader(readme.first.substringAfterLast('/'), Modifier.padding(top = 8.dp))
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).padding(bottom = 24.dp),
    ) {
        MarkdownText(text, Modifier.padding(16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WatchSheet(repo: String, current: WatchState, main: MainViewModel, onDismiss: () -> Unit, onChoose: (WatchState) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(stringResource(R.string.repos_watch_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            listOf(
                Triple(WatchState.PARTICIPATING, R.string.repos_watch_participating, R.string.repos_watch_participating_text),
                Triple(WatchState.ALL, R.string.repos_watch_all, R.string.repos_watch_all_text),
                Triple(WatchState.IGNORING, R.string.repos_watch_ignore, R.string.repos_watch_ignore_text),
            ).forEach { (state, title, text) ->
                Row(
                    Modifier.fillMaxWidth().selectable(selected = current == state, role = Role.RadioButton) { onChoose(state) }.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = current == state, onClick = null)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().clickable { onDismiss(); main.webLink = "https://github.com/$repo" }.padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(TentakoIcons.OpenInNew, null, Modifier.size(20.dp))
                Column(Modifier.padding(start = 16.dp)) {
                    Text(stringResource(R.string.repos_watch_custom), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.repos_watch_custom_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Asks first, forks, waits until GitHub has made the copy, then opens it. */
@Composable
private fun ForkDialog(repo: String, main: MainViewModel, onDismiss: () -> Unit) {
    var sending by remember { mutableStateOf<String?>(null) }
    val pending by AppGraph.outbox.state.collectAsStateWithLifecycle()
    LaunchedEffect(sending, pending) {
        val id = sending ?: return@LaunchedEffect
        val item = pending.firstOrNull { it.id == id }
        when {
            item == null -> {
                val me = ReposSource.viewer() ?: return@LaunchedEffect
                onDismiss()
                Snacks.show(Snack(R.string.repos_forked, listOf("$me/${repo.substringAfter('/')}")))
                main.repos(RepoPaths.repo("$me/${repo.substringAfter('/')}"))
            }
            item.error != null -> {
                onDismiss()
                Snacks.show(Snack(R.string.repos_fork_failed, listOf(item.error)))
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.repos_fork_title, repo)) },
        text = { Text(stringResource(if (sending != null) R.string.repos_forking else R.string.repos_fork_text)) },
        confirmButton = {
            TextButton(enabled = sending == null, onClick = {
                if (AppGraph.session.demo) {
                    onDismiss()
                    Snacks.show(Snack(R.string.repos_demo_not_sent))
                } else {
                    sending = ReposActions.fork(repo)?.id
                }
            }) { Text(stringResource(R.string.repos_fork)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

