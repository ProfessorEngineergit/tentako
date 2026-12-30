@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.Icons
import io.github.professorengineergit.tentako.features.repos.shareText
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import io.github.professorengineergit.tentako.core.CheckState
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.CodeFont
import io.github.professorengineergit.tentako.ui.ToTop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.professorengineergit.tentako.features.repos.Avatar as RepoAvatar
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.timeText

/** oldest first, like GitHub */
@Composable
fun CommitsScreen(repository: String, number: Int, main: MainViewModel) {
    val loader = rememberLoader("commits:$repository#$number") { PullsData.commits(repository, number, it) }
    val state by loader.state.collectAsStateWithLifecycle()
    // the list doesn't wait for them
    val checkLoader = rememberLoader("commit-states:$repository#$number") { Loaded(PullsData.commitStates(repository, number), System.currentTimeMillis(), null) }
    val checks by checkLoader.state.collectAsStateWithLifecycle()
    val web = "${Hosts.web}/$repository/pull/$number/commits"
    ScreenScaffold(stringResource(R.string.pulls_commits_title), main, subtitle = "$repository #$number", actions = { WebButton(main, web) }) { padding ->
        LoadedContent(
            state, { loader.load(true); checkLoader.load(true) }, main, web, Modifier.underBars(padding),
            onRevalidate = { loader.revalidate(it); checkLoader.revalidate(it) },
        ) { commits ->
            if (commits.isEmpty()) {
                EmptyState(TentakoIcons.Commit, stringResource(R.string.pulls_no_commits))
                return@LoadedContent
            }
            CommitList(commits, checks.loaded?.value.orEmpty(), onWeb = { main.webLink = web }) { main.navigate(Route.Screen("pulls", PullsPath.Commit(repository, it.sha).parts())) }
        }
    }
}

@Composable
private fun CommitList(commits: List<CommitInfo>, checks: Map<String, CheckState>, onWeb: () -> Unit, onOpen: (CommitInfo) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 840.dp).fillMaxWidth(), contentPadding = listEnd(16.dp)) {
        if (commits.size >= 250) item {
            Row(Modifier.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Hint(stringResource(R.string.pulls_commits_cut, commits.size), Modifier.weight(1f))
                TextButton(onClick = onWeb) { Text(stringResource(R.string.open_in_web)) }
            }
        }
        itemsIndexed(commits, key = { _, it -> it.sha }) { index, commit ->
            Column(Modifier.grouped(index, commits.size)) { CommitRow(commit, checks[commit.sha] ?: commit.state) { onOpen(commit) } }
        }
    }
}

@Composable
private fun CommitRow(commit: CommitInfo, check: CheckState?, onOpen: () -> Unit) {
    val name = commit.authorLogin ?: commit.authorName
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RepoAvatar(name, commit.avatar, 32.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(Emoji.replace(commit.headline), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Hint(listOfNotNull(name, commit.date.takeIf { it > 0 }?.let { timeText(it) }, commit.shortSha).joinToString(" · ") { it.replace(' ', '\u00a0') })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (commit.verified) Icon(TentakoIcons.Done, stringResource(R.string.pulls_commit_verified), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            check?.let { CheckIcon(it) }
        }
    }
}

/** keeps folds and the place through a rotation */
class PaneModel : ViewModel() {
    private val pane = DiffPaneState()
    private var files: List<FileChange>? = null

    fun of(views: List<FileView>): DiffPaneState {
        val now = views.map { it.file }
        if (files != null && files != now) pane.newHead(emptySet())
        files = now
        return pane
    }
}

@Composable
private fun ReadOnlyDiff(key: String, files: List<FileView>, images: ImageSource?, main: MainViewModel, web: String, header: @Composable () -> Unit) {
    val prefs by PullsSettings.state.collectAsStateWithLifecycle()
    val holder = viewModel(key = "pulls:pane:$key") { PaneModel() }
    val pane = remember(files) { holder.of(files) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val style = rememberDiffStyle(prefs, maxWidth)
        DiffPane(files, pane, style, emptyMap(), null, images, onWeb = { main.webLink = it.file.blobUrl ?: web }, contentPadding = listEnd(96.dp), compactHeaders = maxHeight < 400.dp, header = header)
        ToTop(pane.list, Modifier.align(Alignment.BottomEnd))
    }
}

private suspend fun views(files: List<FileChange>) = withContext(Dispatchers.Default) { files.map(::FileView) }

@Composable
private fun FilesLine(files: List<FileChange>, most: Int) {
    val states = LocalStateColors.current
    if (files.size >= most) Hint(stringResource(R.string.pulls_commit_files_cut, files.size))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Hint(pluralStringResource(R.plurals.pulls_files_changed, files.size, files.size), Modifier.padding(end = 8.dp))
        Text("+${files.sumOf { it.additions }}", color = states.open, style = MaterialTheme.typography.labelMedium, fontFamily = CodeFont)
        Text(" −${files.sumOf { it.deletions }}", color = states.closed, style = MaterialTheme.typography.labelMedium, fontFamily = CodeFont)
    }
}

@Composable
private fun ShareButton(url: String) {
    val context = LocalContext.current
    IconButton(onClick = { shareText(context, url) }) { Icon(Icons.Filled.Share, stringResource(R.string.share)) }
}

@Composable
fun CommitScreen(repository: String, sha: String, main: MainViewModel) {
    val loader = rememberLoader("commit:$repository@$sha") { refresh ->
        val detail = PullsData.commit(repository, sha, refresh)
        Loaded(detail.value to views(detail.value.files), detail.fetchedAt, detail.stale)
    }
    val state by loader.state.collectAsStateWithLifecycle()
    val web = "${Hosts.web}/$repository/commit/$sha"
    val context = LocalContext.current
    ScreenScaffold(stringResource(R.string.pulls_commit_screen_title, sha.take(7)), main, subtitle = repository, actions = { ShareButton(web); WebButton(main, web) }) { padding ->
        LoadedContent(state, { loader.load(true) }, main, web, Modifier.underBars(padding), onRevalidate = loader::revalidate) { (detail, views) ->
            val images = detail.parent?.let { ImageSource(repository, it, repository, detail.commit.sha) }
            ReadOnlyDiff("commit:$repository@$sha", views, images, main, detail.htmlUrl.ifEmpty { web }) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(Emoji.replace(detail.commit.headline), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    val body = detail.commit.message.substringAfter('\n', "").trim()
                    if (body.isNotEmpty()) Text(Emoji.replace(body), style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val name = detail.commit.authorLogin ?: detail.commit.authorName
                        Avatar(name, detail.commit.avatar)
                        Hint(
                            listOfNotNull(name, detail.commit.date.takeIf { it > 0 }?.let { timeText(it) }, stringResource(R.string.pulls_commit_verified).takeIf { detail.commit.verified }).joinToString(" · "),
                            Modifier.padding(horizontal = 8.dp).weight(1f),
                        )
                        CopyChip(detail.commit.shortSha) { copy(context, detail.commit.sha) }
                    }
                    FilesLine(detail.files, 3000)
                }
            }
        }
    }
}

@Composable
fun CompareScreen(path: PullsPath.Compare, main: MainViewModel) {
    val (repository, base, head) = path
    val loader = rememberLoader("compare:$repository:$base...$head") { refresh ->
        val c = PullsData.compare(repository, base, head, refresh)
        Loaded(c.value to views(c.value.files), c.fetchedAt, c.stale)
    }
    val state by loader.state.collectAsStateWithLifecycle()
    val web = "${Hosts.web}/$repository/compare/${path.range}"
    ScreenScaffold(stringResource(R.string.pulls_compare_title), main, subtitle = "$base ← $head", actions = { ShareButton(web); WebButton(main, web) }) { padding ->
        LoadedContent(state, { loader.load(true) }, main, web, Modifier.underBars(padding), onRevalidate = loader::revalidate) { (comparison, views) ->
            ReadOnlyDiff("compare:$repository:$base...$head", views, null, main, web) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (comparison.aheadBy == 0) Text(stringResource(R.string.pulls_nothing_to_compare, base, head), style = MaterialTheme.typography.bodyMedium)
                    else {
                        Text(stringResource(R.string.pulls_compare_summary, comparison.aheadBy, comparison.behindBy), style = MaterialTheme.typography.bodyMedium)
                        FilesLine(comparison.files, 300)
                        // GitHub's API only compares from where they parted. That is the same thing until the base moves on
                        if (path.direct && comparison.behindBy > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                            Hint(stringResource(R.string.pulls_compare_diverged, base, head), Modifier.weight(1f))
                            TextButton(onClick = { main.webLink = web }) { Text(stringResource(R.string.open_in_web)) }
                        }
                    }
                    if (comparison.aheadBy > 0 && !AppGraph.session.guest) {
                        androidx.compose.material3.FilledTonalButton(onClick = {
                            main.navigate(Route.Screen("pulls", PullsPath.New(repository, base, head).parts()))
                        }) { Text(stringResource(R.string.pulls_create)) }
                    }
                }
            }
        }
    }
}
