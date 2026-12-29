package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.ui.oneLine
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.Serializable

/** GitHub clears it at that time */
private enum class Expiry(val label: Int) { KEEP(R.string.people_expiry_keep), NEVER(R.string.people_expiry_never), HOUR(R.string.people_expiry_hour), TODAY(R.string.people_expiry_today), WEEK(R.string.people_expiry_week) }

private fun Expiry.at(now: Long?): Long? = when (this) {
    Expiry.KEEP -> now
    Expiry.NEVER -> null
    Expiry.HOUR -> System.currentTimeMillis() + 3_600_000L
    Expiry.TODAY -> LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    Expiry.WEEK -> LocalDate.now().plusDays(7).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

@Serializable
private data class StatusDraft(val emoji: String, val message: String, val busy: Boolean)

/** what you set, or the way to set one. A tap opens the sheet */
@Composable
internal fun StatusButton(me: Profile, loader: Loader<Profile>) {
    var open by rememberSaveable { mutableStateOf(false) }
    val status = me.status
    if (status != null) StatusPill(status) { open = true }
    else OutlinedButton(onClick = { open = true }) { Text(stringResource(R.string.people_set_status)) }
    if (open) StatusSheet(me, loader) { open = false }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun StatusSheet(me: Profile, loader: Loader<Profile>, onDismiss: () -> Unit) {
    val before = StatusEdit(me.status?.emoji.orEmpty(), me.status?.message.orEmpty(), me.status?.busy ?: false)
    val end = me.status?.expiresAt?.takeIf { it > System.currentTimeMillis() }
    val unchanged = if (end != null) Expiry.KEEP else Expiry.NEVER
    // only an undone Save leaves one, it is used up by opening it
    val saved = remember { AppGraph.drafts.get(PeopleDrafts.STATUS).takeIf { it.isNotBlank() }?.let { runCatching { PeopleDrafts.json.decodeFromString<StatusDraft>(it) }.getOrNull() } }
    LaunchedEffect(Unit) { AppGraph.drafts.put(PeopleDrafts.STATUS, "") }
    var emoji by rememberSaveable { mutableStateOf(saved?.emoji ?: before.emoji) }
    var message by rememberSaveable { mutableStateOf(saved?.message ?: before.message) }
    var busy by rememberSaveable { mutableStateOf(saved?.busy ?: before.busy) }
    var expiry by rememberSaveable { mutableStateOf(unchanged) }
    val changed = emoji != before.emoji || message != before.message || busy != before.busy || expiry != unchanged
    val sent = remember { booleanArrayOf(false) }

    fun send(next: StatusEdit, typed: StatusDraft?) {
        // a second quick tap must not send it twice
        if (sent[0]) return
        sent[0] = true
        PeopleWrites.graphql(PeopleBodies.status(next), "profile:status", R.string.people_snack_status_saved, idempotent = true) {
            if (typed != null) AppGraph.drafts.put(PeopleDrafts.STATUS, PeopleDrafts.json.encodeToString(typed))
            loader.edit { it.copy(status = me.status) }
        }
        // optimistic, replaced by GitHub's answer once sent
        val none = next.emoji.isBlank() && next.message.isBlank() && !next.busy
        loader.edit { it.copy(status = if (none) null else UserStatus(next.emoji.ifBlank { null }, next.message, next.busy, next.expiresAt)) }
        onDismiss()
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.people_status), style = MaterialTheme.typography.titleLarge)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // side by side only while both labels fit
                val large = LocalDensity.current.fontScale > 1.3f
                val symbol = @Composable { modifier: Modifier ->
                    OutlinedTextField(
                        emoji, { emoji = it.oneLine().take(40) }, label = { Text(stringResource(R.string.people_field_emoji)) }, singleLine = true,
                        placeholder = { Text(":coffee:") }, modifier = modifier,
                    )
                }
                val words = @Composable { modifier: Modifier ->
                    OutlinedTextField(
                        message, { message = it.oneLine() }, label = { Text(stringResource(R.string.people_field_status)) }, singleLine = true,
                        isError = message.length > 80, supportingText = { Text("${message.length} / 80") }, modifier = modifier,
                    )
                }
                if (large) {
                    symbol(Modifier.fillMaxWidth())
                    words(Modifier.fillMaxWidth())
                } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    symbol(Modifier.weight(0.35f))
                    words(Modifier.weight(0.65f))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("🌴" to R.string.people_preset_holiday, "🤒" to R.string.people_preset_sick, "🎯" to R.string.people_preset_focus).forEach { (e, text) ->
                        val label = stringResource(text)
                        FilterChip(selected = emoji == e && message == label, onClick = { emoji = e; message = label }, label = { Text("$e $label") })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.people_busy))
                        Text(stringResource(R.string.people_busy_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(busy, { busy = it })
                }
                Text(stringResource(R.string.people_clear_status_after), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Expiry.entries.filter { it != Expiry.KEEP || end != null }.forEach { e ->
                        val label = if (e == Expiry.KEEP) stringResource(e.label, DateUtils.formatDateTime(LocalContext.current, end ?: 0, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)) else stringResource(e.label)
                        FilterChip(selected = expiry == e, onClick = { expiry = e }, label = { Text(label) })
                    }
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                if (me.status != null) TextButton(onClick = { send(StatusEdit(), null) }) { Text(stringResource(R.string.people_clear_status)) }
                else Spacer(Modifier)
                Button(onClick = { send(StatusEdit(emoji, message, busy, expiry.at(end)), StatusDraft(emoji, message, busy)) }, enabled = changed && message.length <= 80) {
                    Text(stringResource(R.string.people_save))
                }
            }
        }
    }
}
