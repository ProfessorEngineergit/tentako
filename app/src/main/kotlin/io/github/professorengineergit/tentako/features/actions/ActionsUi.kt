package io.github.professorengineergit.tentako.features.actions

import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.CheckState
import io.github.professorengineergit.tentako.core.Job
import io.github.professorengineergit.tentako.core.RunState
import io.github.professorengineergit.tentako.core.WorkflowRun
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.Background
import io.github.professorengineergit.tentako.ui.LocalStateColors
import kotlinx.coroutines.delay

/** octicon-style */
object ActionsIcons {
    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r},$cy a$r,$r 0 1,0 ${2 * r},0 a$r,$r 0 1,0 ${-2 * r},0"

    private fun icon(name: String, lines: List<String>, fills: List<String> = emptyList()): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            lines.forEach {
                addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
            fills.forEach { addPath(addPathNodes(it), fill = SolidColor(Color.Black)) }
        }.build()

    private val ring = circle(12f, 12f, 9f)
    val Success = icon("success", listOf(ring, "M8,12.5 L11,15.5 L16,9.5"))
    val Failure = icon("failure", listOf(ring, "M9,9 L15,15 M15,9 L9,15"))
    val Cancelled = icon("cancelled", listOf(ring), listOf("M9,9 H15 V15 H9 Z"))
    val Skipped = icon("skipped", listOf(ring, "M6.5,17.5 L17.5,6.5"))
    val Queued = icon("queued", listOf(ring), listOf(circle(12f, 12f, 3.5f)))
    val InProgress = icon("inProgress", listOf("M12,3 A9,9 0 0,1 21,12"), listOf())
    val InProgressTrack = icon("inProgressTrack", listOf(ring))
    val Waiting = icon("waiting", listOf(ring, "M12,7 V12 L15,14"))
    val ActionRequired = icon("actionRequired", listOf(ring, "M12,7 V13"), listOf(circle(12f, 16.5f, 1.2f)))
    val Neutral = icon("neutral", listOf(ring, "M8,12 H16"))
    val Branch = icon("branch", listOf(circle(6f, 5f, 2.2f), circle(6f, 19f, 2.2f), circle(18f, 7f, 2.2f), "M6,7.2 V16.8", "M18,9.2 C18,14 6,12 6,16.8"))
    val Artifact = icon("artifact", listOf("M3,7.5 L12,3 L21,7.5 V16.5 L12,21 L3,16.5 Z", "M3,7.5 L12,12 L21,7.5", "M12,12 V21"))
    val Timer = icon("timer", listOf(circle(12f, 13f, 8f), "M12,9 V13 L14.5,14.5", "M10,2.5 H14"))
    val Workflow = icon("workflow", listOf("M3,4 H9 V10 H3 Z", "M15,14 H21 V20 H15 Z", "M6,10 V17 H15"))
    val Play = icon("play", listOf(ring), listOf("M10,8.5 L15.5,12 L10,15.5 Z"))
    val Wrap = icon("wrap", listOf("M3,6 H21", "M3,12 H17 a3,3 0 0,1 0,6 H12", "M14,16 L12,18 L14,20", "M3,18 H8"))
    val Clock = icon("clock", listOf(ring, "M12,7 V12 L15,14"))
    val ErrorJump = icon("errorJump", listOf(ring, "M12,7 V13"), listOf(circle(12f, 16.5f, 1.2f)))
    val Annotation = icon("annotation", listOf("M4,4 H20 V16 H13 L8,20 V16 H4 Z", "M12,7 V11"), listOf(circle(12f, 13.5f, 1f)))
    val Deploy = icon("deploy", listOf("M12,3 C16,6 17,10 16,15 H8 C7,10 8,6 12,3 Z", "M8,15 L5,19 H9 M16,15 L19,19 H15"), listOf(circle(12f, 9f, 1.6f)))
}

/** Primer's run state colours */
data class RunColors(val success: Color, val failure: Color, val attention: Color, val neutral: Color)

@Composable
fun runColors(): RunColors {
    val states = LocalStateColors.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return RunColors(states.open, states.closed, if (dark) Color(0xFFD29922) else Color(0xFF9A6700), states.neutral)
}

@Composable
fun RunState.color(): Color {
    val c = runColors()
    return when (CheckState.of(this).group) {
        CheckState.Group.PASSED -> c.success
        CheckState.Group.FAILED -> c.failure
        CheckState.Group.RUNNING, CheckState.Group.NEEDS_YOU -> c.attention
        CheckState.Group.OTHER -> c.neutral
    }
}

@StringRes fun RunState.label(): Int = when (this) {
    RunState.QUEUED -> R.string.actions_state_queued
    RunState.IN_PROGRESS -> R.string.actions_state_in_progress
    RunState.WAITING -> R.string.actions_state_waiting
    RunState.ACTION_REQUIRED -> R.string.actions_state_action_required
    RunState.SUCCESS -> R.string.actions_state_success
    RunState.FAILURE -> R.string.actions_state_failure
    RunState.CANCELLED -> R.string.actions_state_cancelled
    RunState.SKIPPED -> R.string.actions_state_skipped
    RunState.NEUTRAL -> R.string.actions_state_neutral
    RunState.TIMED_OUT -> R.string.actions_state_timed_out
    RunState.STALE -> R.string.actions_state_stale
    RunState.STARTUP_FAILURE -> R.string.actions_state_startup_failure
}

fun RunState.icon(): ImageVector = when (CheckState.of(this)) {
    CheckState.SUCCESS -> ActionsIcons.Success
    CheckState.FAILURE -> ActionsIcons.Failure
    CheckState.CANCELLED -> ActionsIcons.Cancelled
    CheckState.SKIPPED -> ActionsIcons.Skipped
    // waits for a person or a timer, not for a machine
    CheckState.QUEUED -> if (this == RunState.WAITING) ActionsIcons.Waiting else ActionsIcons.Queued
    CheckState.PENDING -> ActionsIcons.InProgress
    CheckState.ACTION_REQUIRED -> ActionsIcons.ActionRequired
    CheckState.NEUTRAL -> ActionsIcons.Neutral
}

/** spins while running; state is the TalkBack label */
@Composable
fun RunStateIcon(state: RunState, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    val color = state.color()
    val label = stringResource(state.label())
    if (state == RunState.IN_PROGRESS) {
        val turn = rememberInfiniteTransition(label = "spin")
        val angle by turn.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "angle")
        androidx.compose.foundation.layout.Box(modifier.size(size)) {
            Icon(ActionsIcons.InProgressTrack, null, Modifier.size(size), tint = color.copy(alpha = 0.3f))
            Icon(ActionsIcons.InProgress, label, Modifier.size(size).rotate(angle), tint = color)
        }
    } else {
        Icon(state.icon(), label, modifier.size(size), tint = color)
    }
}

/** (hours, minutes, seconds) worth saying, zeros at the end are left out */
internal fun durationParts(millis: Long): Triple<Long, Long, Long> {
    val seconds = millis / 1000
    return if (seconds >= 3600) Triple(seconds / 3600, seconds % 3600 / 60, 0) else Triple(0, seconds / 60, seconds % 60)
}

/** "1h 4m", "3m 12s", "3m", "8s" */
@Composable
fun durationText(millis: Long): String {
    val (h, m, s) = durationParts(millis)
    return when {
        h > 0 && m > 0 -> stringResource(R.string.actions_duration_hm, h, m)
        h > 0 -> stringResource(R.string.actions_duration_h, h)
        m > 0 && s > 0 -> stringResource(R.string.actions_duration_ms, m, s)
        m > 0 -> stringResource(R.string.actions_duration_m, m)
        else -> stringResource(R.string.actions_duration_s, s)
    }
}

fun eventText(event: String) = event.replace('_', ' ')

/** changes GitHub refused: retry or discard */
@Composable
fun FailedChanges(items: List<Outbox.Pending>, modifier: Modifier = Modifier) {
    if (items.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer, shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(stringResource(changeLabel(item.tag)), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.pending_failed, item.error.orEmpty()), style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(onClick = { ActionsWrites.retry(item.id) }) { Text(stringResource(R.string.retry)) }
                        TextButton(onClick = { ActionsWrites.discard(item.id) }) { Text(stringResource(R.string.actions_discard)) }
                    }
                }
            }
        }
    }
}

@StringRes private fun changeLabel(tag: String?): Int {
    val key = tag?.split(':')?.getOrNull(2)
    return when (Change.entries.firstOrNull { it.key == key }) {
        Change.RERUN -> R.string.actions_rerun_all
        Change.RERUN_FAILED -> R.string.actions_rerun_failed
        Change.RERUN_JOB -> R.string.actions_rerun_job
        Change.CANCEL -> R.string.actions_cancel_run
        Change.FORCE_CANCEL -> R.string.actions_force_cancel
        Change.APPROVE -> R.string.actions_approve_run
        Change.DEPLOYMENTS -> R.string.actions_review_deployments
        Change.DELETE_LOGS -> R.string.actions_delete_logs
        Change.DELETE_RUN -> R.string.actions_delete_run
        Change.ENABLE -> R.string.actions_enable_workflow
        Change.DISABLE -> R.string.actions_disable_workflow
        Change.DISPATCH, null -> R.string.actions_run_workflow
    }
}

/** null while nothing ran yet, waiting is not run time */
fun WorkflowRun.runTime(now: Long): Long? = when (state) {
    RunState.QUEUED, RunState.WAITING, RunState.ACTION_REQUIRED, RunState.SKIPPED -> null
    else -> durationMillis(now).takeIf { startedAt != null && it >= 1000 }
}

fun Job.runTime(now: Long): Long? = when (state) {
    RunState.QUEUED, RunState.WAITING, RunState.ACTION_REQUIRED, RunState.SKIPPED -> null
    else -> durationMillis(now)
}

/** the time, every second while [running] */
@Composable
fun clock(running: Boolean): Long {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(System.currentTimeMillis(), running, lifecycle) {
        value = System.currentTimeMillis()
        if (running) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(1000)
            }
        }
    }
    return now
}

/** looks again every few seconds while [active] and the screen is in front. unchanged answers don't count against the limit */
@Composable
fun WhileActive(active: Boolean, seconds: Int, reload: () -> Unit) {
    val action by rememberUpdatedState(reload)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(active, seconds, lifecycle) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(seconds * 1000L)
                if (Background.allowed()) action()
            }
        }
    }
}
