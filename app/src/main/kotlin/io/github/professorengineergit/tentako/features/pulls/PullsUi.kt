@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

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
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import io.github.professorengineergit.tentako.core.ItemState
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
                val loaded = fetch(refresh)
                current.update { it.copy(loaded = loaded, loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(loading = false, failure = e.failure()) }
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
    content: @Composable (T) -> Unit,
) {
    val loaded = state.loaded
    Column(modifier.fillMaxSize()) {
        StaleBanner(loaded?.stale, loaded?.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        PullToRefreshBox(isRefreshing = state.loading && loaded != null, onRefresh = onRefresh, modifier = Modifier.weight(1f).fillMaxWidth()) {
            val failure = state.failure
            when {
                loaded == null && failure != null && failure.forbidden && webUrl != null -> EmptyState(
                    TentakoIcons.CloudOff, failure.problem.message(), stringResource(R.string.pulls_forbidden_text),
                    stringResource(R.string.open_in_web),
                ) { main.webLink = webUrl }
                loaded == null && failure != null -> EmptyState(
                    TentakoIcons.CloudOff, failure.problem.message(), stringResource(R.string.not_saved_yet), stringResource(R.string.retry), onRefresh,
                )
                loaded == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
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
        CheckState.PENDING -> if (darkTheme()) Color(0xFFD29922) else Color(0xFF9A6700)
        else -> states.neutral
    }
}

fun checkIcon(state: CheckState): ImageVector = when (state) {
    CheckState.SUCCESS -> Icons.Filled.Check
    CheckState.FAILURE -> Icons.Filled.Close
    CheckState.PENDING -> TentakoIcons.Snooze
    CheckState.SKIPPED, CheckState.NEUTRAL -> TentakoIcons.NotPlanned
    CheckState.CANCELLED -> TentakoIcons.NotPlanned
}

fun checkText(state: CheckState): Int = when (state) {
    CheckState.SUCCESS -> R.string.pulls_check_success
    CheckState.FAILURE -> R.string.pulls_check_failure
    CheckState.PENDING -> R.string.pulls_check_pending
    CheckState.NEUTRAL -> R.string.pulls_check_neutral
    CheckState.SKIPPED -> R.string.pulls_check_skipped
    CheckState.CANCELLED -> R.string.pulls_check_cancelled
}

@Composable
fun CheckIcon(state: CheckState, modifier: Modifier = Modifier) =
    Icon(checkIcon(state), stringResource(checkText(state)), modifier.size(18.dp), tint = checkColor(state))

fun reviewIcon(state: ReviewState): ImageVector = when (state) {
    ReviewState.APPROVED -> Icons.Filled.Check
    ReviewState.CHANGES_REQUESTED -> TentakoIcons.IssueOpen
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
fun PendingChanges(items: List<Outbox.Pending>, onDiscard: (Outbox.Pending) -> Unit, modifier: Modifier = Modifier) {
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
                    if (failed) TextButton(onClick = { AppGraph.outbox.retry(item.id) }) { Text(stringResource(R.string.retry)) }
                    TextButton(onClick = { onDiscard(item) }) { Text(stringResource(R.string.pulls_discard)) }
                }
            }
        }
    }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) = Text(
    text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier,
)

fun durationText(context: Context, millis: Long): String {
    val seconds = millis / 1000
    return when {
        seconds < 60 -> context.getString(R.string.pulls_duration_seconds, seconds.toInt())
        seconds < 3600 -> context.getString(R.string.pulls_duration_minutes, (seconds / 60).toInt(), (seconds % 60).toInt())
        else -> context.getString(R.string.pulls_duration_hours, (seconds / 3600).toInt(), ((seconds % 3600) / 60).toInt())
    }
}

@Composable
fun SearchField(query: String, onQuery: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    androidx.compose.material3.TextField(
        query, onQuery, singleLine = true, modifier = modifier.fillMaxWidth(),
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
