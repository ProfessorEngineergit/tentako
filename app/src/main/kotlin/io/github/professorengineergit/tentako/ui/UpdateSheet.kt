package io.github.professorengineergit.tentako.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.BuildConfig
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.Updates
import io.github.professorengineergit.tentako.features.repos.fileSize
import io.github.professorengineergit.tentako.openWeb
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** asked for by hand: says so when there is nothing new, or when it could not look */
suspend fun askForUpdate(context: Context) {
    when (val answer = Updates.look(context, force = true)) {
        is Updates.Check.Failed -> answer.error.problem(context).let { Snacks.show(Snack(it.text, listOfNotNull(it.arg))) }
        Updates.Check.None -> Snacks.show(Snack(R.string.update_none))
        Updates.Check.Found -> Updates.show()
    }
}

/** the update is on show, everything behind it has to wait */
@Composable
fun updateShows(): Boolean {
    if (!BuildConfig.SELF_UPDATE) return false
    val offer by Updates.offer.collectAsStateWithLifecycle()
    val away by Updates.away.collectAsStateWithLifecycle()
    return offer != null && !away
}

// looks on every start and return. [screen]: what is open below, its own back button must not come first
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateSheet(shows: Boolean, screen: Any?) {
    if (!BuildConfig.SELF_UPDATE) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var mustBeAllowed by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        mustBeAllowed = Updates.mustBeAllowed(context)
        Updates.resume(context)
        if (Updates.auto(context)) scope.launch { Updates.check(context) }
    }
    val offer by Updates.offer.collectAsStateWithLifecycle()
    val download by Updates.download.collectAsStateWithLifecycle()
    // still needed while it slides out
    val last = remember { arrayOfNulls<Updates.Available>(1) }
    offer?.let { last[0] = it }
    val available = last[0] ?: return
    val close = {
        if (download is Updates.Download.Running) {
            Updates.hide()
            Snacks.show(Snack(R.string.update_goes_on))
        } else Updates.later(context)
    }
    BottomLayer(shows, close, screen) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.update_title, available.version), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.update_from, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (available.release.body.isNotBlank()) {
                // the notes give way, the buttons never do
                Column(Modifier.weight(1f, fill = false).heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
                    MarkdownText(available.release.body, repository = Updates.REPO)
                }
            }
            if (mustBeAllowed) Text(
                stringResource(R.string.update_allow), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (val d = download) {
                is Updates.Download.Running -> {
                    val part = if (d.total > 0) (d.done.toFloat() / d.total).coerceIn(0f, 1f) else null
                    if (part == null || d.step != Updates.Step.LOADING) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    else LinearWavyProgressIndicator(progress = { part }, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text(
                            when {
                                d.step == Updates.Step.OFFLINE -> stringResource(R.string.update_waiting)
                                d.step == Updates.Step.CONNECTING -> stringResource(R.string.update_connecting)
                                part == null -> stringResource(R.string.update_downloading)
                                else -> stringResource(R.string.update_progress, (part * 100).toInt(), fileSize(context, d.done), fileSize(context, d.total))
                            },
                            Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                        )
                        TextButton(onClick = { Updates.cancel(context) }) { Text(stringResource(R.string.cancel)) }
                    }
                    var slow by remember { mutableStateOf(false) }
                    LaunchedEffect(d.done) { slow = false; delay(20_000); slow = true }
                    if (slow) ByHand(R.string.update_slow, available)
                }
                else -> {
                    if (d is Updates.Download.Failed) {
                        ByHand(
                            when (d.why) {
                                Updates.Why.CONNECTION -> R.string.update_failed
                                Updates.Why.SPACE -> R.string.update_failed_space
                                Updates.Why.DAMAGED -> R.string.update_failed_damaged
                                Updates.Why.INSTALLER -> R.string.update_failed_installer
                            },
                            available, MaterialTheme.colorScheme.error,
                        )
                    }
                    val low = LocalWindowShape.current.low
                    val install = @Composable { modifier: Modifier ->
                        Button(onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            scope.launch { Updates.install(context, available) }
                        }, modifier = modifier) { Text(stringResource(R.string.update_install)) }
                    }
                    if (!low) install(Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (low) Arrangement.spacedBy(8.dp) else Arrangement.SpaceBetween) {
                        TextButton(onClick = { Updates.skip(context) }) { Text(stringResource(R.string.update_skip)) }
                        TextButton(onClick = { Updates.later(context) }) { Text(stringResource(R.string.update_later)) }
                        if (low) install(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * A sheet that is part of the screen and not a window of its own. Material's sheet opens and closes by itself while its
 * content changes, on some phones the update was gone before anyone had read it. This one goes only when [shows] says so.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BottomLayer(shows: Boolean, close: () -> Unit, screen: Any? = null, content: @Composable () -> Unit) {
    val still = LocalSettings.current.motion == MotionLevel.OFF
    val state = remember { MutableTransitionState(false) }.apply { targetState = shows }
    // it comes up by itself, a tap meant for the screen below must not send it away for hours
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(shows) { settled = false; if (shows) { delay(600); settled = true } }
    val leave = { if (settled && shows) close() }
    key(screen) { BackHandler(shows) { leave() } }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        val closeText = stringResource(R.string.update_later)
        AnimatedVisibility(state, enter = if (still) EnterTransition.None else fadeIn(), exit = if (still) ExitTransition.None else fadeOut()) {
            Box(
                Modifier.fillMaxSize().background(BottomSheetDefaults.ScrimColor)
                    .clickable(interactionSource = null, indication = null, onClickLabel = closeText, onClick = leave).clearAndSetSemantics { },
            )
        }
        AnimatedVisibility(
            state, Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(top = 8.dp),
            enter = if (still) EnterTransition.None else slideInVertically { it }, exit = if (still) ExitTransition.None else slideOutVertically { it },
        ) {
            val scope = rememberCoroutineScope()
            val pulled = remember { Animatable(0f) }
            var tall by remember { mutableIntStateOf(1) }
            val fast = with(LocalDensity.current) { 900.dp.toPx() }
            val title = stringResource(R.string.settings_updates)
            Surface(
                Modifier.widthIn(max = BottomSheetDefaults.SheetMaxWidth).fillMaxWidth().offset { IntOffset(0, pulled.value.roundToInt()) }
                    .onSizeChanged { tall = it.height.coerceAtLeast(1) }.semantics { paneTitle = title }
                    // a tap on the sheet itself is not one beside it
                    .pointerInput(Unit) { detectTapGestures { } }
                    .draggable(
                        rememberDraggableState { scope.launch { pulled.snapTo((pulled.value + it).coerceAtLeast(0f)) } }, Orientation.Vertical, enabled = shows,
                        onDragStopped = { speed -> if (settled && (speed > fast || pulled.value > tall * 0.35f)) close() else pulled.animateTo(0f) },
                    ),
                shape = BottomSheetDefaults.ExpandedShape, color = BottomSheetDefaults.ContainerColor,
            ) {
                Column(
                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BottomSheetDefaults.DragHandle(Modifier.clearAndSetSemantics { })
                    Box(Modifier.weight(1f, fill = false)) { content() }
                }
            }
        }
    }
}

/** the way around a download that doesn't work */
@Composable
private fun ByHand(text: Int, offer: Updates.Available, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val context = LocalContext.current
    val toolbar = MaterialTheme.colorScheme.surface.toArgb()
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(stringResource(text), Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { openWeb(context, offer.release.webUrl, toolbar, toolbar) }) { Text(stringResource(R.string.open_github)) }
    }
}
