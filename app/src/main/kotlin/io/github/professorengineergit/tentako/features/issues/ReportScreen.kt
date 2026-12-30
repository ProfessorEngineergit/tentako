package io.github.professorengineergit.tentako.features.issues

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.features.repos.Apps
import io.github.professorengineergit.tentako.features.repos.ReposHistory
import io.github.professorengineergit.tentako.features.repos.ReposSource
import io.github.professorengineergit.tentako.features.repos.SearchHit
import io.github.professorengineergit.tentako.features.repos.SearchQuery
import io.github.professorengineergit.tentako.features.repos.SearchScope
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.PillField
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.problem
import io.github.professorengineergit.tentako.ui.stateIcon
import io.github.professorengineergit.tentako.ui.stateText
import io.github.professorengineergit.tentako.ui.threadTitle
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay

/** which app is it about? Leads to the form of that repository */
@Composable
internal fun ReportScreen(main: MainViewModel) {
    val context = LocalContext.current
    val followed by Apps.followed().collectAsStateWithLifecycle()
    val history by ReposHistory.state.collectAsStateWithLifecycle()
    val pictures by SharedPictures.waiting.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var problem by remember { mutableStateOf<Problem?>(null) }
    val found by produceState<List<String>>(emptyList(), text) {
        problem = null
        val typed = text.trim()
        repository(typed)?.let { value = listOf(it); return@produceState }
        if (typed.length < 2) { value = emptyList(); return@produceState }
        delay(450)
        try {
            value = ReposSource.search(SearchScope.REPOSITORIES, typed, null, 1, false).value.items.filterIsInstance<SearchHit.RepoHit>().map { it.repo.fullName }.take(12)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = e.problem(context)
        }
    }
    val pick = { repo: String -> main.replaceTop(IssuesFeature.screen(repo, "new")) }
    ScreenScaffold(stringResource(R.string.report_title), main) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.readable().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp)) {
                if (pictures.isNotEmpty()) Text(pluralStringResource(R.plurals.report_waiting, pictures.size, pictures.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                PillField(
                    text, { text = it }, stringResource(R.string.report_which), Modifier.fillMaxWidth(), leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = if (text.isEmpty()) null else ({ IconButton(onClick = { text = "" }) { Icon(Icons.Filled.Close, stringResource(R.string.clear)) } }),
                )
                problem?.let { Text(it.message(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
            val apps = remember(followed) { followed.sortedBy { it.substringAfter('/').lowercase() } }
            val recent = remember(history, followed) { history.visited.map { it.fullName }.filter { it !in followed }.take(8) }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = listEnd()) {
                if (text.isNotBlank()) itemsIndexed(found, key = { _, it -> "f:$it" }) { i, repo -> Choice(repo, Modifier.readable().grouped(i, found.size), pick) }
                else {
                    if (apps.isNotEmpty()) item { SectionHeader(stringResource(R.string.report_yours), Modifier.readable()) }
                    itemsIndexed(apps, key = { _, it -> "a:$it" }) { i, repo -> Choice(repo, Modifier.readable().grouped(i, apps.size), pick) }
                    if (recent.isNotEmpty()) item { SectionHeader(stringResource(R.string.report_recent), Modifier.readable()) }
                    itemsIndexed(recent, key = { _, it -> "r:$it" }) { i, repo -> Choice(repo, Modifier.readable().grouped(i, recent.size), pick) }
                }
            }
        }
    }
}

/** a link or owner/name needs no search */
internal fun repository(text: String): String? {
    val path = SearchQuery.link(text)?.substringAfter("://")?.substringAfter('/')?.substringBefore('?')?.substringBefore('#') ?: text
    val parts = path.split('/').filter { it.isNotEmpty() }
    if (parts.size < 2 || (path == text && parts.size != 2)) return null
    return "${parts[0]}/${parts[1].removeSuffix(".git")}".takeIf(GitHubLinks::isRepository)
}

@Composable
private fun Choice(repo: String, modifier: Modifier, onPick: (String) -> Unit) {
    Row(modifier.clickable(role = Role.Button) { onPick(repo) }.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        io.github.professorengineergit.tentako.features.repos.Avatar(repo, null, 36.dp)
        Column(Modifier.weight(1f)) {
            Text(repo.substringAfter('/'), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(repo.substringBefore('/'), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** the words of a title that say something, GitHub wants all of them to be there */
internal fun tellingWords(title: String): List<String> =
    Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}_-]*").findAll(title).map { it.value }.filter { it.length >= 4 || it.any { c -> c.code > 0x2E80 } }.distinctBy { it.lowercase() }
        .sortedByDescending { it.length }.take(2).toList()

/** says nothing unless there is something, typing a title must not feel like a search */
@Composable
internal fun SimilarIssues(repository: String, title: String, onOpen: (Reference) -> Unit) {
    val words = remember(title) { tellingWords(title) }
    var found by remember { mutableStateOf<List<Reference>>(emptyList()) }
    LaunchedEffect(repository, words) {
        if (words.isEmpty()) { found = emptyList(); return@LaunchedEffect }
        delay(900)
        found = try {
            IssuesStore.references(repository, words.joinToString(" "), issuesOnly = true).take(3)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    if (found.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.report_similar), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        found.forEach { issue ->
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(issue) }.heightIn(min = 48.dp).padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Icon(stateIcon(issue.state, false), stringResource(stateText(issue.state)), Modifier.size(18.dp), tint = LocalStateColors.current.of(issue.state, false))
                Text(threadTitle(issue.title), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
