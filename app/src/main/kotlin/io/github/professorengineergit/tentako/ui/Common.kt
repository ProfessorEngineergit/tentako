package io.github.professorengineergit.tentako.ui

import android.content.Context
import android.text.format.DateUtils
import androidx.annotation.AnyRes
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import io.github.professorengineergit.tentako.data.DateStyle
import kotlinx.coroutines.flow.MutableSharedFlow

/** A short message at the bottom of the screen, optionally with one action (usually Undo). */
/** A message at the bottom. With [quantity], [text] is a plurals resource and gets the count first. */
class Snack(
    @AnyRes val text: Int,
    val args: List<Any> = emptyList(),
    @StringRes val action: Int? = null,
    val quantity: Int? = null,
    val onAction: (() -> Unit)? = null,
)

object Snacks {
    val flow = MutableSharedFlow<Snack>(extraBufferCapacity = 8)
    fun show(snack: Snack) = flow.tryEmit(snack)
}

/** Something that went wrong, said in the user's language. */
class Problem(@StringRes val text: Int, val arg: String? = null) {
    @Composable fun message(): String = if (arg == null) stringResource(text) else stringResource(text, arg)
}

fun Throwable.problem(context: Context): Problem = when (this) {
    is OfflineException -> Problem(R.string.problem_offline)
    is RateLimitException -> Problem(R.string.problem_rate_limit, clock(context, resetAt))
    is GitHubException -> when (code) {
        401 -> Problem(R.string.problem_unauthorized)
        403 -> Problem(R.string.problem_forbidden, message)
        404 -> Problem(R.string.problem_not_found)
        else -> Problem(R.string.problem_github, message)
    }
    else -> Problem(R.string.problem_unknown, message ?: javaClass.simpleName)
}

fun clock(context: Context, millis: Long): String = DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_TIME)

fun formatTime(context: Context, millis: Long, style: DateStyle): String {
    val relative = DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
    val exact = DateUtils.formatDateTime(
        context, millis,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
    )
    return when (style) {
        DateStyle.RELATIVE -> relative
        DateStyle.EXACT -> exact
        DateStyle.BOTH -> "$relative · $exact"
    }
}

@Composable
fun timeText(millis: Long): String = formatTime(LocalContext.current, millis, LocalSettings.current.dates)

/** Says plainly when what is shown is a saved copy, and why. */
@Composable
fun StaleBanner(stale: Staleness?, fetchedAt: Long?, modifier: Modifier = Modifier) {
    if (stale == null || fetchedAt == null) return
    val context = LocalContext.current
    val saved = formatTime(context, fetchedAt, DateStyle.RELATIVE)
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

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String? = null, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp), textAlign = TextAlign.Center)
        if (text != null) {
            Text(
                text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (action != null) TextButton(onClick = onAction, modifier = Modifier.padding(top = 8.dp)) { Text(action) }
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

@StringRes fun reasonText(reason: Reason): Int = when (reason) {
    Reason.REVIEW_REQUESTED -> R.string.reason_review
    Reason.MENTION -> R.string.reason_mention
    Reason.ASSIGN -> R.string.reason_assign
    Reason.AUTHOR -> R.string.reason_author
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

/** The coloured pill GitHub shows next to a title. Icon and text, so colour is never the only hint. */
@Composable
fun StatePill(state: ItemState, isPullRequest: Boolean) {
    val color = LocalStateColors.current.of(state)
    Surface(color = color, contentColor = Color.White, shape = CircleShape) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(stateIcon(state, isPullRequest), null, Modifier.size(16.dp))
            Text(stringResource(stateText(state)), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

/** A GitHub label in its own colour, readable on light and dark. */
@Composable
fun LabelChip(name: String, hex: String) {
    val base = runCatching { Color("#$hex".toColorInt()) }.getOrDefault(Color.Gray)
    Surface(color = base.copy(alpha = 0.18f), contentColor = MaterialTheme.colorScheme.onSurface, shape = CircleShape) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(base, CircleShape))
            Text(name, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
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
