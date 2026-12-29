package io.github.professorengineergit.tentako.ui

import androidx.compose.runtime.saveable.listSaver
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import kotlinx.serialization.json.contentOrNull
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.issues.ConfirmDialog
import io.github.professorengineergit.tentako.features.repos.Listed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

@Serializable
data class SavedReply(val title: String, val body: String, val fromGitHub: Boolean = false)

/** your own replies, kept on the device, plus the saved replies of your GitHub account (read only there) */
object SavedReplies {
    /** the account they belong to goes with them, nobody else gets to see them */
    class Remote(val login: String?, val replies: List<SavedReply>)

    private val json = Json { ignoreUnknownKeys = true }
    private val prefs by lazy { AppGraph.context.getSharedPreferences("saved_replies", Context.MODE_PRIVATE) }
    private val own = MutableStateFlow<List<SavedReply>>(emptyList())
    private val remote = MutableStateFlow(Remote(null, emptyList()))
    private var loaded = false

    val mine: StateFlow<List<SavedReply>> get() { ensure(); return own.asStateFlow() }
    val github: StateFlow<Remote> = remote.asStateFlow()

    private fun ensure() {
        if (loaded) return
        loaded = true
        own.value = runCatching { json.decodeFromString<List<SavedReply>>(prefs.getString("own", "[]")!!) }.getOrDefault(emptyList())
        carryOver()
    }

    // there was a second list in the issue settings
    private fun carryOver() {
        val old = AppGraph.context.getSharedPreferences("issues", Context.MODE_PRIVATE)
        val all = withSnippets(own.value, old.getString("snippets", null) ?: return) ?: return
        own.value = all
        // only forget them there once they are safe here
        if (prefs.edit().putString("own", json.encodeToString(all)).commit()) old.edit { remove("snippets") }
    }

    /** null = not readable, better left where it is */
    internal fun withSnippets(mine: List<SavedReply>, saved: String): List<SavedReply>? =
        runCatching { json.decodeFromString<List<SavedReply>>(saved) }.getOrNull()?.let { (mine + it).distinctBy { reply -> reply.body } }

    fun add(body: String) {
        ensure()
        val title = body.lineSequence().first { it.isNotBlank() }.trim().removePrefix("#").trim().take(60)
        own.update { list -> (listOf(SavedReply(title, body)) + list.filter { it.body != body }).take(MAX) }
        save()
    }

    /** [old] null = a new one */
    fun put(old: SavedReply?, reply: SavedReply) {
        ensure()
        own.update { list ->
            val others = list.filter { it == old || it.body != reply.body }
            if (old != null && old in others) others.map { if (it == old) reply else it } else (listOf(reply) + others).take(MAX)
        }
        save()
    }

    /** from a settings file. Added to the ones here, nobody loses what they wrote */
    fun bring(saved: String?) {
        // the old issue settings may just have come with the same file
        loaded = false
        ensure()
        own.value = withSnippets(own.value, saved ?: return)?.take(MAX) ?: return
        save()
    }

    private const val MAX = 200

    fun remove(reply: SavedReply) {
        own.update { list -> list.filter { it != reply } }
        save()
    }

    private fun save() = prefs.edit { putString("own", json.encodeToString(own.value)) }

    /** false when they could not be loaded */
    suspend fun refreshFromGitHub(): Boolean {
        if (AppGraph.session.demo || AppGraph.session.guest) return true
        val owner = AppGraph.login
        val found = try {
            parseSavedReplies(AppGraph.api.query("query { viewer { savedReplies(first: 50) { nodes { title body } } } }", key = "saved-replies").value)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
        remote.value = Remote(owner, found)
        return true
    }
}

internal fun parseSavedReplies(answer: String): List<SavedReply> {
    val nodes = Json.parseToJsonElement(answer).jsonObject["data"]!!.jsonObject["viewer"]!!.jsonObject["savedReplies"]!!.jsonObject["nodes"]!!.jsonArray
    return nodes.mapNotNull { n ->
        val o = n.jsonObject
        val body = o["body"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        SavedReply(o["title"]?.jsonPrimitive?.contentOrNull ?: body.take(40), body, fromGitHub = true)
    }
}

/** Every row once. GitHub allows the same text under two titles, both stay. */
internal fun savedReplyRows(mine: List<SavedReply>, github: List<SavedReply>): List<SavedReply> =
    (mine + github.filter { g -> mine.none { it.body == g.body } }).distinctBy { it.rowKey }

internal val SavedReply.rowKey: String get() = "${if (fromGitHub) "g" else "m"}:$title\n$body"

/** button for a composer: pick a saved reply to insert, or keep what you wrote for next time */
@Composable
fun SavedRepliesButton(text: String, onInsert: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(TentakoIcons.SavedReply, stringResource(R.string.saved_replies)) }
    if (open) SavedRepliesSheet(text, { onInsert(it); open = false }) { open = false }
}

private val replySaver = listSaver<SavedReply?, String>(save = { r -> if (r == null) emptyList() else listOf(r.title, r.body) }, restore = { l -> if (l.isEmpty()) null else SavedReply(l[0], l[1]) })

/** without [onInsert] a tap edits */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedRepliesSheet(text: String?, onInsert: ((String) -> Unit)?, onDismiss: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    // a rotation must not throw away what is being typed
    var editing by rememberSaveable(stateSaver = replySaver) { mutableStateOf(null) }
    var removing by remember { mutableStateOf<SavedReply?>(null) }
    val mine by SavedReplies.mine.collectAsState()
    val github by SavedReplies.github.collectAsState()
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { failed = !SavedReplies.refreshFromGitHub() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.saved_replies), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (text != null) TextButton(enabled = text.isNotBlank(), onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    SavedReplies.add(text)
                }) { Text(stringResource(R.string.saved_replies_keep)) }
                else TextButton(onClick = { editing = SavedReply("", "") }) { Text(stringResource(R.string.issues_add_snippet)) }
            }
            val all = remember(mine, github) { savedReplyRows(mine, github.replies.takeIf { github.login == AppGraph.login }.orEmpty()) }
            if (failed) {
                Text(
                    stringResource(R.string.saved_replies_failed), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            } else if (all.isEmpty()) {
                Text(
                    stringResource(R.string.saved_replies_empty), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
            LazyColumn(Modifier.weight(1f, fill = false).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(all, key = { it.rowKey }) { reply ->
                    Listed(all.indexOf(reply), all.size) {
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = onInsert != null || !reply.fromGitHub) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                if (onInsert != null) onInsert(reply.body) else editing = reply
                            }.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(reply.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    reply.body.replace('\n', ' '), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                )
                                if (reply.fromGitHub) Text(stringResource(R.string.saved_replies_from_github), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            if (!reply.fromGitHub) IconButton(onClick = { removing = reply }) { Icon(TentakoIcons.Close, stringResource(R.string.saved_replies_remove)) }
                        }
                    }
                }
            }
        }
    }
    editing?.let { reply ->
        ReplyDialog(reply, onDismiss = { editing = null }) { saved ->
            SavedReplies.put(reply.takeIf { it.body.isNotEmpty() }, saved)
            editing = null
        }
    }
    removing?.let { reply ->
        ConfirmDialog(
            stringResource(R.string.saved_replies_remove), reply.title, stringResource(R.string.saved_replies_remove), danger = true,
            onConfirm = { SavedReplies.remove(reply); removing = null }, onDismiss = { removing = null },
        )
    }
}

@Composable
private fun ReplyDialog(reply: SavedReply, onDismiss: () -> Unit, onSave: (SavedReply) -> Unit) {
    var title by rememberSaveable { mutableStateOf(reply.title) }
    var body by rememberSaveable { mutableStateOf(reply.body) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (reply.body.isEmpty()) R.string.issues_add_snippet else R.string.issues_edit_snippet)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it.oneLine() }, singleLine = true, label = { Text(stringResource(R.string.issues_snippet_name)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(body, { body = it }, minLines = 4, label = { Text(stringResource(R.string.issues_snippet_text)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onSave(SavedReply(title.trim(), body)) }, enabled = title.isNotBlank() && body.isNotBlank()) { Text(stringResource(R.string.issues_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
