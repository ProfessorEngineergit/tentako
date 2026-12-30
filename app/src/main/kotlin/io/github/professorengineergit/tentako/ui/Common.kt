package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import android.content.Context
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.annotation.AnyRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.OfflineException
import io.github.professorengineergit.tentako.core.RateLimitException
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.Staleness
import io.github.professorengineergit.tentako.core.SubjectKind
import io.github.professorengineergit.tentako.data.AppGraph
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** with [quantity], [text] is a plurals resource and gets the count first. The button opens [web], if there is one */
class Snack(
    @AnyRes val text: Int,
    val args: List<Any> = emptyList(),
    @StringRes val action: Int? = null,
    val quantity: Int? = null,
    val web: String? = null,
    val onAction: (() -> Unit)? = null,
)

/** what is on show, and until when; [until] is null while a plain message still waits to be seen */
class ShownSnack(val snack: Snack, val until: Long?)

object Snacks {
    private val shown = MutableStateFlow<ShownSnack?>(null)

    /** outlives the activity, so turning the device doesn't take Undo away */
    val current: StateFlow<ShownSnack?> = shown.asStateFlow()

    /** replaces, never queues */
    fun show(snack: Snack) {
        // Undo is worth as long as the change waits, seen or not
        val wait = AppGraph.settings.value.undoSeconds * 1000L
        shown.value = ShownSnack(snack, if (snack.action == R.string.undo && wait > 0) SystemClock.elapsedRealtime() + wait else null)
    }

    /** how much longer to show it; starts the clock of a plain message */
    fun remaining(item: ShownSnack, context: Context): Long {
        val now = SystemClock.elapsedRealtime()
        item.until?.let { return it - now }
        val usual = if (item.snack.action != null) 8_000L else 4_000L
        val time = if (slowReader(context)) maxOf(usual, 10_000L) else usual
        startedAt.getOrPut(item) { now }.let { return it + time - now }
    }

    fun gone(item: ShownSnack) {
        shown.compareAndSet(item, null)
        startedAt.remove(item)
    }

    /** what was undoable belongs to somebody else now */
    fun clear() { shown.value = null }

    private val startedAt = java.util.WeakHashMap<ShownSnack, Long>()

    // screen reader on
    fun slowReader(context: Context): Boolean =
        (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager)?.isTouchExplorationEnabled == true
}

/** behind messages that float over the page: dark in the light, but not glaring white in the dark */
@Composable
fun floatingSurface() = androidx.compose.material3.MaterialTheme.colorScheme.run { if (surface.luminance() < 0.5f) surfaceContainerHighest else inverseSurface }

@Composable
fun floatingAction() = androidx.compose.material3.MaterialTheme.colorScheme.run { if (surface.luminance() < 0.5f) primary else inversePrimary }

@androidx.compose.runtime.Composable
fun SwipeSnackbarHost(state: androidx.compose.material3.SnackbarHostState, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier) {
    androidx.compose.material3.SnackbarHost(state, modifier) { data ->
        val swipe = androidx.compose.material3.rememberSwipeToDismissBoxState()
        androidx.compose.runtime.LaunchedEffect(swipe.currentValue) {
            if (swipe.currentValue != androidx.compose.material3.SwipeToDismissBoxValue.Settled) data.dismiss()
        }
        androidx.compose.material3.SwipeToDismissBox(swipe, backgroundContent = {}) { androidx.compose.material3.Snackbar(
            data, containerColor = floatingSurface(), contentColor = androidx.compose.material3.contentColorFor(floatingSurface()), actionColor = floatingAction(),
        ) }
    }
}

/** shown in the user's language */
class Problem(@StringRes val text: Int, val arg: String? = null) {
    @Composable fun message(): String = if (arg == null) stringResource(text) else stringResource(text, arg)
    fun text(context: Context): String = if (arg == null) context.getString(text) else context.getString(text, arg)
}

fun Throwable.problem(context: Context): Problem = when (this) {
    is OfflineException -> Problem(R.string.problem_offline)
    is RateLimitException -> Problem(R.string.problem_rate_limit, clock(context, resetAt))
    is io.github.professorengineergit.tentako.core.DeviceFlow.Failure -> when (reason) {
        "device_flow_disabled" -> Problem(R.string.signin_failed_disabled)
        "incorrect_client_credentials", "unauthorized_client" -> Problem(R.string.signin_failed_client)
        "access_denied" -> Problem(R.string.signin_failed_denied)
        "expired_token" -> Problem(R.string.signin_failed_expired)
        else -> Problem(R.string.problem_github, message)
    }
    is GitHubException -> if ("has not been granted the required scopes" in message.orEmpty()) Problem(R.string.problem_scopes)
    else if (saysEmptyRepository(code, message)) Problem(R.string.problem_empty_repository)
    else when (code) {
        401 -> Problem(if (AppGraph.session.guest) R.string.problem_needs_account else R.string.problem_unauthorized)
        403 -> Problem(R.string.problem_forbidden, message)
        404 -> Problem(R.string.problem_not_found)
        else -> Problem(R.string.problem_github, message)
    }
    is java.io.IOException -> Problem(R.string.problem_network)
    else -> Problem(R.string.problem_unknown, message ?: javaClass.simpleName)
}

/** no commits yet. The contents answer 404 "This repository is empty.", the commits 409 "Git Repository is empty." */
internal fun saysEmptyRepository(code: Int, message: String?) = (code == 404 || code == 409) && message.orEmpty().contains("repository is empty", ignoreCase = true)

fun clock(context: Context, millis: Long): String = DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_TIME)

/** saved copy shown: say so, and why */
@Composable
fun StaleBanner(stale: Staleness?, fetchedAt: Long?, modifier: Modifier = Modifier) {
    if (stale == null || fetchedAt == null) return
    val context = LocalContext.current
    val saved = formatTimeAfterFrom(context, fetchedAt)
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(12.dp), modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(TentakoIcons.CloudOff, null, Modifier.size(18.dp))
            Text(
                stringResource(if (stale == Staleness.OFFLINE) R.string.stale_offline else R.string.stale_limited, saved),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/** Scrolls when the window is too low, so the button stays reachable. Inside something that scrolls already it just takes its height. */
@Composable
fun EmptyState(icon: ImageVector, title: String, text: String? = null, action: String? = null, onAction: () -> Unit = {}) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val bounded = constraints.hasBoundedHeight
        // little height: symbol beside the text instead of above
        val beside = bounded && maxHeight < 280.dp && maxWidth > 320.dp
        val room = if (bounded) Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight) else Modifier
        val badge = @Composable { size: Dp ->
            Box(Modifier.size(size).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(size * 0.45f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val align = if (beside) TextAlign.Start else TextAlign.Center
        val words = @Composable {
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = align)
            if (text != null) {
                Text(
                    text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = align, modifier = Modifier.padding(top = 4.dp).widthIn(max = 480.dp),
                )
            }
            if (action != null) TextButton(onClick = onAction, modifier = Modifier.padding(top = 8.dp)) { Text(action) }
        }
        if (beside) {
            Row(room.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                badge(56.dp)
                Column(Modifier.weight(1f, fill = false)) { words() }
            }
        } else {
            Column(room.fillMaxWidth().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                badge(72.dp)
                Spacer(Modifier.height(16.dp))
                words()
            }
        }
    }
}

fun stateIcon(state: ItemState, isPullRequest: Boolean): ImageVector = when {
    isPullRequest && state == ItemState.MERGED -> TentakoIcons.Merged
    isPullRequest && state == ItemState.DRAFT -> TentakoIcons.Draft
    isPullRequest && (state == ItemState.CLOSED || state == ItemState.NOT_PLANNED) -> TentakoIcons.PullClosed
    isPullRequest -> TentakoIcons.PullRequest
    state == ItemState.CLOSED -> TentakoIcons.IssueClosed
    state == ItemState.NOT_PLANNED -> TentakoIcons.NotPlanned
    else -> TentakoIcons.IssueOpen
}

fun kindIcon(kind: SubjectKind): ImageVector = when (kind) {
    SubjectKind.ISSUE -> TentakoIcons.IssueOpen
    SubjectKind.PULL_REQUEST -> TentakoIcons.PullRequest
    SubjectKind.DISCUSSION -> TentakoIcons.Discussion
    SubjectKind.RELEASE -> TentakoIcons.Release
    SubjectKind.COMMIT -> TentakoIcons.Commit
    SubjectKind.CHECK_SUITE -> TentakoIcons.Checks
    SubjectKind.OTHER -> TentakoIcons.Inbox
}

/** GitHub tells how a run ended only in the title: "CI workflow run failed for main branch" */
fun runOutcome(title: String): Boolean? = when (Regex("\\bworkflow run\\b.*?\\b(failed|succeeded)\\b").find(title)?.groupValues?.get(1)) {
    "succeeded" -> true
    "failed" -> false
    else -> null
}

@StringRes fun reasonText(reason: Reason): Int = when (reason) {
    Reason.REVIEW_REQUESTED -> R.string.reason_review
    Reason.MENTION -> R.string.reason_mention
    Reason.ASSIGN -> R.string.reason_assign
    Reason.AUTHOR -> R.string.reason_author
    Reason.COMMENT -> R.string.reason_comment
    Reason.CI -> R.string.reason_ci
    Reason.SUBSCRIBED -> R.string.reason_subscribed
    Reason.OTHER -> R.string.reason_other
}

@StringRes fun stateText(state: ItemState): Int = when (state) {
    ItemState.OPEN -> R.string.state_open
    ItemState.DRAFT -> R.string.state_draft
    ItemState.MERGED -> R.string.state_merged
    ItemState.CLOSED -> R.string.state_closed
    ItemState.NOT_PLANNED -> R.string.state_not_planned
    ItemState.UNKNOWN -> R.string.state_unknown
}

/** icon + text so colour is never the only hint */
@Composable
fun StatePill(state: ItemState, isPullRequest: Boolean, more: String? = null, modifier: Modifier = Modifier, menu: Boolean = false) {
    val color = LocalStateColors.current.of(state, isPullRequest)
    Surface(color = color, contentColor = inkOn(color), shape = CircleShape, modifier = modifier) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(stateIcon(state, isPullRequest), null, Modifier.size(16.dp))
            Text(
                stringResource(stateText(state)) + more?.let { " · $it" }.orEmpty(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp).weight(1f, fill = false),
            )
            if (menu) Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(18.dp))
        }
    }
}

/** readable on light and dark */
@Composable
fun LabelChip(name: String, hex: String, modifier: Modifier = Modifier) {
    val base = runCatching { Color("#$hex".toColorInt()) }.getOrDefault(Color.Gray)
    Surface(color = base.copy(alpha = 0.18f), contentColor = MaterialTheme.colorScheme.onSurface, shape = CircleShape, modifier = modifier) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(base, CircleShape))
            Text(Emoji.replace(name), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
    )
}
