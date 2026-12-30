package io.github.professorengineergit.tentako.features.more

import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.ui.oneLine
import io.github.professorengineergit.tentako.features.repos.rememberListStateOf
import androidx.compose.foundation.layout.size
import kotlinx.coroutines.launch
import androidx.compose.material3.TextButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.FilterChip
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.features.repos.ReposSource
import io.github.professorengineergit.tentako.features.repos.LoadModel
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.repos.CodeKind
import io.github.professorengineergit.tentako.features.repos.LineRange
import io.github.professorengineergit.tentako.features.repos.OfflineRepos
import io.github.professorengineergit.tentako.features.repos.ReadableWidth
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.features.repos.RepoPaths
import io.github.professorengineergit.tentako.features.repos.repos
import io.github.professorengineergit.tentako.ui.CodeFont
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.timeText
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

object OfflineDownloads {
    /** [quiet]: one of many, who asked says it for all */
    fun start(context: Context, repo: String, ref: String, quiet: Boolean = false) {
        if (AppGraph.session.demo) {
            Snacks.show(Snack(R.string.repos_demo_not_sent))
            return
        }
        AppGraph.offline.started(repo)
        WorkManager.getInstance(context).enqueueUniqueWork(
            name(repo), ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<OfflineWorker>()
                .setInputData(workDataOf("repo" to repo, "ref" to ref, "account" to AppGraph.account))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
        if (!quiet) Snacks.show(Snack(R.string.more_offline_started, listOf(repo)))
    }

    fun updateAll(context: Context, copies: List<OfflineRepos.Saved>) {
        copies.forEach { start(context, it.repo, it.ref, quiet = true) }
        Snacks.show(Snack(R.string.more_offline_updating_all))
    }

    fun remove(context: Context, repo: String) {
        cancel(context, repo)
        val removal = AppGraph.offline.hide(repo)
        AppGraph.scope.launch(Dispatchers.IO) {
            // as long as the way back is offered
            delay(AppGraph.settings.value.undoSeconds.takeIf { it > 0 }?.times(1000L) ?: 12_000L)
            removal.finish()
        }
        Snacks.show(Snack(R.string.more_offline_removed, listOf(repo), action = R.string.undo) { if (!removal.undo()) Snacks.show(Snack(R.string.too_late_to_undo)) })
    }

    fun cancel(context: Context, repo: String) {
        WorkManager.getInstance(context).cancelUniqueWork(name(repo))
        AppGraph.offline.dismiss(repo)
    }

    private fun name(repo: String) = "offline:${repo.lowercase()}"
}

class OfflineWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val repo = inputData.getString("repo") ?: return@withContext Result.failure()
        val ref = inputData.getString("ref") ?: return@withContext Result.failure()
        val account = inputData.getString("account")
        // signed out or switched away meanwhile: not under someone else's name
        if (account != AppGraph.account) {
            AppGraph.offline.dismiss(repo)
            return@withContext Result.success()
        }
        AppGraph.offline.started(repo)
        try {
            val about = runCatching { AppGraph.api.read("/repos/$repo") { it }.value }.getOrNull()
            val request = okhttp3.Request.Builder().url("${Hosts.api}/repos/$repo/zipball/${RepoPaths.encodePath(ref)}").header("User-Agent", "Tentako")
            AppGraph.session.token?.takeIf { it.isNotBlank() }?.let { request.header("Authorization", "Bearer $it") }
            CLIENT.newCall(request.build()).execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                AppGraph.offline.store(account, repo, ref, about, r.body.byteStream())
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: OfflineRepos.NoRoom) {
            AppGraph.offline.failed(repo, applicationContext.getString(R.string.more_offline_no_room))
            Result.failure()
        } catch (e: Exception) {
            if (e.message?.startsWith("HTTP") != true && runAttemptCount < 3) return@withContext Result.retry()
            AppGraph.offline.failed(repo, applicationContext.getString(R.string.more_offline_failed))
            Result.failure()
        }
    }

    private companion object {
        // the token stays with the API, OkHttp leaves it out when GitHub sends us to the archive host
        val CLIENT: okhttp3.OkHttpClient by lazy { okhttp3.OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build() }
    }
}

/** keeps a repository on the device and says whether it is there */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OfflineChip(repo: String, ref: String, main: MainViewModel) {
    val context = LocalContext.current
    val copy = AppGraph.offline.saved.collectAsStateWithLifecycle().value.firstOrNull { it.repo.equals(repo, ignoreCase = true) }
    val download = AppGraph.offline.loading.collectAsStateWithLifecycle().value.entries.firstOrNull { it.key.equals(repo, ignoreCase = true) }?.value
    val busy = download != null && download.error == null
    var menu by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = copy != null, onClick = { if (copy != null || busy) menu = true else OfflineDownloads.start(context, repo, ref) },
            label = {
                Text(
                    when {
                        busy && download.bytes > 0 -> stringResource(R.string.more_offline_loading, Formatter.formatShortFileSize(context, download.bytes))
                        busy -> stringResource(R.string.more_offline_waiting)
                        copy != null -> stringResource(R.string.more_offline_kept, timeText(copy.savedAt))
                        download?.error != null -> joined(download.error, stringResource(R.string.retry))
                        else -> stringResource(R.string.more_offline_save)
                    },
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            },
            leadingIcon = { if (busy) LoadingIndicator(Modifier.size(18.dp)) else Icon(if (copy != null) TentakoIcons.Done else RepoIcons.Download, null, Modifier.size(18.dp)) },
        )
        DropdownMenu(menu, { menu = false }) {
            if (busy) DropdownMenuItem(text = { Text(stringResource(R.string.cancel)) }, onClick = { menu = false; OfflineDownloads.cancel(context, repo) })
            else if (copy != null) DropdownMenuItem(text = { Text(stringResource(R.string.more_offline_update)) }, onClick = { menu = false; OfflineDownloads.start(context, repo, ref) })
            if (copy != null) {
                DropdownMenuItem(text = { Text(stringResource(R.string.more_offline_search)) }, onClick = { menu = false; main.navigate(MoreFeature.screen(repo, "find")) })
                DropdownMenuItem(text = { Text(stringResource(R.string.more_offline_remove)) }, onClick = { menu = false; OfflineDownloads.remove(context, repo) })
            }
        }
    }
}

/** pushed to after the copy was made */
internal fun movedOn(copy: OfflineRepos.Saved, pushedAt: Long?) = pushedAt != null && pushedAt > copy.savedAt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OfflineScreen(main: MainViewModel) {
    val context = LocalContext.current
    val saved by AppGraph.offline.saved.collectAsStateWithLifecycle()
    val loading by AppGraph.offline.loading.collectAsStateWithLifecycle()
    val total = saved.sumOf { it.bytes }
    ScreenScaffold(
        stringResource(R.string.more_offline), main,
        subtitle = if (saved.size > 1) stringResource(R.string.more_offline_total, Formatter.formatShortFileSize(context, total)) else null,
    ) { padding ->
        val rows = (saved.map { it.repo } + loading.keys).distinctBy { it.lowercase() }
        if (rows.isEmpty()) {
            Box(Modifier.underBars(padding)) { EmptyState(RepoIcons.Download, stringResource(R.string.more_offline_empty), stringResource(R.string.more_offline_empty_text)) }
            return@ScreenScaffold
        }
        // one question for all of them
        val names = saved.map { it.repo }
        val pushed: LoadModel<Map<String, Long>> = viewModel(key = "more:offline:pushed:${names.joinToString()}") {
            LoadModel(autoLoad = !AppGraph.session.guest && names.isNotEmpty()) { Loaded(ReposSource.summaries(names).associate { it.fullName.lowercase() to it.updatedAt }, System.currentTimeMillis(), null) }
        }
        val pushedAt = pushed.state.collectAsStateWithLifecycle().value.loaded?.value.orEmpty()
        LazyColumn(Modifier.fillMaxSize().underBars(padding), contentPadding = listEnd(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (saved.size > 1) item {
                Box(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) {
                    TextButton(enabled = saved.any { loading[it.repo].let { l -> l == null || l.error != null } }, onClick = { OfflineDownloads.updateAll(context, saved) }) { Text(stringResource(R.string.more_offline_update_all)) }
                }
            }
            itemsIndexed(rows, key = { _, it -> it.lowercase() }) { i, repo ->
                val copy = saved.firstOrNull { it.repo.equals(repo, ignoreCase = true) }
                val download = loading[repo]
                Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().grouped(i, rows.size)) {
                    OfflineRow(repo, copy, download, moved = copy != null && movedOn(copy, pushedAt[repo.lowercase()]), main)
                    if (download != null && download.error == null) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun OfflineRow(repo: String, copy: OfflineRepos.Saved?, download: OfflineRepos.Loading?, moved: Boolean, main: MainViewModel) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val detail = when {
        download?.error != null -> download.error
        download != null && download.bytes > 0 -> stringResource(R.string.more_offline_loading, Formatter.formatShortFileSize(context, download.bytes))
        download != null -> stringResource(R.string.more_offline_waiting)
        copy != null -> joined(
            if (moved) stringResource(R.string.more_offline_moved) else null, copy.ref, pluralStringResource(R.plurals.more_files, copy.files, copy.files), Formatter.formatShortFileSize(context, copy.bytes),
            timeText(copy.savedAt),
        )
        else -> null
    }
    Line(repo, detail, onClick = copy?.let { { main.repos(RepoPaths.code(repo, CodeKind.TREE, it.ref)) } }, leading = { Mark(RepoIcons.Repo) }) {
        if (copy != null) IconButton(onClick = { main.navigate(MoreFeature.screen(repo, "find")) }) { Icon(Icons.Filled.Search, stringResource(R.string.more_offline_search)) }
        if (copy == null && download != null) IconButton(onClick = { OfflineDownloads.cancel(context, repo) }) { Icon(TentakoIcons.Close, stringResource(R.string.cancel)) }
        if (copy != null) Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.more_offline_update)) }, onClick = { menu = false; OfflineDownloads.start(context, repo, copy.ref) })
                DropdownMenuItem(text = { Text(stringResource(R.string.more_offline_remove)) }, onClick = {
                    menu = false
                    OfflineDownloads.remove(context, repo)
                })
            }
        }
    }
}

private class Found(val words: String, val files: List<String>, val matches: List<OfflineRepos.Match>)

@Composable
fun OfflineSearchScreen(repo: String, main: MainViewModel) {
    var words by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<Found?>(null) }
    val saved = AppGraph.offline.saved.collectAsStateWithLifecycle().value.firstOrNull { it.repo.equals(repo, ignoreCase = true) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalFocusManager.current
    LaunchedEffect(Unit) { if (words.isEmpty()) runCatching { focus.requestFocus() } }
    LaunchedEffect(words, saved?.savedAt) {
        val q = words.trim()
        if (q.length < 2) { found = null; return@LaunchedEffect }
        delay(250)
        found = withContext(Dispatchers.IO) {
            Found(q, AppGraph.offline.paths(repo).filter { it.contains(q, ignoreCase = true) }.sortedBy { byName(it, q) }.take(FILES), AppGraph.offline.search(repo, q, MATCHES) { isActive })
        }
    }
    ScreenScaffold(stringResource(R.string.more_offline_search), main, subtitle = repo) { padding ->
        Column(Modifier.fillMaxSize().underBars(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            OutlinedTextField(
                words, { words = it.oneLine() }, Modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus),
                placeholder = { Text(stringResource(R.string.more_find_hint)) }, singleLine = true, shape = CircleShape,
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = if (words.isEmpty()) null else ({ IconButton(onClick = { words = "" }) { Icon(TentakoIcons.Close, stringResource(R.string.clear)) } }),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard.clearFocus() }),
            )
            val result = found
            when {
                saved == null -> EmptyState(RepoIcons.Download, stringResource(R.string.more_offline_empty), stringResource(R.string.more_offline_empty_text))
                result == null -> Text(
                    stringResource(R.string.more_find_start, repo), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
                result.files.isEmpty() && result.matches.isEmpty() -> EmptyState(Icons.Filled.Search, stringResource(R.string.more_find_nothing))
                else -> {
                    val list = rememberListStateOf(result.words)
                    Box(Modifier.fillMaxSize()) {
                        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = listEnd(), horizontalAlignment = Alignment.CenterHorizontally) {
                            fun open(path: String, line: Int?) = main.repos(RepoPaths.code(repo, CodeKind.BLOB, saved.ref, path, line?.let { LineRange(it) }))
                            if (result.files.isNotEmpty()) item { SectionHeader(stringResource(R.string.more_find_files), Modifier.widthIn(max = ReadableWidth)) }
                            itemsIndexed(result.files, key = { _, it -> "f:$it" }) { i, path ->
                                Box(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().grouped(i, result.files.size)) {
                                    Line(path.substringAfterLast('/'), path.substringBeforeLast('/', "").ifEmpty { null }, { open(path, null) }, { Mark(RepoIcons.File) })
                                }
                            }
                            if (result.matches.isNotEmpty()) item { SectionHeader(stringResource(R.string.more_find_text), Modifier.widthIn(max = ReadableWidth)) }
                            itemsIndexed(result.matches, key = { _, it -> "m:${it.path}:${it.line}" }) { i, m ->
                                Box(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().grouped(i, result.matches.size)) { MatchRow(m) { open(m.path, m.line) } }
                            }
                            if (result.matches.size >= MATCHES) item {
                                Text(
                                    stringResource(R.string.more_find_more, MATCHES), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                        ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchRow(m: OfflineRepos.Match, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(m.text, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = CodeFont), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text("${m.path}:${m.line}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.StartEllipsis)
    }
}

/** the name itself beats a folder, a name starting with the words beats both */
internal fun byName(path: String, words: String): Int {
    val name = path.substringAfterLast('/')
    return when {
        name.equals(words, ignoreCase = true) || name.substringBeforeLast('.').equals(words, ignoreCase = true) -> 0
        name.startsWith(words, ignoreCase = true) -> 1
        name.contains(words, ignoreCase = true) -> 2
        else -> 3
    }
}

private const val FILES = 20
private const val MATCHES = 200
