package io.github.professorengineergit.tentako.features.repos

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A file picked on the phone. [bytes] is null when it is too large for the contents API. */
private class Picked(val name: String, val size: Long, val bytes: ByteArray?)

private fun read(context: Context, uri: Uri): Picked? = runCatching {
    var name = uri.lastPathSegment ?: "file"
    var size = -1L
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            c.getString(0)?.let { name = it }
            if (!c.isNull(1)) size = c.getLong(1)
        }
    }
    val bytes = if (size in 0..ReposEdits.MAX_BYTES.toLong()) context.contentResolver.openInputStream(uri)?.use { it.readBytes() } else null
    Picked(name.replace('/', '_'), if (size >= 0) size else bytes?.size?.toLong() ?: 0, bytes?.takeIf { it.size <= ReposEdits.MAX_BYTES })
}.getOrNull()

/**
 * Uploads files from the phone into [dir]. Each file becomes its own commit through the contents
 * API; a file of the same name is replaced.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadSheet(repo: String, ref: String, dir: String, onDismiss: () -> Unit, onSent: () -> Unit) {
    val context = LocalContext.current
    val defaultMessage = stringResource(R.string.repos_upload_message)
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<Picked>>(emptyList()) }
    var message by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        scope.launch {
            val picked = withContext(Dispatchers.IO) { uris.mapNotNull { read(context, it) } }
            files = (files + picked).distinctBy { it.name }
        }
    }
    LaunchedEffect(Unit) { pick.launch("*/*") }
    val fitting = files.filter { it.bytes != null }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.repos_upload_files), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.repos_upload_to, if (dir.isEmpty()) "/" else "$dir/", ref), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            files.forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(RepoIcons.File, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (f.bytes == null) stringResource(R.string.repos_upload_too_large, fileSize(context, f.size)) else fileSize(context, f.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (f.bytes == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { files = files - f }) { Text(stringResource(R.string.repos_remove)) }
                }
            }
            OutlinedButton(onClick = { pick.launch("*/*") }) {
                Icon(RepoIcons.Plus, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.repos_add_files))
            }
            OutlinedTextField(message, { message = it }, label = { Text(stringResource(R.string.repos_commit_message)) }, placeholder = { Text(stringResource(R.string.repos_upload_message)) }, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.repos_upload_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                Spacer(Modifier.width(8.dp))
                Button(enabled = fitting.isNotEmpty() && !busy, onClick = {
                    busy = true
                    scope.launch {
                        val text = message.trim().ifEmpty { defaultMessage }
                        // All files in one commit, on top of the branch as it is now.
                        val head = ReposSource.commitSha(repo, ref)
                        if (head == null) {
                            Snacks.show(Snack(R.string.problem_offline))
                            busy = false
                            return@launch
                        }
                        val additions = fitting.map { f -> listOf(dir, f.name).filter { it.isNotEmpty() }.joinToString("/") to f.bytes!! }
                        ReposEdits.commitChanges(
                            repo, ref, head, text, additions, emptyList(), R.string.repos_snack_uploading,
                            if (fitting.size == 1) fitting.single().name else pluralText(context, fitting.size),
                        )
                        busy = false
                        onDismiss()
                        onSent()
                    }
                }) { Text(pluralStringResource(R.plurals.repos_upload_count, fitting.size, fitting.size)) }
            }
        }
    }
}

private fun pluralText(context: Context, count: Int) = context.resources.getQuantityString(R.plurals.repos_files_count, count, count)
