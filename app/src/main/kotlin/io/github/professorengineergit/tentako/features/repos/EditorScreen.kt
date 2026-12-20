package io.github.professorengineergit.tentako.features.repos

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import kotlinx.coroutines.launch

/** quick typing is merged into one step */
class EditHistory {
    private val undo = ArrayDeque<TextFieldValue>()
    private val redo = ArrayDeque<TextFieldValue>()
    private var last = 0L

    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    fun record(before: TextFieldValue, now: Long = System.currentTimeMillis()) {
        if (undo.isEmpty() || now - last > 800) {
            undo.addLast(before)
            if (undo.size > 200) undo.removeFirst()
        }
        last = now
        redo.clear()
    }

    fun undo(current: TextFieldValue): TextFieldValue? = undo.removeLastOrNull()?.also { redo.addLast(current) }
    fun redo(current: TextFieldValue): TextFieldValue? = redo.removeLastOrNull()?.also { undo.addLast(current) }
}

/** [path] is a folder for new files. Text stays a draft until the commit reaches GitHub. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditorScreen(repo: String, ref: String, path: String, isNew: Boolean, main: MainViewModel) {
    val draftKey = ReposEdits.draftKey(repo, ref, path, isNew)
    val model: LoadModel<Contents>? = if (!isNew) viewModel(key = "repos:contents:$repo:$ref:$path") { LoadModel { ReposSource.contents(repo, ref, path, it) } } else null
    val modelState = model?.state?.collectAsStateWithLifecycle()?.value
    val blob = (modelState?.loaded?.value as? Contents.File)?.blob
    val original = blob?.bytes?.let { String(it, Charsets.UTF_8) }
    if (!isNew && original == null) {
        ScreenScaffold(stringResource(R.string.repos_edit_title, path.substringAfterLast('/')), main, subtitle = "$repo · $ref") { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                when {
                    modelState?.problem != null -> ProblemState(modelState.problem, { main.webLink = RepoPaths.webUrl(repo, CodeKind.EDIT, ref, path) }) { model.load(true) }
                    blob != null -> EmptyState(RepoIcons.File, stringResource(R.string.repos_cannot_edit))
                    else -> LoadingIndicator()
                }
            }
        }
        return
    }
    Editor(repo, ref, path, isNew, draftKey, original.orEmpty(), blob?.sha, main) { model?.load(true) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Editor(repo: String, ref: String, path: String, isNew: Boolean, draftKey: String, original: String, sha: String?, main: MainViewModel, reload: () -> Unit) {
    val settings by ReposSettings.state.collectAsStateWithLifecycle()
    val saved = remember { AppGraph.drafts.get(draftKey) }
    // new file drafts keep the name on the first line
    var name by rememberSaveable { mutableStateOf(if (isNew) saved.substringBefore('\n', "") else path.substringAfterLast('/')) }
    var value by remember { mutableStateOf(TextFieldValue(if (isNew) saved.substringAfter('\n', "") else saved.ifEmpty { original })) }
    val history = remember { EditHistory() }
    var finding by rememberSaveable { mutableStateOf(false) }
    var find by rememberSaveable { mutableStateOf("") }
    var replace by rememberSaveable { mutableStateOf("") }
    var commitSheet by rememberSaveable { mutableStateOf(false) }
    var sent by rememberSaveable { mutableStateOf<String?>(null) }
    var sentPath by rememberSaveable { mutableStateOf<String?>(null) }
    val pending by AppGraph.outbox.state.collectAsStateWithLifecycle()
    val filePath = if (isNew) listOf(path, name.trim()).filter { it.isNotEmpty() }.joinToString("/") else path
    val mine = pending.filter { it.tag == ReposEdits.tag(repo, sentPath ?: filePath) }
    val failed = mine.lastOrNull { it.error != null }
    val changed = if (isNew) value.text.isNotEmpty() || name.isNotBlank() else value.text != original

    // unchanged file = no draft
    LaunchedEffect(value.text, name) {
        AppGraph.drafts.put(draftKey, if (isNew) "${name}\n${value.text}".takeIf { name.isNotBlank() || value.text.isNotEmpty() }.orEmpty() else if (changed) value.text else "")
    }
    // commit arrived: drop draft, close
    LaunchedEffect(sent, pending) {
        val id = sent ?: return@LaunchedEffect
        if (pending.none { it.id == id }) {
            sent = null
            if (id in ReposEdits.undone) return@LaunchedEffect
            AppGraph.drafts.put(draftKey, "")
            Snacks.show(Snack(R.string.repos_committed))
            main.back()
        }
    }

    fun change(next: TextFieldValue) {
        if (next.text != value.text) history.record(value)
        value = next
    }

    fun findNext() {
        if (find.isEmpty()) return
        val from = value.selection.max
        val at = value.text.indexOf(find, from, ignoreCase = true).takeIf { it >= 0 } ?: value.text.indexOf(find, 0, ignoreCase = true)
        if (at >= 0) value = value.copy(selection = TextRange(at, at + find.length))
        else Snacks.show(Snack(R.string.repos_no_matches))
    }

    val title = if (isNew) stringResource(R.string.repos_new_file) else stringResource(R.string.repos_edit_title, path.substringAfterLast('/'))
    ScreenScaffold(
        title, main, subtitle = "$repo · $ref",
        actions = {
            IconButton(onClick = { history.undo(value)?.let { value = it } }, enabled = history.canUndo) { Icon(RepoIcons.Undo, stringResource(R.string.repos_undo)) }
            IconButton(onClick = { history.redo(value)?.let { value = it } }, enabled = history.canRedo) { Icon(RepoIcons.Redo, stringResource(R.string.repos_redo)) }
            IconButton(onClick = { finding = !finding }) { Icon(Icons.Outlined.Search, stringResource(R.string.repos_find_replace)) }
            TextButton(onClick = { commitSheet = true }, enabled = changed && sent == null && (!isNew || (name.isNotBlank() && !name.trim().endsWith("/")))) { Text(stringResource(R.string.repos_commit)) }
        }    
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            if (sent != null && failed == null) {
                Notice(stringResource(R.string.repos_committing))
            }
            if (failed != null) {
                val conflict = ReposEdits.isConflict(failed.error)
                Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            if (conflict) stringResource(R.string.repos_conflict) else stringResource(R.string.pending_failed, failed.error.orEmpty()),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (conflict) {
                                TextButton(onClick = { main.webLink = RepoPaths.webUrl(repo, CodeKind.BLOB, ref, filePath) }) { Text(stringResource(R.string.repos_see_github_version)) }
                                TextButton(onClick = { AppGraph.outbox.cancel(failed.id); sent = null; reload() }) { Text(stringResource(R.string.repos_reload)) }
                            } else {
                                TextButton(onClick = { AppGraph.outbox.retry(failed.id) }) { Text(stringResource(R.string.send_now)) }
                            }
                            TextButton(onClick = { AppGraph.outbox.cancel(failed.id); sent = null }) { Text(stringResource(R.string.repos_discard)) }
                        }
                    }
                }
            }
            if (isNew) {
                OutlinedTextField(
                    name, { name = it.replace("\n", "") }, singleLine = true,
                    label = { Text(stringResource(R.string.repos_file_name)) },
                    prefix = { if (path.isNotEmpty()) Text("$path/") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            if (finding) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PillField(find, { find = it }, stringResource(R.string.repos_find_hint), Modifier.weight(1f).padding(vertical = 4.dp), onAction = ::findNext)
                            IconButton(onClick = ::findNext) { Icon(RepoIcons.Down, stringResource(R.string.repos_next)) }
                            IconButton(onClick = { finding = false }) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_close_find)) }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PillField(replace, { replace = it }, stringResource(R.string.repos_replace_hint), Modifier.weight(1f).padding(vertical = 4.dp), leading = null, imeAction = ImeAction.Done)
                            TextButton(onClick = {
                                val sel = value.selection
                                if (find.isNotEmpty() && value.text.substring(sel.min, sel.max).equals(find, ignoreCase = true)) {
                                    val text = value.text.replaceRange(sel.min, sel.max, replace)
                                    change(TextFieldValue(text, TextRange(sel.min + replace.length)))
                                }
                                findNext()
                            }) { Text(stringResource(R.string.repos_replace)) }
                            TextButton(onClick = {
                                if (find.isNotEmpty()) change(TextFieldValue(value.text.replace(find, replace, ignoreCase = true)))
                            }) { Text(stringResource(R.string.repos_replace_all)) }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            CodeField(value, ::change, settings, Modifier.weight(1f))
        }
    }

    if (commitSheet) {
        val scope = rememberCoroutineScope()
        CommitSheet(
            defaultMessage = if (isNew) "Create ${name.trim()}" else "Update ${path.substringAfterLast('/')}",
            ref = ref,
            onDismiss = { commitSheet = false },
        ) { message, newBranch ->
            commitSheet = false
            val bytes = value.text.toByteArray(Charsets.UTF_8)
            if (bytes.size > ReposEdits.MAX_BYTES) {
                Snacks.show(Snack(R.string.repos_too_large_to_commit))
                return@CommitSheet
            }
            scope.launch {
                val from = if (newBranch != null) ReposSource.commitSha(repo, ref) else null
                if (newBranch != null && from == null) {
                    Snacks.show(Snack(R.string.repos_branch_base_unknown))
                    return@launch
                }
                sentPath = filePath
                sent = ReposEdits.commitFile(repo, ref, filePath, bytes, sha, message, newBranch, from, main)?.id
            }
        }
    }
}

@Composable
private fun Notice(text: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
    }
}

/** follows the code settings */
@Composable
private fun CodeField(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, settings: CodeSettings, modifier: Modifier) {
    val colors = codeColors(settings.theme)
    val style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = settings.fontSize.sp, lineHeight = (settings.fontSize * 1.45f).sp, color = colors.text)
    val vertical = rememberScrollState()
    val horizontal = rememberScrollState()
    val lineCount = remember(value.text) { value.text.count { it == '\n' } + 1 }
    Row(modifier.fillMaxWidth().background(colors.background).verticalScroll(vertical)) {
        if (settings.lineNumbers && !settings.wrap) {
            Text(
                (1..lineCount).joinToString("\n"), style = style.copy(color = colors.lineNumber, textAlign = TextAlign.End),
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp).widthIn(min = 24.dp),
            )
        }
        Box(Modifier.weight(1f).then(if (settings.wrap) Modifier else Modifier.horizontalScroll(horizontal))) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                textStyle = style,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                modifier = Modifier.padding(8.dp).then(if (settings.wrap) Modifier.fillMaxWidth() else Modifier.widthIn(min = 600.dp)),
            )
        }
    }
}

/** no branch name = commit to [ref] */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommitSheet(defaultMessage: String, ref: String, onDismiss: () -> Unit, onCommit: (message: String, newBranch: String?) -> Unit) {
    var message by rememberSaveable { mutableStateOf("") }
    var toNewBranch by rememberSaveable { mutableStateOf(false) }
    var branch by rememberSaveable { mutableStateOf("patch-${System.currentTimeMillis() % 10000}") }
    val validBranch = BranchNames.isValid(branch)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.repos_commit_changes), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(message, { message = it }, label = { Text(stringResource(R.string.repos_commit_message)) }, placeholder = { Text(defaultMessage) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            Column(Modifier.selectableGroup()) {
                listOf(false to stringResource(R.string.repos_commit_to, ref), true to stringResource(R.string.repos_commit_new_branch)).forEach { (option, label) ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = toNewBranch == option, role = Role.RadioButton) { toNewBranch = option }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = toNewBranch == option, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            if (toNewBranch) {
                OutlinedTextField(
                    branch, { branch = it.trim() }, singleLine = true, isError = !validBranch,
                    label = { Text(stringResource(R.string.repos_branch_name)) },
                    supportingText = { Text(stringResource(if (validBranch) R.string.repos_new_branch_hint else R.string.repos_branch_invalid)) },
                    leadingIcon = { Icon(RepoIcons.Branch, null) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                Spacer(Modifier.width(8.dp))
                Button(enabled = !toNewBranch || validBranch, onClick = { onCommit(message.trim().ifEmpty { defaultMessage }, if (toNewBranch) branch else null) }) {
                    Icon(TentakoIcons.Commit, null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.repos_commit))
                }
            }
        }
    }
}

/** the parts of git's branch name rules that matter while typing */
object BranchNames {
    fun isValid(name: String): Boolean {
        if (name.isEmpty() || name.length > 250) return false
        if (name.startsWith("/") || name.endsWith("/") || name.endsWith(".") || name.endsWith(".lock") || name.startsWith("-")) return false
        if (name.contains("..") || name.contains("//") || name.contains("@{") || name == "@") return false
        return name.none { it.isWhitespace() || it in "~^:?*[\\" || it.code < 32 || it.code == 127 }
    }
}
