package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.ui.rememberConfirm
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.MarkdownText
import kotlinx.coroutines.delay

/** the text scrolls and the button stays below it, also in landscape with the keyboard open. [start] = text of an existing comment */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommentSheet(key: String, action: String, title: String? = null, start: String = "", repository: String? = null, onDismiss: () -> Unit, onSend: (String) -> Unit) {
    val drafts = AppGraph.drafts
    var text by rememberSaveable(key) { mutableStateOf(drafts.get(key).ifEmpty { start }) }
    var preview by rememberSaveable(key) { mutableStateOf(false) }
    val sent = remember(key) { booleanArrayOf(false) }
    val confirm = rememberConfirm()
    fun save() { if (!sent[0]) drafts.put(key, if (text == start) "" else text) }
    LaunchedEffect(text) {
        delay(300)
        save()
    }
    ModalBottomSheet(onDismissRequest = { save(); onDismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                title?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(selected = !preview, onClick = { preview = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.write)) }
                    SegmentedButton(selected = preview, onClick = { preview = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.preview)) }
                }
                if (preview) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        if (text.isBlank()) Text(stringResource(R.string.nothing_to_preview), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else MarkdownText(text, repository = repository)
                    }
                } else {
                    OutlinedTextField(
                        text, { text = it }, minLines = 5, placeholder = { Text(stringResource(R.string.comment_placeholder)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (text.isBlank() || text == start) "" else stringResource(R.string.draft_saved), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                Button(onClick = { confirm.send {
                    // a second quick tap must not send it twice
                    if (!sent[0]) {
                        sent[0] = true
                        drafts.put(key, "")
                        onSend(text.trim())
                        onDismiss()
                    }
                } }, enabled = text.isNotBlank() && text != start) {
                    Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(action)
                }
            }
        }
    }
}
