package io.github.professorengineergit.tentako.ui

import android.content.Context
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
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
import kotlinx.coroutines.launch

/** asked for by hand: says so when there is nothing new, or when it could not look */
suspend fun askForUpdate(context: Context) {
    when (val answer = Updates.look(context, force = true)) {
        is Updates.Check.Failed -> answer.error.problem(context).let { Snacks.show(Snack(it.text, listOfNotNull(it.arg))) }
        Updates.Check.None -> Snacks.show(Snack(R.string.update_none))
        Updates.Check.Found -> Unit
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
    // a download goes on in the background, the sheet comes back when it is done
    var away by remember { mutableStateOf(false) }
    LaunchedEffect(download is Updates.Download.Running) { if (download !is Updates.Download.Running) away = false }
    if (away) return
    ModalBottomSheet(onDismissRequest = { if (download is Updates.Download.Running) away = true else Updates.later(context) }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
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
                    val p = d.progress
                    if (p == null) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    else LinearWavyProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, androidx.compose.ui.Alignment.CenterVertically) {
                        Text(stringResource(R.string.update_downloading), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = { Updates.cancel(context) }) { Text(stringResource(R.string.cancel)) }
                    }
                }
                else -> {
                    if (d is Updates.Download.Failed) {
                        Text(stringResource(R.string.update_failed), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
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
