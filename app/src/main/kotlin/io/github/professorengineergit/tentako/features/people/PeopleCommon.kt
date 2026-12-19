package io.github.professorengineergit.tentako.features.people

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.ImageMode
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoadState<T>(
    val loaded: Loaded<T>? = null,
    val loading: Boolean = false,
    val problem: Problem? = null,
    /** web might get past it (SSO, token scope) */
    val forbidden: Boolean = false,
)

/** cached while the app runs, refetched only on refresh */
class Loader<T>(private val fetch: suspend (Boolean) -> Loaded<T>) : ViewModel() {
    private val current = MutableStateFlow(LoadState<T>())
    val state: StateFlow<LoadState<T>> = current.asStateFlow()
    private var job: Job? = null

    init {
        load(false)
        // new account or demo mode: old answer belongs to someone else
        viewModelScope.launch {
            var first = true
            AppGraph.session.state.collect { if (!first) { current.value = LoadState(); load(false) }; first = false }
        }
    }

    fun load(refresh: Boolean) {
        job?.cancel()
        current.update { it.copy(loading = true, problem = null) }
        job = viewModelScope.launch {
            try {
                val value = fetch(refresh)
                current.update { it.copy(loaded = value, loading = false, forbidden = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update {
                    it.copy(loading = false, problem = e.problem(AppGraph.context), forbidden = (e as? GitHubException)?.code == 403)
                }
            }
        }
    }

    /** local only (optimistic updates, demo) */
    fun edit(change: (T) -> T) = current.update { s -> s.copy(loaded = s.loaded?.let { it.copy(value = change(it.value)) }) }
}

@Composable
fun <T> rememberLoader(key: String, fetch: suspend (Boolean) -> Loaded<T>): Loader<T> =
    viewModel(key = "people:$key") { Loader(fetch) }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> LoadedBody(loader: Loader<T>, main: MainViewModel, webUrl: String?, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    val state by loader.state.collectAsStateWithLifecycle()
    val value = state.loaded
    PullToRefreshBox(isRefreshing = state.loading && value != null, onRefresh = { loader.load(true) }, modifier = modifier.fillMaxSize()) {
        when {
            value == null && state.problem != null -> Failure(state.problem!!, state.forbidden, webUrl, main) { loader.load(true) }
            value == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            else -> Column(Modifier.fillMaxSize()) {
                StaleBanner(value.stale, value.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                content(value.value)
            }
        }
    }
}

@Composable
fun Failure(problem: Problem, forbidden: Boolean, webUrl: String?, main: MainViewModel, retry: () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f)) {
            EmptyState(
                TentakoIcons.CloudOff, problem.message(),
                if (forbidden) stringResource(R.string.people_forbidden_hint) else stringResource(R.string.not_saved_yet),
                stringResource(R.string.retry), retry,
            )
        }
        if (webUrl != null) {
            TextButton(onClick = { main.webLink = webUrl }, modifier = Modifier.padding(bottom = 24.dp)) { Text(stringResource(R.string.open_in_web)) }
        }
    }
}

/** initials when images are off or missing */
@Composable
fun Avatar(login: String, url: String?, size: Dp, modifier: Modifier = Modifier, square: Boolean = false) {
    val settings = LocalSettings.current
    val network by AppGraph.connectivity.state.collectAsStateWithLifecycle()
    val load = when (settings.images) {
        ImageMode.ALWAYS -> true
        ImageMode.UNMETERED -> network.unmetered
        ImageMode.NEVER -> false
    }
    val shape = if (square) RoundedCornerShape(size / 6) else CircleShape
    val src = url ?: if (PeopleApi.demo) null else "https://avatars.githubusercontent.com/$login?s=${(size.value * 3).toInt()}"
    Box(
        modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            login.take(1).uppercase(), color = MaterialTheme.colorScheme.onSecondaryContainer,
            style = if (size > 48.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
        if (load && src != null) AsyncImage(src, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun LanguageDot(color: String?, modifier: Modifier = Modifier) {
    val c = color?.let { runCatching { Color(it.toColorInt()) }.getOrNull() } ?: MaterialTheme.colorScheme.outline
    Box(modifier.size(10.dp).background(c, CircleShape))
}

/** via the outbox, Undo where it makes sense */
object PeopleWrites {
    private val undoMillis get() = AppGraph.settings.value.undoSeconds * 1000L

    fun send(
        method: String,
        path: String,
        body: String?,
        tag: String,
        @StringRes snack: Int,
        idempotent: Boolean = true,
        undo: Boolean = true,
        onUndo: () -> Unit = {},
    ): Outbox.Pending? {
        if (PeopleApi.demo) {
            Snacks.show(Snack(snack))
            return null
        }
        val wait = if (undo) undoMillis else 0L
        val pending = AppGraph.outbox.add(Outbox.Kind.REQUEST, wait, body = body, method = method, path = path, idempotent = idempotent, tag = tag)
        Snacks.show(Snack(snack, action = if (wait > 0) R.string.undo else null) {
            if (AppGraph.outbox.cancel(pending.id) != null) onUndo() else Snacks.show(Snack(R.string.too_late_to_undo))
        })
        return pending
    }

    fun graphql(body: String, tag: String, @StringRes snack: Int, idempotent: Boolean, undo: Boolean = true, onUndo: () -> Unit = {}) =
        send("POST", "/graphql", body, tag, snack, idempotent, undo, onUndo)
}

/** ours, not on GitHub yet */
@Composable
fun pendingWith(prefix: String): List<Outbox.Pending> {
    val all by AppGraph.outbox.state.collectAsStateWithLifecycle()
    return all.filter { it.tag?.startsWith(prefix) == true }
}

@Composable
fun FailedChanges(prefix: String, modifier: Modifier = Modifier) {
    val failed = pendingWith(prefix).filter { it.error != null }
    if (failed.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        failed.forEach { item ->
            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        stringResource(R.string.pending_failed, item.error.orEmpty()),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Row {
                        TextButton(onClick = { AppGraph.outbox.retry(item.id) }) { Text(stringResource(R.string.retry)) }
                        TextButton(onClick = { AppGraph.outbox.cancel(item.id) }) { Text(stringResource(R.string.people_discard)) }
                    }
                }
            }
        }
    }
}

/** fires once one of our changes with this prefix reached GitHub */
@Composable
fun OnSent(prefix: String, action: () -> Unit) {
    val now = pendingWith(prefix).filter { it.error == null }.map { it.id }.toSet()
    val before = androidx.compose.runtime.remember(prefix) { mutableSetOf<String>() }
    LaunchedEffect(now) {
        if ((before - now).isNotEmpty() && !PeopleApi.demo) action()
        before.clear()
        before.addAll(now)
    }
}

/** Close confirms before discarding (back gesture too); [actionLabel] always visible */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScaffold(
    title: String,
    main: MainViewModel,
    dirty: Boolean,
    actionLabel: String,
    actionEnabled: Boolean,
    onAction: () -> Unit,
    onDiscard: () -> Unit = {},
    content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit,
) {
    var confirm by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    fun close() = if (dirty) confirm = true else { main.back(); Unit }
    androidx.activity.compose.BackHandler(enabled = dirty) { confirm = true }
    androidx.compose.material3.Scaffold(
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = { Text(title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                navigationIcon = {
                    androidx.compose.material3.IconButton(onClick = ::close) {
                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Close, stringResource(R.string.people_close))
                    }
                },
                actions = {
                    androidx.compose.material3.Button(onClick = onAction, enabled = actionEnabled, modifier = Modifier.padding(end = 8.dp)) {
                        Text(actionLabel)
                    }
                },
            )
        },
        content = content,
    )
    if (confirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.people_discard_title)) },
            text = { Text(stringResource(R.string.people_discard_text)) },
            confirmButton = {
                TextButton(onClick = { confirm = false; onDiscard(); main.back() }) { Text(stringResource(R.string.people_discard)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.people_keep_editing)) } },
        )
    }
}
