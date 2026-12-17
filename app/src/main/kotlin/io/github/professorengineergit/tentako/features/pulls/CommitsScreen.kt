@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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

/** The commits of a pull request, oldest first like on GitHub, each with its check state. */
@Composable
fun CommitsScreen(repository: String, number: Int, main: MainViewModel) {
    val loader = rememberLoader("commits:$repository#$number") { PullsData.commits(repository, number, it) }
    val state by loader.state.collectAsStateWithLifecycle()
    val web = "https://github.com/$repository/pull/$number/commits"
    ScreenScaffold(stringResource(R.string.pulls_commits_title), main, subtitle = "$repository #$number", actions = { WebButton(main, web) }) { padding ->
        LoadedContent(state, { loader.load(true) }, main, web, Modifier.padding(padding)) { commits ->
            if (commits.isEmpty()) {
                EmptyState(TentakoIcons.Commit, stringResource(R.string.pulls_no_commits))
                return@LoadedContent
            }
            CommitList(commits) { main.navigate(Route.Screen("pulls", PullsPath.Commit(repository, it.sha).parts())) }
        }
    }
}

@Composable
fun CommitList(commits: List<CommitInfo>, header: @Composable () -> Unit = {}, onOpen: (CommitInfo) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        item { header() }
        itemsIndexed(commits, key = { _, it -> it.sha }) { index, commit ->
            Column(Modifier.grouped(index, commits.size)) { CommitRow(commit) { onOpen(commit) } }
        }
    }
}

@Composable
private fun CommitRow(commit: CommitInfo, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(TentakoIcons.Commit, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(commit.headline, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Hint("${commit.authorLogin ?: commit.authorName} · ${timeText(commit.date)}")
        }
        commit.state?.let { CheckIcon(it) }
        Spacer(Modifier.width(8.dp))
        Text(commit.shortSha, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
    }
}

/** A read-only diff screen body, for commits and comparisons. */
@Composable
fun ReadOnlyDiff(files: List<FileView>, images: ImageSource?, main: MainViewModel, web: String, header: @Composable () -> Unit) {
    val prefs by PullsSettings.state.collectAsStateWithLifecycle()
    val pane = remember(files) { DiffPaneState() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val style = rememberDiffStyle(prefs, splitFor(prefs.diffMode, maxWidth))
        DiffPane(files, pane, style, emptyMap(), null, images, onWeb = { main.webLink = it.file.blobUrl ?: web }, header = header)
    }
}

/** One commit: its message and its diff, shown with the same viewer. */
@Composable
fun CommitScreen(repository: String, sha: String, main: MainViewModel) {
    val loader = rememberLoader("commit:$repository@$sha") { refresh ->
        val detail = PullsData.commit(repository, sha, refresh)
        Loaded(detail.value to detail.value.files.map(::FileView), detail.fetchedAt, detail.stale)
    }
    val state by loader.state.collectAsStateWithLifecycle()
    val web = "https://github.com/$repository/commit/$sha"
    val context = LocalContext.current
    ScreenScaffold(stringResource(R.string.pulls_commit_screen_title, sha.take(7)), main, subtitle = repository, actions = { WebButton(main, web) }) { padding ->
        LoadedContent(state, { loader.load(true) }, main, web, Modifier.padding(padding)) { (detail, views) ->
            val images = detail.parent?.let { ImageSource(repository, it, repository, detail.commit.sha) }
            ReadOnlyDiff(views, images, main, detail.htmlUrl.ifEmpty { web }) {
                val states = LocalStateColors.current
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(detail.commit.headline, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    val body = detail.commit.message.substringAfter('\n', "").trim()
                    if (body.isNotEmpty()) Text(body, style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(detail.commit.authorLogin ?: detail.commit.authorName)
                        Hint(
                            "${detail.commit.authorLogin ?: detail.commit.authorName} · ${timeText(detail.commit.date)}",
                            Modifier.padding(start = 8.dp).weight(1f),
                        )
                        BranchChip(detail.commit.sha.take(7)) { copy(context, detail.commit.sha) }
                    }
                    Row {
                        Hint(pluralStringResource(R.plurals.pulls_files_changed, detail.files.size, detail.files.size) + " ", Modifier)
                        Text("+${detail.additions}", color = states.open, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        Text(" −${detail.deletions}", color = states.closed, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}

/** What a branch has that another has not: commits and the diff. Read only. */
@Composable
fun CompareScreen(repository: String, base: String, head: String, main: MainViewModel) {
    val loader = rememberLoader("compare:$repository:$base...$head") { refresh ->
        val c = PullsData.compare(repository, base, head, refresh)
        Loaded(c.value to c.value.files.map(::FileView), c.fetchedAt, c.stale)
    }
    val state by loader.state.collectAsStateWithLifecycle()
    val web = "https://github.com/$repository/compare/$base...$head"
    ScreenScaffold(stringResource(R.string.pulls_compare_title), main, subtitle = "$base ← $head", actions = { WebButton(main, web) }) { padding ->
        LoadedContent(state, { loader.load(true) }, main, web, Modifier.padding(padding)) { (comparison, views) ->
            ReadOnlyDiff(views, null, main, web) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.pulls_compare_summary, comparison.aheadBy, comparison.behindBy), style = MaterialTheme.typography.bodyMedium)
                    if (comparison.status != "identical") {
                        androidx.compose.material3.FilledTonalButton(onClick = {
                            main.navigate(Route.Screen("pulls", PullsPath.New(repository, base, head).parts()))
                        }) { Text(stringResource(R.string.pulls_create)) }
                    }
                }
            }
        }
    }
}
