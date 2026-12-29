package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.ui.oneLine
import io.github.professorengineergit.tentako.ui.CodeFont
import io.github.professorengineergit.tentako.features.repos.ReadableWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.DisposableEffect
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownFile
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable

@Serializable
data class GistDraft(val description: String = "", val public: Boolean = false, val files: List<DraftFile> = listOf(DraftFile()))

@Serializable
data class DraftFile(val filename: String = "", val content: String = "", val original: String? = null)

private val draftJson get() = PeopleDrafts.json

/** [id] null = new gist */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GistEditScreen(id: String?, main: MainViewModel) {
    if (id == null) {
        GistForm(null, null, main)
        return
    }
    val loader = rememberLoader("gist:$id:") { PeopleApi.gist(id, null, it) }
    val state by loader.state.collectAsStateWithLifecycle()
    val gist = state.loaded?.value
    if (gist == null) {
        ScreenScaffold(stringResource(R.string.people_edit_gist), main) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (state.problem != null) Failure(state.problem!!, state.forbidden, "https://gist.github.com/$id", main) { loader.load(true) }
                else LoadingIndicator()
            }
        }
        return
    }
    GistForm(gist, loader, main)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GistForm(gist: Gist?, loader: Loader<Gist>?, main: MainViewModel) {
    val key = PeopleDrafts.gist(gist?.id)
    val original = remember(gist) {
        gist?.let { g -> GistDraft(g.description.orEmpty(), g.public, g.files.map { DraftFile(it.filename, it.content.orEmpty(), it.filename) }) } ?: GistDraft()
    }
    val saved = remember(key) {
        AppGraph.drafts.get(key).takeIf { it.isNotBlank() }?.let { runCatching { draftJson.decodeFromString<GistDraft>(it) }.getOrNull() }
    }
    val start = saved ?: original
    var restored by rememberSaveable { mutableStateOf(saved != null) }
    var description by rememberSaveable { mutableStateOf(start.description) }
    var public by rememberSaveable { mutableStateOf(start.public) }
    val files = remember { mutableStateListOf<DraftFile>().apply { addAll(start.files) } }
    var preview by rememberSaveable { mutableStateOf(false) }
    val current = GistDraft(description, public, files.toList())
    val dirty = current != original
    val edits = files.map { GistFileEdit(it.filename, it.content, it.original) }
    val valid = PeopleBodies.canCreateGist(edits)
    val context = LocalContext.current

    val left = remember { booleanArrayOf(false) }
    val save by rememberUpdatedState { if (!left[0]) AppGraph.drafts.put(key, if (dirty) draftJson.encodeToString(current) else "") }
    // rotating or leaving right after typing
    DisposableEffect(Unit) { onDispose { save() } }

    // autosave
    LaunchedEffect(current) {
        delay(400)
        save()
    }

    fun submit(): Boolean {
        left[0] = true
        val text = draftJson.encodeToString(current)
        if (gist == null) {
            PeopleWrites.send(
                "POST", "/gists", PeopleBodies.newGist(description, public, edits), "gist-create",
                R.string.people_snack_gist_creating, idempotent = false,
                onUndo = { AppGraph.drafts.put(key, text) },
            )
        } else {
            PeopleWrites.send("PATCH", "/gists/${gist.id}", PeopleBodies.editGist(description, gist.files, edits), "gist-edit:${gist.id}", R.string.people_snack_gist_saved,
                onUndo = {
                    AppGraph.drafts.put(key, text)
                    loader?.edit { gist }
                })
            // kept until GitHub took it, a refused one can go back to the editor
            if (!PeopleApi.demo) AppGraph.drafts.put(PeopleDrafts.sentGist(gist.id), text)
            loader?.edit { g ->
                g.copy(description = description, files = files.filter { it.content.isNotBlank() }.map { f ->
                    // one that was only loaded in part stays known as such
                    gist.files.firstOrNull { it.filename == f.original }?.copy(filename = f.filename, content = f.content) ?: GistFile(f.filename, null, f.content.length, f.content)
                })
            }
        }
        AppGraph.drafts.put(key, "")
        main.back()
        return true
    }

    EditorScaffold(
        stringResource(if (gist == null) R.string.people_new_gist else R.string.people_edit_gist), main, dirty,
        actionLabel = stringResource(if (gist == null) R.string.people_create else R.string.people_save),
        actionEnabled = valid && (dirty || gist == null),
        onAction = ::submit,
        onDiscard = { left[0] = true; AppGraph.drafts.put(key, "") },
        onKeep = { save() },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).wrapContentWidth().widthIn(max = ReadableWidth).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (restored) DraftRestored {
                description = original.description
                public = original.public
                files.clear()
                files.addAll(original.files)
                restored = false
            }
            OutlinedTextField(
                description, { description = it.oneLine() }, label = { Text(stringResource(R.string.people_gist_description)) },
                modifier = Modifier.fillMaxWidth(),
            )
            if (gist == null) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(selected = !public, onClick = { public = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                        Text(stringResource(R.string.people_secret))
                    }
                    SegmentedButton(selected = public, onClick = { public = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                        Text(stringResource(R.string.people_public))
                    }
                }
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(12.dp)) {
                    Row(Modifier.padding(12.dp)) {
                        Icon(Icons.Outlined.Warning, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
                        Text(
                            stringResource(if (public) R.string.people_public_warning else R.string.people_secret_warning),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            } else {
                Text(
                    stringResource(if (gist.public) R.string.people_visibility_fixed_public else R.string.people_visibility_fixed_secret),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(selected = !preview, onClick = { preview = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.write)) }
                SegmentedButton(selected = preview, onClick = { preview = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.preview)) }
            }
            files.forEachIndexed { index, file ->
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                file.filename, { files[index] = file.copy(filename = it.oneLine().replace("/", "")) }, singleLine = true,
                                label = { Text(stringResource(R.string.people_filename)) },
                                placeholder = { Text(stringResource(R.string.people_filename_hint)) }, modifier = Modifier.weight(1f),
                            )
                            if (files.size > 1) {
                                IconButton(onClick = { files.removeAt(index) }) { Icon(Icons.Outlined.Delete, stringResource(R.string.people_remove_file)) }
                            }
                        }
                        if (preview) {
                            val isMd = file.filename.endsWith(".md", true) || file.filename.endsWith(".markdown", true)
                            when {
                                file.content.isBlank() -> Text(stringResource(R.string.nothing_to_preview), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                isMd -> MarkdownFile(file.content, translate = false)
                                else -> CodeView(file.content, file.filename, wrap = true, maxLines = 400)
                            }
                        } else {
                            val locked = gist?.files?.firstOrNull { it.filename == file.original }?.truncated == true
                            OutlinedTextField(
                                file.content, { if (!locked) files[index] = file.copy(content = it) }, minLines = 6, maxLines = 24, readOnly = locked,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = CodeFont),
                                placeholder = { Text(stringResource(R.string.people_file_content_hint)) }, modifier = Modifier.fillMaxWidth(),
                            )
                            if (locked) Text(
                                stringResource(R.string.people_file_locked),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (file.content.isEmpty()) {
                                TextButton(onClick = {
                                    val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                                    val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                    if (text.isNotEmpty()) files[index] = file.copy(content = text)
                                }) { Text(stringResource(R.string.people_paste)) }
                            }
                        }
                    }
                }
            }
            TextButton(onClick = { files.add(DraftFile()) }) {
                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                Text(stringResource(R.string.people_add_file), Modifier.padding(start = 6.dp))
            }
            if (!valid) {
                Text(stringResource(R.string.people_gist_needs_file), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
