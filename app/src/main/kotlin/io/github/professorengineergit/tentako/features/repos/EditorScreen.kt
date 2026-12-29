package io.github.professorengineergit.tentako.features.repos

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import io.github.professorengineergit.tentako.ui.fadingEdges
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import io.github.professorengineergit.tentako.ui.oneLine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.isSystemInDarkTheme
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.isDark
import io.github.professorengineergit.tentako.ui.MarkdownFile
import io.github.professorengineergit.tentako.ui.ProvideAnchors
import io.github.professorengineergit.tentako.ui.PageButtons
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
    ScreenScaffold(title, main, subtitle = "$repo · ${shownRef(ref)}") { padding ->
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
    val chosen by ReposSettings.state.collectAsStateWithLifecycle()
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

    val vertical = rememberScrollState()
    val horizontal = rememberScrollState()
    // counts up when the selection has to come into view
    var reveal by remember { mutableIntStateOf(0) }
    val seeking = if (finding) find else ""
    val matches = remember(value.text, seeking) { CodeText.offsets(value.text, seeking) }
    val current = matches.indexOf(value.selection.min).takeIf { value.selection.length == find.length } ?: -1

    fun select(index: Int, text: String = value.text, offsets: List<Int> = matches) {
        val at = offsets.getOrNull(index)
        model.change(TextFieldValue(text, if (at == null) TextRange(value.selection.min.coerceAtMost(text.length)) else TextRange(at, at + find.length)))
        if (at != null) reveal++
    }
    fun move(forward: Boolean) { if (matches.isNotEmpty()) select(CodeText.nextOffset(matches, value.selection.min, value.selection.max, forward)) }
    fun closeFind() { finding = false; find = "" }

    val colouring = fileName.ifEmpty { NewFileName.clean(model.name) }
    val markdown = remember(fileName, model.name) { CodeText.kindOf(fileName.ifEmpty { NewFileName.clean(model.name) }, null) == CodeText.Kind.MARKDOWN }
    var previewing by rememberSaveable { mutableStateOf(false) }
    val preview = previewing && markdown
    // sentences are read from left to right, not by scrolling sideways
    val settings = if (markdown) chosen.copy(wrap = true) else chosen

    ScreenScaffold(
        // the name alone has room next to all the buttons
        when {
            isNew && squeezed && typing -> NewFileName.clean(model.name).ifEmpty { title }
            !isNew && LocalConfiguration.current.screenWidthDp < 480 -> fileName
            else -> title
        },
        main, subtitle = "${model.repo} · ${shownRef(model.ref)}", pinned = true,
        actions = {
            // a phone has no room for all of them next to the file name
            val narrow = LocalConfiguration.current.screenWidthDp < 480
            // on its side there is no room for tabs, but in the bar
            if (markdown && low) IconButton(onClick = { previewing = !previewing }) {
                if (preview) Icon(Icons.Outlined.Edit, stringResource(R.string.write)) else Icon(RepoIcons.Eye, stringResource(R.string.preview))
            }
            if (!preview && (!narrow || model.history.canUndo || model.history.canRedo)) {
                IconButton(onClick = model::undo, enabled = !readOnly && model.history.canUndo) { Icon(RepoIcons.Undo, stringResource(R.string.repos_undo)) }
                IconButton(onClick = model::redo, enabled = !readOnly && model.history.canRedo) { Icon(RepoIcons.Redo, stringResource(R.string.repos_redo)) }
            }
            if (!preview) IconButton(onClick = { if (finding) closeFind() else finding = true }) { Icon(Icons.Outlined.Search, stringResource(R.string.repos_find_replace)) }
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
                    model.name, { model.rename(it.oneLine()) }, singleLine = true, readOnly = model.locked,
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
            if (markdown && !low) PrimaryTabRow(if (preview) 1 else 0, containerColor = Color.Transparent) {
                Tab(!preview, { previewing = false }, text = { Text(stringResource(R.string.write)) }, unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                Tab(preview, { previewing = true }, text = { Text(stringResource(R.string.preview)) }, unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (finding && !preview) {
                val findField: @Composable (Modifier) -> Unit = { modifier ->
                    PillField(find, { find = it }, stringResource(R.string.repos_find_hint), modifier.padding(vertical = 4.dp), onAction = { move(true) })
                }
                val replaceField: @Composable (Modifier) -> Unit = { modifier ->
                    PillField(replace, { replace = it }, stringResource(R.string.repos_replace_hint), modifier.padding(vertical = 4.dp), leading = null, imeAction = ImeAction.Done)
                }
                val moves: @Composable () -> Unit = {
                    if (find.isNotEmpty()) Text(
                        if (matches.isEmpty()) stringResource(R.string.repos_no_matches) else "${if (current < 0) "–" else "${current + 1}"}/${matches.size}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp),
                    )
                    IconButton(onClick = { move(false) }, enabled = matches.isNotEmpty()) { Icon(RepoIcons.Up, stringResource(R.string.repos_previous)) }
                    IconButton(onClick = { move(true) }, enabled = matches.isNotEmpty()) { Icon(RepoIcons.Down, stringResource(R.string.repos_next)) }
                    IconButton(onClick = ::closeFind) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_close_find)) }
                }
                val replaces: @Composable () -> Unit = {
                    TextButton(enabled = !readOnly && matches.isNotEmpty(), onClick = {
                        val sel = value.selection
                        if (current >= 0) {
                            // on to the next one, as every editor does
                            val text = value.text.replaceRange(sel.min, sel.max, replace)
                            val rest = CodeText.offsets(text, find)
                            val end = sel.min + replace.length
                            select(CodeText.nextOffset(rest, end, end, forward = true), text, rest)
                        } else move(true)
                    }) { Text(stringResource(R.string.repos_replace)) }
                    TextButton(enabled = !readOnly && matches.isNotEmpty(), onClick = {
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
            if (preview) {
                val dark = isDark(LocalSettings.current, isSystemInDarkTheme())
                val dir = if (isNew) model.path else model.path.substringBeforeLast('/', "")
                val text = if (theirs != null && showTheirs) theirs.text else value.text
                val page by produceState<String?>(null, text, dark) { this.value = withContext(Dispatchers.Default) { ReadmeLinks.rewrite(text, model.repo, model.ref, dir, dark) } }
                val scroll = rememberScrollState()
                ProvideAnchors(scroll, Modifier.weight(1f)) {
                    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp)) { page?.let { MarkdownFile(it, repository = null, translate = false) } }
                    // the page ends above the bar already
                    androidx.compose.runtime.CompositionLocalProvider(LocalCoveredEnd provides 0.dp) { PageButtons(scroll) }
                }
            } else if (theirs != null && showTheirs) {
                val shown = remember(theirs) { mutableStateOf(TextFieldValue(theirs.text)) }
                CodeField(shown.value, { if (it.text == shown.value.text) shown.value = it }, settings, readOnly = true, Modifier.weight(1f), rememberScrollState(), rememberScrollState(), name = colouring) {}
            } else {
                CodeField(value, { model.change(CodeKeys.returned(value, it, colouring)) }, settings, readOnly, Modifier.weight(1f), vertical, horizontal, matches, current, find.length, reveal, colouring) { typing = it }
                if (typing && !readOnly && !squeezed && WindowInsets.isImeVisible) CodeKeyBar(value, colouring, model::change)
            }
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

/** what a phone keyboard hides two layers deep, right above it */
@Composable
private fun CodeKeyBar(value: TextFieldValue, name: String, onChange: (TextFieldValue) -> Unit) {
    val scroll = rememberScrollState()
    val colors = MaterialTheme.colorScheme
    val comment = remember(name) { CodeKeys.commentSign(name) }
    val signs = remember(name) { CodeKeys.signs(name) }
    Surface(color = colors.surfaceContainer) {
        Row(Modifier.fillMaxWidth().fadingEdges(scroll).horizontalScroll(scroll).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            @Composable
            fun key(icon: ImageVector, label: Int, change: () -> TextFieldValue) =
                IconButton(onClick = { onChange(change()) }) { Icon(icon, stringResource(label), Modifier.size(20.dp), tint = colors.onSurfaceVariant) }
            key(RepoIcons.Indent, R.string.repos_key_indent) { CodeKeys.indent(value, name) }
            key(RepoIcons.Outdent, R.string.repos_key_outdent) { CodeKeys.outdent(value, name) }
            if (comment != null) key(RepoIcons.Comment, R.string.repos_key_comment) { CodeKeys.comment(value, comment) }
            key(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, R.string.repos_key_left) { CodeKeys.move(value, -1) }
            key(Icons.AutoMirrored.Outlined.KeyboardArrowRight, R.string.repos_key_right) { CodeKeys.move(value, 1) }
            signs.forEach { sign ->
                Box(Modifier.size(width = 40.dp, height = 48.dp).clip(CircleShape).clickable(role = Role.Button) { onChange(CodeKeys.type(value, sign)) }, contentAlignment = Alignment.Center) {
                    Text(sign, style = MaterialTheme.typography.titleMedium, fontFamily = CodeFont, color = colors.onSurface)
                }
            }
        }
    }
}

private const val MAX_MARKS = 400

/** follows the code settings */
@Composable
private fun CodeField(
    value: TextFieldValue, onChange: (TextFieldValue) -> Unit, settings: CodeSettings, readOnly: Boolean, modifier: Modifier, vertical: ScrollState, horizontal: ScrollState,
    /** found places, all [length] long */
    matches: List<Int> = emptyList(), current: Int = -1, length: Int = 0,
    /** another number brings the selection into view */
    reveal: Int = 0,
    /** the file, says which language it is */
    name: String = "", onFocus: (Boolean) -> Unit,
) {
    val colors = codeColors(settings.theme)
    val style = TextStyle(fontFamily = CodeFont, fontSize = settings.fontSize.sp, lineHeight = (settings.fontSize * 1.45f).sp, color = colors.text)
    val layout = remember { mutableStateOf<TextLayoutResult?>(null) }
    var focused by remember { mutableStateOf(false) }
    val edge = with(LocalDensity.current) { 8.dp.roundToPx() }
    // not for one that was asked for before the text was away
    val first = remember { reveal }
    LaunchedEffect(reveal) {
        if (reveal == first) return@LaunchedEffect
        val at = value.selection
        val laid = snapshotFlow { layout.value }.filterNotNull().first { it.layoutInput.text.length == value.text.length }
        if (at.max > value.text.length) return@LaunchedEffect
        val start = laid.getCursorRect(at.min)
        val end = laid.getCursorRect(at.max)
        launch { CodeText.sideways(horizontal.value, horizontal.viewportSize, 0, start.left.toInt() + edge, end.left.toInt() + edge)?.let { horizontal.animateScrollTo(it) } }
        CodeText.sideways(vertical.value, vertical.viewportSize, 0, start.top.toInt() + edge, end.bottom.toInt() + edge)?.let { vertical.animateScrollTo(it) }
    }
    val language = remember(name) { Highlighter.languageFor(name) }
    val coloured by produceState(CodeText.Coloured("", emptyList()), value.text, language) {
        val text = value.text
        this.value = if (language == null || text.length > CodeText.EDIT_HIGHLIGHT_LIMIT) CodeText.Coloured("", emptyList())
        else withContext(Dispatchers.Default) { CodeText.Coloured(text, runCatching { Highlighter.tokenize(text, language) }.getOrDefault(emptyList())) }
    }
    val marked = remember(matches, current, length, colors, coloured) {
        if (matches.isEmpty() && coloured.tokens.isEmpty()) VisualTransformation.None else VisualTransformation { text ->
            val syntax = coloured.on(text.text).map { AnnotatedString.Range(colors.of(it.type), it.start, it.end) }
            // a single letter is found thousands of times, those around the current one will do
            val from = (current - MAX_MARKS / 2).coerceIn(0, (matches.size - MAX_MARKS).coerceAtLeast(0))
            val spans = (from until minOf(matches.size, from + MAX_MARKS)).mapNotNull { i ->
                val at = matches[i]
                // the text may be a letter ahead of what was found in it
                if (at + length > text.length) null else AnnotatedString.Range(SpanStyle(background = if (i == current) colors.current else colors.match), at, at + length)
            }
            TransformedText(AnnotatedString(text.text, syntax + spans), OffsetMapping.Identity)
        }
    }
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
                visualTransformation = marked,
                onTextLayout = { layout.value = it },
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                // the margin is part of the field, outside of it the text jumps by it when the field gets the focus
                decorationBox = { field ->
                    Box(
                        Modifier.drawBehind {
                            val laid = layout.value
                            if (focused && value.selection.collapsed && laid != null && value.selection.start <= laid.layoutInput.text.length) {
                                val line = laid.getLineForOffset(value.selection.start)
                                drawRect(colors.text.copy(alpha = 0.06f), Offset(0f, laid.getLineTop(line) + 8.dp.toPx()), Size(size.width, laid.getLineBottom(line) - laid.getLineTop(line)))
                            }
                        }.padding(8.dp),
                    ) { field() }
                },
                modifier = Modifier.onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }.then(if (settings.wrap) Modifier.fillMaxWidth() else Modifier.widthIn(min = 600.dp)),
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
        } else Text(stringResource(R.string.repos_not_a_branch, shownRef(ref)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (toNewBranch) {
            OutlinedTextField(
                branch, { branch = it.oneLine().trim() }, singleLine = true, isError = !validBranch,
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
