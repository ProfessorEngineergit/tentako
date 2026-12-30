package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.ui.Initial
import io.github.professorengineergit.tentako.core.SavedFirst
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.ui.CodeFont
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.runtime.remember
import io.github.professorengineergit.tentako.ui.TentakoLoader
import io.github.professorengineergit.tentako.ui.RefreshBox
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
                SavedFirst.run(refresh, load = fetch) { value -> current.update { it.copy(loaded = value, loading = false, forbidden = false) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update {
                    it.copy(loading = false, problem = e.problem(AppGraph.context), forbidden = (e as? GitHubException)?.code == 403)
                }
            }
        }
    }


    // no spinner, old data stays on failure
    fun revalidate(refresh: Boolean) {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            try {
                val loaded = fetch(refresh)
                current.update { s -> if (loaded.stale != null && s.loaded != null && s.loaded.stale == null) s else s.copy(loaded = loaded, problem = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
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
fun <T> LoadedBody(loader: Loader<T>, main: MainViewModel, webUrl: String?, modifier: Modifier = Modifier, onRefresh: () -> Unit = {}, content: @Composable (T) -> Unit) {
    val state by loader.state.collectAsStateWithLifecycle()
    val value = state.loaded
    io.github.professorengineergit.tentako.ui.KeepFresh(value?.fetchedAt, failed = value == null && state.problem != null, busy = state.loading) { loader.revalidate(it) }
    RefreshBox(isRefreshing = state.loading && value != null, onRefresh = { loader.load(true); onRefresh() }, modifier = modifier.fillMaxSize()) {
        when {
            value == null && state.problem != null -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
                Failure(state.problem!!, state.forbidden, webUrl, main) { loader.load(true) }
            }
            value == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
            else -> Column(Modifier.fillMaxSize()) {
                StaleBanner(value.stale, value.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                content(value.value)
            }
        }
    }
}

/** as tall as its text, so it also works inside a list */
@Composable
fun Failure(problem: Problem, forbidden: Boolean, webUrl: String?, main: MainViewModel, retry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        EmptyState(
            TentakoIcons.CloudOff, problem.message(),
            if (forbidden) stringResource(R.string.people_forbidden_hint) else null,
            stringResource(R.string.retry), retry,
        )
        if (webUrl != null) TextButton(onClick = { main.webLink = webUrl }) { Text(stringResource(R.string.open_in_web)) }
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
    val shape = if (square) RoundedCornerShape(size / 5) else CircleShape
    val src = url ?: if (PeopleApi.demo) null else "${Hosts.web}/${login.substringBefore('[')}.png?size=${(size.value * 3).toInt()}"
    Box(
        modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Initial(login, size)
        if (load && src != null) AsyncImage(src, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** `code` in titles and one-line texts, which are not worth a Markdown view */
@Composable
fun codeText(text: String): AnnotatedString {
    val background = MaterialTheme.colorScheme.surfaceContainerHighest
    return remember(text, background) {
        buildAnnotatedString {
            var at = 0
            for (m in inlineCode.findAll(text)) {
                append(Emoji.replace(text.substring(at, m.range.first)))
                withStyle(SpanStyle(fontFamily = CodeFont, background = background)) { append(m.groupValues[1]) }
                at = m.range.last + 1
            }
            append(Emoji.replace(text.substring(at)))
        }
    }
}

private val inlineCode = Regex("`([^`]+)`")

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

/** the same from a profile and from a list */
internal fun sendFollow(login: String, follow: Boolean) = PeopleWrites.send(
    if (follow) "PUT" else "DELETE", "/user/following/$login", null, "follow:$login",
    if (follow) R.string.people_snack_following else R.string.people_snack_unfollowed,
)

/** organizations have no REST address for this */
internal fun sendFollowOrganization(login: String, id: String, follow: Boolean) = PeopleWrites.graphql(
    PeopleBodies.subject(if (follow) PeopleBodies.FOLLOW_ORG else PeopleBodies.UNFOLLOW_ORG, "organizationId", id), "follow:$login",
    if (follow) R.string.people_snack_following else R.string.people_snack_unfollowed, idempotent = true,
)

/** what a queued follow or unfollow is going to do */
internal fun followsAfter(method: String?, body: String?): Boolean = method == "PUT" || body?.contains("{ followOrganization(") == true

/** a whole tag, or a family of them when it ends in ':' or '-'. "follow:ann" must not match "follow:anna" */
internal fun tagMatches(tag: String?, wanted: String): Boolean =
    tag != null && if (wanted.endsWith(':') || wanted.endsWith('-')) tag.startsWith(wanted) else tag == wanted

/** ours, not on GitHub yet */
@Composable
fun pendingWith(tag: String): List<Outbox.Pending> {
    val all by AppGraph.outbox.state.collectAsStateWithLifecycle()
    return all.filter { tagMatches(it.tag, tag) }
}

/** ours that the data loaded at [since] cannot know yet: waiting, or sent after it */
@Composable
internal fun ownChanges(tag: String, since: Long?): List<Outbox.Pending> {
    val sent by Freshness.recent.collectAsStateWithLifecycle()
    return sent.filter { it.item.tag == tag && it.at > (since ?: 0) }.map { it.item } + pendingWith(tag).filter { it.error == null }
}

/** Discard puts a written text back into its draft */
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
                        TextButton(onClick = { AppGraph.outbox.cancel(item.id)?.let(PeopleDrafts::restore) }) { Text(stringResource(R.string.people_discard)) }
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

/** Close confirms before discarding (back gesture too); [actionLabel] always visible. [onAction] says whether the editor is done */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScaffold(
    title: String,
    main: MainViewModel,
    dirty: Boolean,
    actionLabel: String,
    actionEnabled: Boolean,
    onAction: () -> Boolean,
    onDiscard: () -> Unit = {},
    onKeep: (() -> Unit)? = null,
    content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit,
) {
    var confirm by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    // the screen stays touchable while it slides away
    val done = androidx.compose.runtime.remember { booleanArrayOf(false) }
    fun leave() {
        if (done[0]) return
        done[0] = true
        main.back()
    }
    fun close() = when {
        !dirty -> leave()
        onKeep == null -> confirm = true
        !done[0] -> {
            onKeep()
            leave()
            Snacks.show(Snack(R.string.draft_saved, action = R.string.people_discard, onAction = onDiscard))
        }
        else -> Unit
    }
    androidx.activity.compose.BackHandler(enabled = dirty) { close() }
    // its Discard would mean the text that is open again
    if (onKeep != null) androidx.compose.runtime.LaunchedEffect(Unit) { Snacks.current.value?.takeIf { it.snack.text == R.string.draft_saved }?.let(Snacks::gone) }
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
                    androidx.compose.material3.Button(onClick = { if (!done[0]) done[0] = onAction() }, enabled = actionEnabled, modifier = Modifier.padding(end = 8.dp)) {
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
                TextButton(onClick = { confirm = false; onDiscard(); leave() }) { Text(stringResource(R.string.people_discard)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.people_keep_editing)) } },
        )
    }
}

@Composable
fun DraftRestored(startOver: () -> Unit) = androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
    Text(stringResource(R.string.people_draft_restored), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    TextButton(onClick = startOver) { Text(stringResource(R.string.issues_draft_start_over)) }
}
