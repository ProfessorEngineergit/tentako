@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.ui.oneLine
import io.github.professorengineergit.tentako.core.SavedFirst
import io.github.professorengineergit.tentako.core.CheckState
import io.github.professorengineergit.tentako.ui.TentakoLoader
import io.github.professorengineergit.tentako.ui.RefreshBox
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Create
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.isDark
import io.github.professorengineergit.tentako.ui.problem
import androidx.compose.ui.unit.Dp
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.features.actions.ActionsIcons
import io.github.professorengineergit.tentako.core.RunState
import io.github.professorengineergit.tentako.features.actions.RunStateIcon
import io.github.professorengineergit.tentako.ui.LocalSettings
import androidx.compose.foundation.isSystemInDarkTheme
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [forbidden]: SSO or missing token scope, the web page helps there */
class Failure(val problem: Problem, val forbidden: Boolean)

fun Throwable.failure(): Failure = Failure(problem(AppGraph.context), this is GitHubException && code == 403)

data class LoadState<T>(val loaded: Loaded<T>? = null, val loading: Boolean = false, val failure: Failure? = null)

/** keeps the last good answer; demo mode edits it locally */
class Loader<T>(private val fetch: suspend (refresh: Boolean) -> Loaded<T>) : ViewModel() {
    private val current = MutableStateFlow(LoadState<T>())
    val state: StateFlow<LoadState<T>> = current.asStateFlow()
    private var job: Job? = null

    init {
        load(false)
    }

    fun load(refresh: Boolean) {
        job?.cancel()
        current.update { it.copy(loading = true, failure = null) }
        job = viewModelScope.launch {
            try {
                SavedFirst.run(refresh, load = fetch) { loaded -> current.update { it.copy(loaded = loaded, loading = false) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(loading = false, failure = e.failure()) }
            }
        }
    }

    // no spinner, old data stays on failure
    fun revalidate(refresh: Boolean) {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            try {
                val loaded = fetch(refresh)
                current.update { s -> if (loaded.stale != null && s.loaded != null && s.loaded.stale == null) s else s.copy(loaded = loaded, failure = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(failure = e.failure()) }
            }
        }
    }
}

@Composable
fun <T> rememberLoader(key: String, fetch: suspend (refresh: Boolean) -> Loaded<T>): Loader<T> =
    viewModel(key = "pulls:$key") { Loader(fetch) }

/** pull to refresh, saved-copy banner, empty state only when nothing loaded */
@Composable
fun <T> LoadedContent(
    state: LoadState<T>,
    onRefresh: () -> Unit,
    main: MainViewModel,
    webUrl: String?,
    modifier: Modifier = Modifier,
    onRevalidate: (Boolean) -> Unit = { onRefresh() },
    /** whose changes reload it */
    scopes: Set<String> = setOf(io.github.professorengineergit.tentako.data.Freshness.ANY),
    content: @Composable (T) -> Unit,
) {
    val loaded = state.loaded
    io.github.professorengineergit.tentako.ui.KeepFresh(loaded?.fetchedAt, failed = loaded == null && state.failure != null, busy = state.loading, scopes = scopes) { onRevalidate(it) }
    Column(modifier.fillMaxSize()) {
        StaleBanner(loaded?.stale, loaded?.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        // what is on screen is older than what was asked for
        if (loaded != null && loaded.stale == null) state.failure?.let { f ->
            Row(Modifier.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(f.problem.message(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                TextButton(onClick = onRefresh) { Text(stringResource(R.string.retry)) }
            }
        }
        RefreshBox(isRefreshing = state.loading && loaded != null, onRefresh = onRefresh, modifier = Modifier.weight(1f).fillMaxWidth()) {
            val failure = state.failure
            when {
                loaded == null && failure != null && failure.forbidden && webUrl != null -> EmptyState(
                    TentakoIcons.CloudOff, failure.problem.message(), stringResource(R.string.pulls_forbidden_text),
                    stringResource(R.string.open_in_web),
                ) { main.webLink = webUrl }
                loaded == null && failure != null -> EmptyState(
                    TentakoIcons.CloudOff, failure.problem.message(), stringResource(R.string.not_saved_yet), stringResource(R.string.retry), onRefresh,
                )
                loaded == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                else -> content(loaded.value)
            }
        }
    }
}

@Composable
fun checkColor(state: CheckState): Color {
    val states = LocalStateColors.current
    return when (state) {
        CheckState.SUCCESS -> states.open
        CheckState.FAILURE -> states.closed
        CheckState.PENDING, CheckState.QUEUED, CheckState.ACTION_REQUIRED -> io.github.professorengineergit.tentako.features.actions.runColors().attention
        else -> states.neutral
    }
}

fun checkText(state: CheckState): Int = when (state) {
    CheckState.SUCCESS -> R.string.pulls_check_success
    CheckState.FAILURE -> R.string.pulls_check_failure
    CheckState.PENDING -> R.string.pulls_check_pending
    CheckState.QUEUED -> R.string.pulls_check_waiting
    CheckState.ACTION_REQUIRED -> R.string.pulls_check_action_required
    CheckState.NEUTRAL -> R.string.pulls_check_neutral
    CheckState.SKIPPED -> R.string.pulls_check_skipped
    CheckState.CANCELLED -> R.string.pulls_check_cancelled
}

/** the same signs as in Actions, it's the same check */
@Composable
fun CheckIcon(state: CheckState, modifier: Modifier = Modifier, size: Dp = 18.dp) = RunStateIcon(
    when (state) {
        CheckState.SUCCESS -> RunState.SUCCESS
        CheckState.FAILURE -> RunState.FAILURE
        CheckState.PENDING -> RunState.IN_PROGRESS
        CheckState.QUEUED -> RunState.QUEUED
        CheckState.ACTION_REQUIRED -> RunState.ACTION_REQUIRED
        CheckState.NEUTRAL -> RunState.NEUTRAL
        CheckState.SKIPPED -> RunState.SKIPPED
        CheckState.CANCELLED -> RunState.CANCELLED
    },
    modifier, size,
)

/** GitHub's word for how it ended, or what a status says about itself */
@Composable
fun checkDetail(check: CheckItem): String = when (check.detail) {
    "timed_out" -> stringResource(R.string.pulls_check_timed_out)
    "stale" -> stringResource(R.string.pulls_check_stale)
    "startup_failure" -> stringResource(R.string.pulls_check_startup_failure)
    null, "", "success", "failure", "neutral", "cancelled", "skipped", "in_progress", "completed", "queued", "waiting", "requested", "pending", "action_required" -> stringResource(checkText(check.state))
    else -> check.detail
}

fun reviewIcon(state: ReviewState): ImageVector = when (state) {
    ReviewState.APPROVED -> Icons.Filled.Check
    ReviewState.CHANGES_REQUESTED -> ActionsIcons.Annotation
    ReviewState.COMMENTED -> TentakoIcons.Discussion
    ReviewState.DISMISSED -> TentakoIcons.NotPlanned
    ReviewState.PENDING -> Icons.Filled.Create
}

fun reviewText(state: ReviewState): Int = when (state) {
    ReviewState.APPROVED -> R.string.pulls_review_approved
    ReviewState.CHANGES_REQUESTED -> R.string.pulls_review_changes
    ReviewState.COMMENTED -> R.string.pulls_review_commented
    ReviewState.DISMISSED -> R.string.pulls_review_dismissed
    ReviewState.PENDING -> R.string.pulls_review_pending
}

@Composable
fun reviewColor(state: ReviewState): Color {
    val states = LocalStateColors.current
    return when (state) {
        ReviewState.APPROVED -> states.open
        ReviewState.CHANGES_REQUESTED -> states.closed
        ReviewState.PENDING -> checkColor(CheckState.PENDING)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

@Composable
fun darkTheme(): Boolean = isDark(LocalSettings.current, isSystemInDarkTheme())

@Composable
fun mergedColor(): Color = LocalStateColors.current.of(ItemState.MERGED)

fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("text", text))
    Snacks.show(Snack(R.string.pulls_copied))
}

/** waiting or refused, with Retry/Discard */
@Composable
fun PendingChanges(
    items: List<Outbox.Pending>,
    onDiscard: (Outbox.Pending) -> Unit,
    modifier: Modifier = Modifier,
    onRetry: (Outbox.Pending) -> Unit = { AppGraph.outbox.retry(it.id) },
) {
    val online by AppGraph.connectivity.state.collectAsStateWithLifecycle()
    if (items.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item ->
            val change = PullsOutbox.change(item) ?: return@forEach
            val failed = item.error != null
            Surface(
                color = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(stringResource(change.label), style = MaterialTheme.typography.labelLarge)
                        // enough of it to know which one, and to see that it isn't lost
                        if (change in WRITTEN) ReviewPayload.textOf(item.body)?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                        Text(
                            when {
                                failed -> stringResource(R.string.pending_failed, item.error.orEmpty())
                                !online.online -> stringResource(R.string.pending_offline)
                                item.notBefore > System.currentTimeMillis() -> stringResource(R.string.pending_soon)
                                else -> stringResource(R.string.pending_sending)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (failed) TextButton(onClick = { onRetry(item) }) { Text(stringResource(R.string.retry)) }
                    TextButton(onClick = { onDiscard(item) }) { Text(stringResource(if (change in WRITTEN) R.string.back_to_draft else R.string.pulls_discard)) }
                }
            }
        }
    }
}

/** changes that hold something typed. Taken back, that becomes a draft again */
internal val WRITTEN = setOf(Change.REVIEW, Change.COMMENT, Change.REPLY)

/** part of the screen is missing, which must not read as "there is none" */
@Composable
fun Partial(onRetry: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Hint(stringResource(R.string.pulls_partial), Modifier.weight(1f))
    TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
}

@Composable
fun Notice(text: String) = Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) = Text(
    text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier,
)

@Composable
fun SearchField(query: String, onQuery: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    androidx.compose.material3.TextField(
        query, { onQuery(it.oneLine()) }, singleLine = true, modifier = modifier.fillMaxWidth(),
        shape = androidx.compose.material3.SearchBarDefaults.inputFieldShape,
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = {
            androidx.compose.animation.AnimatedVisibility(query.isNotEmpty(), enter = androidx.compose.animation.scaleIn() + androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.scaleOut() + androidx.compose.animation.fadeOut()) {
                androidx.compose.material3.IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Filled.Close, stringResource(R.string.pulls_clear))
                }
            }
        },
        placeholder = { Text(placeholder) },
        colors = androidx.compose.material3.TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
        ),
    )
}
