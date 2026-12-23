package io.github.professorengineergit.tentako.features.repos

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.CodeFont
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.TentakoLoader

/** [path] is a folder for new files. Text stays a draft until the commit reaches GitHub. */
@Composable
fun EditorScreen(repo: String, ref: String, path: String, isNew: Boolean, main: MainViewModel) {
    val model: EditorModel = viewModel(key = "editor:" + ReposEdits.draftKey(repo, ref, path, isNew)) { EditorModel(repo, ref, path, isNew) }
    val repoModel: LoadModel<Repo> = viewModel(key = RepoModels.repoKey(repo)) { RepoModels.repo(repo) }
    val info = repoModel.state.collectAsStateWithLifecycle().value.loaded?.value
    val branchModel: LoadModel<Boolean> = viewModel(key = RepoModels.branchKey(repo, ref)) { RepoModels.isBranch(repo, ref) }
    // unknown while loading or offline: GitHub decides then
    val isBranch = branchModel.state.collectAsStateWithLifecycle().value.loaded?.value != false
    val noRights = !AppGraph.session.demo && (AppGraph.session.guest || (info != null && (!info.canPush || info.archived)))
    val seen by rememberSaveable { mutableIntStateOf(model.done) }
    LaunchedEffect(model.done) { if (model.done != seen) main.back() }
    LaunchedEffect(model) {
        model.openPull = main::openLink
        if (model.done == seen) model.enter()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { model.save(now = true) }
    DisposableEffect(model) { onDispose { model.save(now = true) } }

    val web = RepoPaths.webUrl(repo, if (isNew) CodeKind.NEW else CodeKind.EDIT, ref, path)
    val fileName = path.substringAfterLast('/')
    val title = if (isNew) stringResource(R.string.repos_new_file) else stringResource(R.string.repos_edit_title, fileName)
    // an own text already written is still shown, to copy it
    if (model.phase == EditorModel.Phase.READY && (!noRights || model.changed)) {
        Editor(model, title, if (isNew) "" else fileName, isBranch, noRights, web, main)
        return
    }
    ScreenScaffold(title, main, subtitle = "$repo · $ref") { padding ->
        Box(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
            when {
                model.phase == EditorModel.Phase.READY -> EmptyState(
                    RepoIcons.Lock, stringResource(if (info?.archived == true) R.string.repos_edit_archived else R.string.repos_edit_no_rights),
                    if (info?.archived == true) null else stringResource(R.string.repos_edit_no_rights_text),
                    if (info?.archived == true) null else stringResource(R.string.repos_propose_web),
                ) { main.webLink = web }
                model.phase == EditorModel.Phase.PROBLEM -> ProblemState(model.problem!!, { main.webLink = web }) { model.load() }
                model.phase == EditorModel.Phase.FOLDER -> EmptyState(RepoIcons.Folder, stringResource(R.string.repos_edit_folder), action = stringResource(R.string.repos_open_folder)) {
                    main.back()
                    main.repos(RepoPaths.code(repo, CodeKind.TREE, ref, path))
                }
                model.phase == EditorModel.Phase.UNSUPPORTED -> EmptyState(
                    RepoIcons.File, stringResource(R.string.repos_cannot_edit), stringResource(R.string.repos_cannot_edit_text), stringResource(R.string.open_in_web),
                ) { main.webLink = RepoPaths.webUrl(repo, CodeKind.BLOB, ref, path) }
                else -> TentakoLoader()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Editor(model: EditorModel, title: String, fileName: String, isBranch: Boolean, noRights: Boolean, web: String, main: MainViewModel) {
    val settings by ReposSettings.state.collectAsStateWithLifecycle()
    val isNew = model.isNew
    val value = model.value
    var finding by rememberSaveable { mutableStateOf(false) }
    var find by rememberSaveable { mutableStateOf("") }
    var replace by rememberSaveable { mutableStateOf("") }
    var commitSheet by rememberSaveable { mutableStateOf(false) }
    var toNewBranch by rememberSaveable { mutableStateOf(false) }
    var showTheirs by rememberSaveable { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    val theirs = model.theirs
    val readOnly = model.locked || (theirs != null && showTheirs)
    // on its side a phone leaves about 90 dp above the keyboard
    val low = LocalConfiguration.current.screenHeightDp < 480
    val squeezed = low && WindowInsets.isImeVisible

    fun findNext() {
        if (find.isEmpty()) return
        val at = value.text.indexOf(find, value.selection.max, ignoreCase = true).takeIf { it >= 0 } ?: value.text.indexOf(find, 0, ignoreCase = true)
        if (at >= 0) model.change(value.copy(selection = TextRange(at, at + find.length)))
        else Snacks.show(Snack(R.string.repos_no_matches))
    }

    ScreenScaffold(
        if (isNew && squeezed && typing) NewFileName.clean(model.name).ifEmpty { title } else title, main, subtitle = "${model.repo} · ${model.ref}",
        actions = {
            // a phone has no room for all of them next to the file name
            val narrow = LocalConfiguration.current.screenWidthDp < 480
            if (!narrow || model.history.canUndo || model.history.canRedo) {
                IconButton(onClick = model::undo, enabled = !readOnly && model.history.canUndo) { Icon(RepoIcons.Undo, stringResource(R.string.repos_undo)) }
                IconButton(onClick = model::redo, enabled = !readOnly && model.history.canRedo) { Icon(RepoIcons.Redo, stringResource(R.string.repos_redo)) }
            }
            IconButton(onClick = { finding = !finding }) { Icon(Icons.Outlined.Search, stringResource(R.string.repos_find_replace)) }
            if (!noRights) {
                val ready = model.changed && !model.locked && theirs == null && (!isNew || NewFileName.valid(model.name))
                val commit = { toNewBranch = !isBranch; commitSheet = true }
                if (narrow) FilledTonalIconButton(onClick = commit, enabled = ready) { Icon(TentakoIcons.Commit, stringResource(R.string.repos_commit)) }
                else TextButton(onClick = commit, enabled = ready) { Text(stringResource(R.string.repos_commit)) }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            val refusal = model.refusal
            when {
                noRights -> Banner(stringResource(R.string.repos_edit_no_rights), error = true) {
                    TextButton(onClick = { main.webLink = web }) { Text(stringResource(R.string.repos_propose_web)) }
                }
                refusal != null -> Banner(
                    if (refusal.arg != null) stringResource(refusal.text, refusal.arg) else stringResource(refusal.text), error = true,
                ) {
                    if (model.sent != null) {
                        TextButton(onClick = { model.sent?.let(AppGraph.outbox::retry) }) { Text(stringResource(R.string.send_now)) }
                        TextButton(onClick = { model.takeBack() }) { Text(stringResource(R.string.repos_keep_editing)) }
                    }
                    if (refusal.kind == CommitRefusal.PROTECTED) TextButton(onClick = { toNewBranch = true; commitSheet = true }) { Text(stringResource(R.string.repos_commit_other_branch)) }
                }
                model.locked -> Banner(stringResource(R.string.repos_committing), error = false) {
                    if (model.sent != null) TextButton(onClick = { if (!model.takeBack()) Snacks.show(Snack(R.string.too_late_to_undo)) }) { Text(stringResource(R.string.repos_keep_editing)) }
                }
                theirs != null -> Banner(stringResource(R.string.repos_conflict), error = true) {
                    TextButton(onClick = { showTheirs = !showTheirs }) { Text(stringResource(if (showTheirs) R.string.repos_show_mine else R.string.repos_see_github_version)) }
                    TextButton(onClick = { model.settle(keepMine = false); showTheirs = false }) { Text(stringResource(R.string.repos_take_theirs)) }
                    TextButton(onClick = { model.settle(keepMine = true); showTheirs = false }) { Text(stringResource(R.string.repos_keep_mine)) }
                }
                model.other != null -> Banner(stringResource(R.string.repos_other_kept), error = false) {
                    TextButton(onClick = model::swap) { Text(stringResource(R.string.repos_swap_versions)) }
                    TextButton(onClick = model::forgetOther) { Text(stringResource(R.string.repos_discard)) }
                }
            }
            // the name waits in the title while the text needs the room
            if (isNew && !(squeezed && typing)) {
                val taken = refusal?.kind == CommitRefusal.EXISTS
                OutlinedTextField(
                    model.name, model::rename, singleLine = true, readOnly = model.locked,
                    label = { Text(stringResource(R.string.repos_file_name)) },
                    prefix = { if (model.path.isNotEmpty()) Text(model.path + "/") },
                    isError = taken || NewFileName.problem(model.name) != null,
                    supportingText = if (squeezed) null else ({
                        // git has no empty folders
                        val problem = NewFileName.problem(model.name)
                        val clean = NewFileName.clean(model.name)
                        Text(
                            when {
                                problem != null -> stringResource(problem)
                                '/' in clean -> stringResource(R.string.repos_file_in_folder, clean.substringBeforeLast('/') + "/", clean.substringAfterLast('/'))
                                else -> stringResource(R.string.repos_file_folder_hint)
                            },
                        )
                    }),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (squeezed) 0.dp else 4.dp),
                )
            }
            if (finding) {
                val findField: @Composable (Modifier) -> Unit = { modifier ->
                    PillField(find, { find = it }, stringResource(R.string.repos_find_hint), modifier.padding(vertical = 4.dp), onAction = ::findNext)
                }
                val replaceField: @Composable (Modifier) -> Unit = { modifier ->
                    PillField(replace, { replace = it }, stringResource(R.string.repos_replace_hint), modifier.padding(vertical = 4.dp), leading = null, imeAction = ImeAction.Done)
                }
                val moves: @Composable () -> Unit = {
                    IconButton(onClick = ::findNext) { Icon(RepoIcons.Down, stringResource(R.string.repos_next)) }
                    IconButton(onClick = { finding = false }) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_close_find)) }
                }
                val replaces: @Composable () -> Unit = {
                    TextButton(enabled = !readOnly, onClick = {
                        val sel = value.selection
                        if (find.isNotEmpty() && value.text.substring(sel.min, sel.max).equals(find, ignoreCase = true)) {
                            model.change(TextFieldValue(value.text.replaceRange(sel.min, sel.max, replace), TextRange(sel.min + replace.length)))
                        } else findNext()
                    }) { Text(stringResource(R.string.repos_replace)) }
                    TextButton(enabled = !readOnly, onClick = {
                        if (find.isNotEmpty()) model.change(TextFieldValue(value.text.replace(find, replace, ignoreCase = true)))
                    }) { Text(stringResource(R.string.repos_replace_all)) }
                }
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    if (low) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        findField(Modifier.weight(1f))
                        replaceField(Modifier.weight(1f))
                        replaces()
                        moves()
                    } else Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            findField(Modifier.weight(1f))
                            moves()
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            replaceField(Modifier.weight(1f))
                            replaces()
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (theirs != null && showTheirs) {
                val shown = remember(theirs) { mutableStateOf(TextFieldValue(theirs.text)) }
                CodeField(shown.value, { if (it.text == shown.value.text) shown.value = it }, settings, readOnly = true, Modifier.weight(1f)) {}
            } else CodeField(value, model::change, settings, readOnly, Modifier.weight(1f)) { typing = it }
        }
    }

    if (commitSheet) CommitSheet(
        defaultMessage = if (isNew) "Create ${NewFileName.clean(model.name)}" else "Update $fileName",
        ref = model.ref, isBranch = isBranch, startNewBranch = toNewBranch,
        onDismiss = { commitSheet = false },
    ) { message, newBranch ->
        commitSheet = false
        model.commit(message, newBranch)
    }
}

/** state of the text above the text */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Banner(text: String, error: Boolean, actions: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = if (error) colors.errorContainer else colors.secondaryContainer, contentColor = if (error) colors.onErrorContainer else colors.onSecondaryContainer) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides if (error) colors.onErrorContainer else colors.onSecondaryContainer) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(text, style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { actions() }
            }
        }
    }
}

/** follows the code settings */
@Composable
private fun CodeField(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, settings: CodeSettings, readOnly: Boolean, modifier: Modifier, onFocus: (Boolean) -> Unit) {
    val colors = codeColors(settings.theme)
    val style = TextStyle(fontFamily = CodeFont, fontSize = settings.fontSize.sp, lineHeight = (settings.fontSize * 1.45f).sp, color = colors.text)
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
                readOnly = readOnly,
                textStyle = style,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                modifier = Modifier.onFocusChanged { onFocus(it.isFocused) }.padding(8.dp).then(if (settings.wrap) Modifier.fillMaxWidth() else Modifier.widthIn(min = 600.dp)),
            )
        }
    }
}

/** content scrolls, the buttons stay in reach above the keyboard */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormSheet(title: String, onDismiss: () -> Unit, buttons: @Composable RowScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp).imePadding()) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                content()
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically, content = buttons,
            )
        }
    }
}

/** no branch name = commit to [ref], which only works on a branch */
@Composable
fun CommitSheet(
    defaultMessage: String, ref: String, isBranch: Boolean, startNewBranch: Boolean, onDismiss: () -> Unit,
    onCommit: (message: String, newBranch: String?) -> Unit,
) {
    var message by rememberSaveable { mutableStateOf("") }
    var chosen by rememberSaveable { mutableStateOf(startNewBranch) }
    val toNewBranch = chosen || !isBranch
    var branch by rememberSaveable { mutableStateOf("patch-${System.currentTimeMillis() % 10000}") }
    val validBranch = BranchNames.isValid(branch)
    FormSheet(
        stringResource(R.string.repos_commit_changes), onDismiss,
        buttons = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            Button(enabled = !toNewBranch || validBranch, onClick = { onCommit(message.trim().ifEmpty { defaultMessage }, if (toNewBranch) branch else null) }) {
                Icon(TentakoIcons.Commit, null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.repos_commit))
            }
        },
    ) {
        OutlinedTextField(message, { message = it }, label = { Text(stringResource(R.string.repos_commit_message)) }, placeholder = { Text(defaultMessage) }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 6)
        if (isBranch) Column(Modifier.selectableGroup()) {
            listOf(false to stringResource(R.string.repos_commit_to, ref), true to stringResource(R.string.repos_commit_new_branch)).forEach { (option, label) ->
                Row(
                    Modifier.fillMaxWidth().selectable(selected = toNewBranch == option, role = Role.RadioButton) { chosen = option }.heightIn(min = 48.dp).padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = toNewBranch == option, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Text(label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        } else Text(stringResource(R.string.repos_not_a_branch, ref), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (toNewBranch) {
            OutlinedTextField(
                branch, { branch = it.trim() }, singleLine = true, isError = !validBranch,
                label = { Text(stringResource(R.string.repos_branch_name)) },
                supportingText = { Text(stringResource(if (validBranch) R.string.repos_new_branch_hint else R.string.repos_branch_invalid)) },
                leadingIcon = { Icon(RepoIcons.Branch, null) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// "/" in a new file name creates folders, like on github.com
internal object NewFileName {
    fun clean(name: String): String = name.trim().split('/').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("/")

    @androidx.annotation.StringRes
    fun problem(name: String): Int? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        val parts = clean(trimmed).split('/')
        return when {
            trimmed.endsWith("/") -> R.string.repos_file_needs_name
            parts.any { it == "." || it == ".." } -> R.string.repos_file_bad_part
            parts.any { it == ".git" } -> R.string.repos_file_bad_part
            else -> null
        }
    }

    fun valid(name: String) = clean(name).isNotEmpty() && problem(name) == null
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
