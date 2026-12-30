package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.ui.groupShape
import io.github.professorengineergit.tentako.ui.GroupGap
import io.github.professorengineergit.tentako.ui.KeepTop
import io.github.professorengineergit.tentako.ui.SwipePalettes
import io.github.professorengineergit.tentako.ui.SwipeBox
import io.github.professorengineergit.tentako.ui.Swipe
import io.github.professorengineergit.tentako.data.SwipeAction
import androidx.compose.material.icons.outlined.Close
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import io.github.professorengineergit.tentako.ui.GroupMargin
import io.github.professorengineergit.tentako.ui.LocalWindowShape
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.background.WatchedRelease
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.issues.IssuesFeature
import io.github.professorengineergit.tentako.features.people.ReleaseRow
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.KeepFresh
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.RefreshBox
import io.github.professorengineergit.tentako.ui.RefreshFailed
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.ui.problem
import io.github.professorengineergit.tentako.ui.timeText
import kotlinx.coroutines.launch

class AppsModel : ViewModel() {
    var loading by mutableStateOf(false)
        private set
    var problem by mutableStateOf<Problem?>(null)
        private set

    fun load(repos: Set<String>, force: Boolean) {
        if (loading) return
        loading = true
        viewModelScope.launch {
            try {
                problem = Apps.refresh(repos, force)?.problem(AppGraph.context)
            } finally {
                loading = false
            }
        }
    }
}

@Composable
fun AppsScreen(main: MainViewModel) {
    val model = viewModel { AppsModel() }
    val repos by Apps.followed().collectAsStateWithLifecycle()
    val saved by Apps.state.collectAsStateWithLifecycle()
    val apps = remember(saved, repos) { Apps.of(saved, repos) }
    LaunchedEffect(repos) { model.load(repos, force = false) }
    KeepFresh(apps.minOfOrNull { it.checkedAt }?.takeIf { it > 0 }, failed = model.problem != null, busy = model.loading) { model.load(repos, it) }
    val search = { main.repos(RepoPaths.search(SearchScope.REPOSITORIES, "")) }
    ScreenScaffold(
        stringResource(R.string.tab_apps), main,
        actions = { if (repos.isNotEmpty()) IconButton(onClick = search) { Icon(Icons.Filled.Add, stringResource(R.string.apps_add)) } },
    ) { padding ->
        if (repos.isEmpty()) return@ScreenScaffold Box(Modifier.fillMaxSize().padding(padding)) {
            EmptyState(TentakoIcons.Apps, stringResource(R.string.apps_empty), stringResource(R.string.apps_empty_text), stringResource(R.string.apps_add), search)
        }
        val (new, current) = apps.partition { it.isNew }
        val rows = rememberLazyListState()
        val wide = LocalWindowShape.current.wide
        KeepTop(rows, apps.map { it.repo to it.isNew })
        RefreshBox(isRefreshing = model.loading && saved != null, onRefresh = { model.load(repos, force = true) }, modifier = Modifier.fillMaxSize().underBars(padding)) {
            LazyColumn(Modifier.fillMaxSize(), rows, contentPadding = listEnd(), horizontalAlignment = Alignment.CenterHorizontally) {
                model.problem?.let { problem ->
                    item(key = "problem") { RefreshFailed(problem, Modifier.readable().padding(horizontal = 16.dp, vertical = 4.dp)) { model.load(repos, force = true) } }
                }
                val across = if (wide) Modifier.widthIn(max = WIDEST).fillMaxWidth() else Modifier
                fun group(title: Int, apps: List<FollowedApp>, columns: Int, card: @Composable (FollowedApp) -> Unit) {
                    if (apps.isEmpty()) return
                    stickyHeader(key = "h:$title") { SectionHeader(stringResource(title), across) }
                    if (wide) items(apps.chunked(columns), key = { it.first().repo }) { row -> Cards(row, if (apps.size == 1 && columns == 2) 1 else columns, Modifier.animateItem(), card) }
                    else itemsIndexed(apps, key = { _, app -> app.repo }) { i, app ->
                        SwipeBox(
                            right = if (app.isNew) Swipe(SwipePalettes.getValue(SwipeAction.DONE), TentakoIcons.Done, R.string.apps_have, leaves = false) { have(app) } else null,
                            left = Swipe(SwipePalettes.getValue(SwipeAction.SNOOZE), Icons.Outlined.Close, R.string.apps_unfollow, leaves = true) { unfollow(app.repo) },
                            modifier = Modifier.animateItem().padding(horizontal = GroupMargin, vertical = GroupGap / 2).clip(groupShape(i, apps.size)),
                        ) { Box(Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) { card(app) } }
                    }
                }
                group(R.string.apps_new, new, 2) { NewVersion(it, main, large = wide) }
                group(R.string.apps_current, current, 3) { UpToDate(it, main) }
            }
            ToTop(rows, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
        }
    }
}

private val WIDEST = 1240.dp

/** side by side on a tablet, all of a row equally high */
@Composable
private fun Cards(apps: List<FollowedApp>, columns: Int, modifier: Modifier, card: @Composable (FollowedApp) -> Unit) = Row(
    modifier.widthIn(max = WIDEST).fillMaxWidth().padding(horizontal = GroupMargin, vertical = 6.dp).height(IntrinsicSize.Max), Arrangement.spacedBy(12.dp),
) {
    apps.forEach { app -> Surface(Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) { card(app) } }
    repeat(columns - apps.size) { Spacer(Modifier.weight(1f)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewVersion(app: FollowedApp, main: MainViewModel, large: Boolean = false) {
    val context = LocalContext.current
    val release = remember(app) { WatchedRelease(app.repo, app.tag.orEmpty(), app.name, app.pre, app.publishedAt, app.url) }
    ReleaseRow(release, app.notes, main, menu = { AppMenu(app, main) }, large = large) {
        val apk = remember(app) { app.apk(Build.SUPPORTED_ABIS.toList()) }
        if (app.movedTo != null) Text(stringResource(R.string.apps_moved, app.movedTo), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            when {
                app.movedTo != null -> Button(onClick = { Apps.moved(app); main.repos(RepoPaths.repo(app.movedTo)) }) { Text(stringResource(R.string.apps_look)) }
                apk != null -> Button(onClick = {
                    if (Downloads.enqueue(context, apk.url, apk.name)) Snacks.show(Snack(R.string.repos_snack_downloading, listOf(apk.name))) else main.webLink = apk.url
                    Apps.got(app.repo, app.tag)
                }) { Text(stringResource(R.string.apps_get, fileSize(context, apk.size))) }
                else -> Button(onClick = { main.openLink(app.url) }) { Text(stringResource(R.string.apps_open_release)) }
            }
            TextButton(onClick = { have(app) }) { Text(stringResource(R.string.apps_have)) }
        }
    }
}

@Composable
private fun UpToDate(app: FollowedApp, main: MainViewModel) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().clickable { main.repos(RepoPaths.repo(app.repo)) }.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(app.repo, null, 36.dp)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(app.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            when {
                app.gone -> Text(stringResource(R.string.apps_gone), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                app.tag != null -> Text("${app.tag} · ${timeText(app.publishedAt)}", style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                else -> Text(stringResource(if (app.checkedAt == 0L) R.string.apps_checking else R.string.apps_no_release), style = MaterialTheme.typography.bodySmall, color = quiet)
            }
        }
        AppMenu(app, main)
    }
}

@Composable
private fun AppMenu(app: FollowedApp, main: MainViewModel) = Box {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.apps_more, app.title), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        if (app.tag != null) DropdownMenuItem(text = { Text(stringResource(R.string.apps_whats_new)) }, onClick = { open = false; main.openLink(app.url) })
        DropdownMenuItem(text = { Text(stringResource(R.string.report_title)) }, onClick = { open = false; main.navigate(IssuesFeature.screen(app.repo, "new")) })
        DropdownMenuItem(text = { Text(stringResource(R.string.apps_unfollow)) }, onClick = { open = false; unfollow(app.repo) })
    }
}

private fun have(app: FollowedApp) {
    val before = app.had
    Apps.got(app.repo, app.tag)
    Snacks.show(Snack(R.string.apps_marked, listOf(app.title), action = R.string.undo) { Apps.notYet(app.repo, before) })
}

private fun unfollow(repo: String) {
    Apps.toggle(repo)
    Snacks.show(Snack(R.string.apps_unfollowed, listOf(repo.substringAfter('/')), action = R.string.undo) { if (repo !in Apps.followed().value) Apps.toggle(repo) })
}

/** what a tap on Follow does, with the question about notifications the first time */
@Composable
internal fun rememberFollow(): (String) -> Unit {
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Snacks.show(Snack(R.string.apps_no_notifications))
    }
    return { repo ->
        if (repo in Apps.followed().value) unfollow(repo)
        else {
            Apps.toggle(repo)
            Snacks.show(Snack(R.string.apps_followed, listOf(repo.substringAfter('/'))))
            if (!AppGraph.session.demo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
