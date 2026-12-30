package io.github.professorengineergit.tentako.ui

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import java.text.DateFormat
import java.util.Date

/** top of the app while browsing without an account: how much of GitHub's hourly allowance is left, and a way in */
@Composable
fun GuestBar(main: MainViewModel, quiet: Boolean = false) {
    val limits by AppGraph.limits.state.collectAsStateWithLifecycle()
    val core = limits["core"]
    val left = core?.remaining ?: 60
    val total = core?.limit ?: 60
    val share by animateFloatAsState(left.toFloat() / total.coerceAtLeast(1), label = "left")
    val colors = MaterialTheme.colorScheme
    val low = left < 10
    // who only follows apps hardly needs any of it
    if (quiet && !low) return
    val reset = core?.resetAt?.let { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it)) }
    var why by rememberSaveable { mutableStateOf(false) }
    if (why) AlertDialog(
        onDismissRequest = { why = false },
        title = { Text(stringResource(R.string.guest_why)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.guest_why_text))
                Text(stringResource(R.string.guest_why_saved))
                Text(
                    if (reset != null) stringResource(R.string.guest_left_until, left, total, reset) else stringResource(R.string.guest_left, left, total),
                    style = MaterialTheme.typography.labelLarge, color = if (low) colors.error else colors.primary,
                )
            }
        },
        confirmButton = { TextButton(onClick = { why = false }) { Text(stringResource(R.string.guest_why_ok)) } },
        dismissButton = { TextButton(onClick = { why = false; main.leaveGuest() }) { Text(stringResource(R.string.guest_sign_in)) } },
    )
    Surface(color = colors.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.clickable(onClickLabel = stringResource(R.string.guest_why)) { why = true }.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ring = if (low) colors.error else colors.primary
            val track = colors.outlineVariant
            Canvas(Modifier.size(28.dp)) {
                val stroke = 3.5.dp.toPx()
                drawArc(track, 0f, 360f, false, style = Stroke(stroke))
                drawArc(ring, -90f, 360f * share, false, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(stringResource(R.string.guest_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    if (low && reset != null) stringResource(R.string.guest_limit_until, left, total, reset) else stringResource(R.string.guest_limit, left, total),
                    style = MaterialTheme.typography.labelMedium, color = if (low) colors.error else colors.onSurfaceVariant,
                )
            }
            FilledTonalButton(onClick = main::leaveGuest) { Text(stringResource(R.string.guest_sign_in)) }
        }
    }
}

/** the same place in the demo: nothing here is real, and a way in */
@Composable
fun DemoBar(main: MainViewModel) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.clickable(onClickLabel = stringResource(R.string.accounts_title)) { main.accountSheet = true }
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(stringResource(R.string.demo_title), style = MaterialTheme.typography.titleSmall)
                if (!LocalWindowShape.current.low) Text(stringResource(R.string.demo_text), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
            FilledTonalButton(onClick = { main.addingAccount = true }) { Text(stringResource(R.string.guest_sign_in)) }
        }
    }
}
