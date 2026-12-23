package io.github.professorengineergit.tentako.features.repos

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.problem
import java.io.InputStream
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [bytes] null = too large for the contents API, [size] null = nobody knows */
class PickedFile(val name: String, val size: Long?, val bytes: ByteArray?)

/** null when there is more than [max], without reading all of it */
internal fun readUpTo(input: InputStream, max: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val n = input.read(buffer)
        if (n < 0) return out.toByteArray()
        out.write(buffer, 0, n)
        if (out.size() > max) return null
    }
}

private fun read(context: Context, uri: Uri): PickedFile? = runCatching {
    var name = uri.lastPathSegment ?: "file"
    var size: Long? = null
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            c.getString(0)?.let { name = it }
            if (!c.isNull(1)) size = c.getLong(1)
        }
    }
    val known = size
    // some providers say 0 or nothing
    val bytes = if (known != null && known > ReposEdits.MAX_BYTES) null
    else (context.contentResolver.openInputStream(uri) ?: return null).use { readUpTo(it, ReposEdits.MAX_BYTES) }
    PickedFile(name.replace('/', '_'), bytes?.size?.toLong() ?: known?.takeIf { it > ReposEdits.MAX_BYTES }, bytes)
}.getOrNull()

/** keeps the picked files over a rotation */
class UploadModel(private val repo: String, private val ref: String, private val dir: String) : ViewModel() {
    var files by mutableStateOf<List<PickedFile>>(emptyList())
        private set
    /** name to reason */
    var skipped by mutableStateOf<List<Pair<String, Int>>>(emptyList())
        private set
    var message by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set
    var refusal by mutableStateOf<Problem?>(null)
        private set

    fun add(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val picked = withContext(Dispatchers.IO) { uris.map { it to read(AppGraph.context, it) } }
            val left = mutableListOf<Pair<String, Int>>()
            val next = files.toMutableList()
            picked.forEach { (uri, file) ->
                when {
                    file == null -> left += (uri.lastPathSegment ?: "?").substringAfterLast('/') to R.string.repos_upload_unreadable
                    next.any { it.name == file.name } -> left += file.name to R.string.repos_upload_again
                    else -> next += file
                }
            }
            files = next
            skipped = left
        }
    }

    fun remove(file: PickedFile) { files = files - file }

    fun clear() {
        files = emptyList()
        skipped = emptyList()
        refusal = null
        message = ""
    }

    /** one commit for all files, on top of the branch as it is now */
    fun send(message: String, label: (List<PickedFile>) -> String, onSent: () -> Unit) {
        if (busy) return
        val fitting = files.filter { it.bytes != null }
        if (AppGraph.session.demo) {
            Snacks.show(Snack(R.string.repos_demo_not_sent))
            clear()
            onSent()
            return
        }
        busy = true
        refusal = null
        viewModelScope.launch {
            try {
                val target = ReposSource.commitTarget(repo, ref)
                refusal = when {
                    target.head == null -> Problem(R.string.repos_block_no_branch)
                    !target.isBranch -> Problem(R.string.repos_block_not_branch)
                    else -> {
                        val additions = fitting.map { f -> listOf(dir, f.name).filter { it.isNotEmpty() }.joinToString("/") to f.bytes!! }
                        ReposEdits.commitChanges(repo, ref, target.head, message, additions, emptyList(), R.string.repos_snack_uploading, label(fitting))
                        clear()
                        onSent()
                        null
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                refusal = e.problem(AppGraph.context)
            } finally {
                busy = false
            }
        }
    }
}

/** contents API; same name gets replaced, [existing] tells which. closing it keeps what was picked */
@Composable
fun UploadSheet(model: UploadModel, ref: String, dir: String, existing: Set<String>, onPick: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val defaultMessage = stringResource(R.string.repos_upload_message)
    val fitting = model.files.filter { it.bytes != null }
    FormSheet(
        stringResource(R.string.repos_upload_files), onDismiss,
        buttons = {
            TextButton(enabled = !model.busy, onClick = { model.clear(); onDismiss() }) { Text(stringResource(if (model.files.isEmpty()) R.string.cancel else R.string.repos_discard)) }
            Button(enabled = fitting.isNotEmpty() && !model.busy, onClick = {
                model.send(
                    model.message.trim().ifEmpty { defaultMessage },
                    { sent -> if (sent.size == 1) sent.single().name else context.resources.getQuantityString(R.plurals.repos_files_count, sent.size, sent.size) },
                    onDismiss,
                )
            }) { Text(pluralStringResource(R.plurals.repos_upload_count, fitting.size, fitting.size)) }
        },
    ) {
        Text(stringResource(R.string.repos_upload_to, if (dir.isEmpty()) "/" else "$dir/", ref), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // said before one goes looking for a file
        Text(stringResource(R.string.repos_upload_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        model.files.forEach { f ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(RepoIcons.File, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.name, style = MaterialTheme.typography.bodyLarge)
                    val size = f.size?.let { fileSize(context, it) } ?: "> 1 MB"
                    val replaces = f.name in existing
                    Text(
                        when {
                            f.bytes == null -> stringResource(R.string.repos_upload_too_large, size)
                            replaces -> stringResource(R.string.repos_upload_replaces, size)
                            else -> size
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (f.bytes == null || replaces) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { model.remove(f) }, enabled = !model.busy) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_remove)) }
            }
        }
        if (model.skipped.isNotEmpty()) {
            val names = model.skipped.map { (name, why) -> "$name (${stringResource(why)})" }.joinToString(", ")
            Text(stringResource(R.string.repos_upload_skipped, names), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        OutlinedButton(onClick = onPick, enabled = !model.busy) {
            Icon(RepoIcons.Plus, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.repos_add_files))
        }
        OutlinedTextField(model.message, { model.message = it }, label = { Text(stringResource(R.string.repos_commit_message)) }, placeholder = { Text(defaultMessage) }, modifier = Modifier.fillMaxWidth())
        model.refusal?.let { Text(it.message(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
    }
}
