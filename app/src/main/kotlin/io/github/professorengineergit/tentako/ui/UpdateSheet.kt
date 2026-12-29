package io.github.professorengineergit.tentako.ui

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.BuildConfig
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.Updates
import io.github.professorengineergit.tentako.features.repos.fileSize
import io.github.professorengineergit.tentako.openWeb
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** asked for by hand: says so when there is nothing new, or when it could not look */
suspend fun askForUpdate(context: Context) {
    when (val answer = Updates.look(context, force = true)) {
        is Updates.Check.Failed -> answer.error.problem(context).let { Snacks.show(Snack(it.text, listOfNotNull(it.arg))) }
        Updates.Check.None -> Snacks.show(Snack(R.string.update_none))
        Updates.Check.Found -> Updates.show()
    }
}

// looks on every start and return
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateSheet() {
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
    val available = offer ?: return
    val away by Updates.away.collectAsStateWithLifecycle()
    if (away) return
    val close = {
        if (download is Updates.Download.Running) {
            Updates.hide()
            Snacks.show(Snack(R.string.update_goes_on))
        } else Updates.later(context)
    }
    // it comes up by itself, a tap meant for the screen below must not send it away for hours
    var settled by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != SheetValue.Hidden || settled })
    LaunchedEffect(sheet) {
        snapshotFlow { sheet.currentValue == SheetValue.Expanded && !sheet.isAnimationRunning }.first { it }
        delay(300)
        settled = true
    }
    // Material opens it only once. Whatever stopped that, only the person may send it away
    LaunchedEffect(sheet) {
        val down = { sheet.currentValue == SheetValue.Hidden && !sheet.isAnimationRunning }
        while (true) {
            snapshotFlow { down() }.first { it }
            delay(400)
            // on its own, being interrupted again must not end this
            if (down()) launch { sheet.show() }.join()
        }
    }
    // some phones close it on their own. Only a touch or the back button counts, everything else brings it back
    var touched by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = { if (settled && touched) close() }, sheetState = sheet, properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
    ) {
        OnTouch { if (settled) touched = true }
        BackHandler { if (settled) scope.launch { touched = true; sheet.hide() }.invokeOnCompletion { if (!sheet.isVisible) close() } }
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
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, androidx.compose.ui.Alignment.CenterVertically) {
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

/** a finger anywhere in this window, also beside the sheet */
@Composable
private fun OnTouch(touched: () -> Unit) {
    val view = LocalView.current
    val now by rememberUpdatedState(touched)
    DisposableEffect(view) {
        val window = generateSequence(view as Any?) { (it as? View)?.parent }.filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
        val before = window?.callback
        if (before != null) window.callback = object : Window.Callback by before {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) now()
                return before.dispatchTouchEvent(event)
            }
        }
        onDispose { if (before != null) window.callback = before }
    }
}

/** the way around a download that doesn't work */
@Composable
private fun ByHand(text: Int, offer: Updates.Available, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val context = LocalContext.current
    val toolbar = MaterialTheme.colorScheme.surface.toArgb()
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), androidx.compose.ui.Alignment.CenterVertically) {
        Text(stringResource(text), Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { openWeb(context, offer.release.webUrl, toolbar, toolbar) }) { Text(stringResource(R.string.open_github)) }
    }
}
