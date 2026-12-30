package io.github.professorengineergit.tentako.features.repos

import androidx.compose.ui.text.AnnotatedString
import io.github.professorengineergit.tentako.ui.threadTitle
import io.github.professorengineergit.tentako.ui.oneLine
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import android.content.ClipData
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.ripple
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.ui.LabelChip
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.stateIcon
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject

/** which view was open last, per project */
private object LastView {
    private val prefs by lazy { AppGraph.context.getSharedPreferences("projects", Context.MODE_PRIVATE) }
    fun get(project: String): Pair<String, String>? = prefs.getString(project, null)?.split('\n', limit = 2)?.let { it[0] to it.getOrElse(1) { "" } }
    fun set(project: String, view: ProjectView) = prefs.edit().putString(project, "${view.id}\n${view.filter}").apply()
}

/** the views of the project as tabs, each as a table or a board */
@Composable
fun ProjectScreen(id: String, main: MainViewModel) {
    val before = remember(id) { LastView.get(id) }
    var viewId by rememberSaveable(id) { mutableStateOf(before?.first) }
    var filter by rememberSaveable(id) { mutableStateOf(before?.second.orEmpty()) }
    val model: LoadModel<ProjectTable> = viewModel(key = "repos:project:$id:$filter") { LoadModel { ProjectTables.load(id, filter) } }
    val state by model.state.collectAsStateWithLifecycle()
    val waiting by AppGraph.outbox.state.collectAsStateWithLifecycle()
    val sent by Freshness.recent.collectAsStateWithLifecycle()
    val loaded = state.loaded
    val table = remember(loaded, waiting, sent) { loaded?.let { ProjectTables.withEdits(it.value, waiting, sent, it.fetchedAt) } }
    // the tabs stay while another one loads
    var views by remember(id) { mutableStateOf<List<ProjectView>>(emptyList()) }
    var name by rememberSaveable(id) { mutableStateOf<String?>(null) }
    LaunchedEffect(table) {
        table ?: return@LaunchedEffect
        views = table.views
        name = table.title
        // first visit, or the view is gone or was given another filter on github.com
        val now = table.views.firstOrNull { it.id == viewId } ?: table.views.firstOrNull() ?: return@LaunchedEffect
        viewId = now.id
        filter = now.filter
    }
    var shown by rememberSaveable(id, viewId) { mutableStateOf<ViewLayout?>(null) }
    var editing by remember { mutableStateOf<Pair<String, String>?>(null) }
    var draft by remember { mutableStateOf<ProjectRow?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val view = views.firstOrNull { it.id == viewId }
    val layout = shown ?: if (view?.layout == ViewLayout.BOARD) ViewLayout.BOARD else ViewLayout.TABLE

    fun open(row: ProjectRow) {
        if (row.repository != null && row.number != null) main.navigate(Route.Thread(row.repository, row.number, row.title))
        else if (row.kind == RowKind.DRAFT) draft = row
    }

    ScreenScaffold(
        name ?: stringResource(R.string.repos_projects), main,
        actions = {
            if (table != null) {
                val other = if (layout == ViewLayout.BOARD) ViewLayout.TABLE else ViewLayout.BOARD
                if (other == ViewLayout.TABLE || table.boardField(view) != null) IconButton(onClick = { shown = other }) {
                    if (other == ViewLayout.BOARD) Icon(ProjectIcons.Board, stringResource(R.string.projects_as_board)) else Icon(ProjectIcons.Table, stringResource(R.string.projects_as_table))
                }
                if (table.url.isNotEmpty()) IconButton(onClick = { main.webLink = table.url }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }
            }
        },
        floatingActionButton = {
            if (table?.canEdit == true) FloatingActionButton(onClick = { adding = true }) { Icon(RepoIcons.Plus, stringResource(R.string.projects_add_draft)) }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().underBars(padding)) {
            if (views.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(views, key = { it.id }) { v ->
                    FilterChip(selected = v.id == viewId, label = { Text(v.name, maxLines = 1) }, onClick = { viewId = v.id; filter = v.filter; LastView.set(id, v) })
                }
            }
            Loadable(model, Modifier.weight(1f)) { fresh ->
                val t = table ?: fresh
                val note = when {
                    t.unfiltered -> stringResource(R.string.projects_unfiltered, view?.filter.orEmpty())
                    t.next != null -> stringResource(R.string.projects_part, t.rows.size, t.total)
                    else -> null
                }
                if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                val field = t.boardField(view)
                when {
                    t.rows.isEmpty() -> Text(stringResource(R.string.projects_empty), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    layout == ViewLayout.BOARD && field != null -> Board(t, field, ::open) { row, option ->
                        ProjectTables.set(t, row, field, option?.let { ProjectTables.value(field, it) })
                        if (AppGraph.session.demo) model.load(true)
                    }
                    else -> Table(t, view, ::open) { row, f -> editing = row.id to f.id }
                }
            }
        }
    }

    val row = table?.rows?.firstOrNull { it.id == editing?.first }
    val field = table?.field(editing?.second)
    if (table != null && row != null && field != null) CellSheet(row, field, { editing = null }) { value ->
        editing = null
        ProjectTables.set(table, row, field, value)
        if (AppGraph.session.demo) model.load(true)
    }
    val target = table
    if (target != null && (adding || draft != null)) DraftSheet(draft, target.canEdit, { adding = false; draft = null }) { title, text ->
        ProjectTables.saveDraft(target, draft, title, text)
        adding = false
        draft = null
        if (AppGraph.session.demo) model.load(true)
    }
}

// table

private fun width(kind: FieldKind): Dp = when (kind) {
    FieldKind.NUMBER -> 88.dp
    FieldKind.DATE, FieldKind.MILESTONE, FieldKind.ITERATION, FieldKind.ASSIGNEES, FieldKind.REVIEWERS -> 132.dp
    FieldKind.SINGLE_SELECT -> 148.dp
    else -> 184.dp
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Table(table: ProjectTable, view: ProjectView?, onOpen: (ProjectRow) -> Unit, onEdit: (ProjectRow, ProjectField) -> Unit) {
    var own by rememberSaveable(view?.id) { mutableStateOf<String?>(null) }
    var descending by rememberSaveable(view?.id) { mutableStateOf(false) }
    val sort = own?.let { ProjectSort(it, descending) } ?: view?.sort
    val columns = remember(table, view) { table.columns(view) }
    val by = table.field(view?.groupBy)
    val groups = remember(table, sort, by) { ProjectTables.grouped(ProjectTables.sorted(table, sort), by) }
    val title = table.fields.firstOrNull { it.kind == FieldKind.TITLE }
    val side = rememberScrollState()
    val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.5f)

    // up, down, back to the order of the view
    fun tapped(field: ProjectField) {
        when {
            sort?.field != field.id -> { own = field.id; descending = false }
            !sort.descending -> { own = field.id; descending = true }
            else -> own = null
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val first = if (maxWidth < 600.dp) (maxWidth * 0.48f) else 320.dp
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listEnd(96.dp)) {
            stickyHeader(key = "head") {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        HeadCell(title?.name ?: stringResource(R.string.projects_title), sort?.takeIf { it.field == title?.id }, Modifier.width(first)) { title?.let(::tapped) }
                        VerticalDivider(Modifier.fillMaxHeight())
                        Row(Modifier.weight(1f).horizontalScroll(side)) {
                            columns.forEach { f -> HeadCell(f.name, sort?.takeIf { it.field == f.id }, Modifier.width(width(f.kind) * scale)) { tapped(f) } }
                        }
                    }
                }
            }
            groups.forEachIndexed { g, (value, rows) ->
                if (by != null) item(key = "group:$g") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 20.dp, bottom = 8.dp).semantics { heading() }, verticalAlignment = Alignment.CenterVertically) {
                        Text(value?.let { readable(by, it) } ?: stringResource(R.string.projects_no_value, by.name), style = MaterialTheme.typography.titleSmall)
                        Text(rows.size.toString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                items(rows, key = { "$g:${it.id}" }) { row ->
                    Column(Modifier.animateItem()) { TableRow(table, row, columns, first, scale, side, onOpen, onEdit) }
                }
            }
        }
    }
}

@Composable
private fun HeadCell(name: String, sort: ProjectSort?, modifier: Modifier, onClick: () -> Unit) {
    val how = sort?.let { stringResource(if (it.descending) R.string.projects_sorted_down else R.string.projects_sorted_up) }
    Row(modifier.clickable(onClickLabel = stringResource(R.string.projects_sort), onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            color = if (sort != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (sort != null) Icon(if (sort.descending) RepoIcons.Down else RepoIcons.Up, how, Modifier.padding(start = 4.dp).size(16.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun TableRow(
    table: ProjectTable, row: ProjectRow, columns: List<ProjectField>, first: Dp, scale: Float, side: ScrollState,
    onOpen: (ProjectRow) -> Unit, onEdit: (ProjectRow, ProjectField) -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Row(
            Modifier.width(first).fillMaxHeight().clickable(enabled = row.kind != RowKind.HIDDEN) { onOpen(row) }.heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowIcon(row)
            Column(Modifier.padding(start = 10.dp)) {
                Text(if (row.kind == RowKind.HIDDEN) AnnotatedString(stringResource(R.string.projects_hidden)) else threadTitle(row.title), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                row.number?.let { Text("#$it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        VerticalDivider(Modifier.fillMaxHeight())
        Row(Modifier.weight(1f).horizontalScroll(side)) {
            columns.forEach { f ->
                val cell = row.cells[f.id]
                val can = table.canEdit && f.kind.editable
                val label = stringResource(R.string.projects_change, f.name)
                Box(
                    Modifier.width(width(f.kind) * scale).fillMaxHeight()
                        .then(if (can) Modifier.clickable(onClickLabel = label) { onEdit(row, f) } else Modifier)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) { if (cell != null) CellView(f, cell) }
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

@Composable
private fun RowIcon(row: ProjectRow) {
    val (icon, tint) = when (row.kind) {
        RowKind.DRAFT -> RepoIcons.File to MaterialTheme.colorScheme.onSurfaceVariant
        RowKind.HIDDEN -> RepoIcons.Lock to MaterialTheme.colorScheme.onSurfaceVariant
        else -> stateIcon(row.state, row.kind == RowKind.PULL_REQUEST) to LocalStateColors.current.of(row.state, row.kind == RowKind.PULL_REQUEST)
    }
    Icon(icon, if (row.kind == RowKind.DRAFT) stringResource(R.string.repos_projects_draft) else null, Modifier.size(18.dp), tint = tint)
}

@Composable
private fun CellView(field: ProjectField, cell: Cell) {
    val color = field.options.firstOrNull { it.id == cell.pick }?.color
    when {
        color != null -> LabelChip(cell.text, color)
        cell.labels.isNotEmpty() -> FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), maxLines = 2) {
            cell.labels.forEach { LabelChip(it.name, it.color) }
        }
        else -> Text(readable(field, cell), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun readable(field: ProjectField, cell: Cell): String = if (field.kind == FieldKind.DATE) dateText(cell.text) else cell.text

private fun dateText(iso: String): String = runCatching { LocalDate.parse(iso.trim()).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) }.getOrDefault(iso)

// board

/** hold a card and drag it to another column. Dropped where it came from, it offers the columns as a menu */
@Composable
private fun Board(table: ProjectTable, field: ProjectField, onOpen: (ProjectRow) -> Unit, onMove: (ProjectRow, String?) -> Unit) {
    val none = stringResource(R.string.projects_no_value, field.name)
    val columns = field.options + FieldOption("", none)
    val byColumn = remember(table, field) { table.rows.groupBy { it.cells[field.id]?.pick.orEmpty() } }
    val list = rememberLazyListState()
    var bounds by remember { mutableStateOf(0f to 0f) }
    // -1 to 1 while a card is held near an edge
    var pull by remember { mutableFloatStateOf(0f) }
    var dragged by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pull != 0f) { while (pull != 0f) { list.scrollBy(pull * 28f); delay(16) } }
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // the next column always peeks in
        val width = (maxWidth * 0.82f).coerceAtMost(320.dp)
        LazyRow(
            Modifier.fillMaxSize().onGloballyPositioned { c -> bounds = c.boundsInRoot().let { it.left to it.right } }, list,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(columns, key = { it.id }) { column ->
                val rows = byColumn[column.id].orEmpty()
                var over by remember { mutableStateOf(false) }
                var menu by remember { mutableStateOf<String?>(null) }
                val current by rememberUpdatedState(table)
                val move by rememberUpdatedState(onMove)
                val target = remember(column.id) {
                    object : DragAndDropTarget {
                        override fun onDrop(event: DragAndDropEvent): Boolean {
                            val id = event.toAndroidDragEvent().localState as? String
                            val row = current.rows.firstOrNull { it.id == id } ?: return false
                            if (row.cells[field.id]?.pick.orEmpty() == column.id) menu = row.id else move(row, column.id.ifEmpty { null })
                            return true
                        }
                        override fun onEntered(event: DragAndDropEvent) { over = true }
                        override fun onExited(event: DragAndDropEvent) { over = false }
                        override fun onMoved(event: DragAndDropEvent) {
                            val x = event.toAndroidDragEvent().x
                            val edge = with(density) { 56.dp.toPx() }
                            pull = when {
                                x < bounds.first + edge -> -1f
                                x > bounds.second - edge -> 1f
                                else -> 0f
                            }
                        }
                        override fun onEnded(event: DragAndDropEvent) { over = false; pull = 0f; dragged = null }
                    }
                }
                Column(
                    Modifier.width(width).fillMaxHeight()
                        .dragAndDropTarget({ it.toAndroidDragEvent().localState is String }, target)
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (over) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow).padding(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp).semantics { heading() }) {
                        column.color?.let { Box(Modifier.padding(end = 8.dp).size(10.dp).border(2.dp, Color(0xFF000000 or it.toLong(16)), androidx.compose.foundation.shape.CircleShape)) }
                        Text(column.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("${rows.size}${if (table.next != null) "+" else ""}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = listEnd(88.dp)) {
                        items(rows, key = { it.id }) { row ->
                            Box(Modifier.animateItem()) {
                                BoardCard(row, table.canEdit, row.id == dragged, onOpen, { menu = row.id }) { dragged = row.id }
                                DropdownMenu(expanded = menu == row.id, onDismissRequest = { menu = null }) {
                                    Text(stringResource(R.string.repos_projects_move), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                                    columns.filter { it.id != column.id }.forEach { to ->
                                        DropdownMenuItem(text = { Text(to.name) }, onClick = { menu = null; onMove(row, to.id.ifEmpty { null }) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** a tap opens, holding starts the drag. One detector for both, two would take the finger from each other */
@Suppress("DEPRECATION")
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BoardCard(row: ProjectRow, canMove: Boolean, held: Boolean, onOpen: (ProjectRow) -> Unit, onMenu: () -> Unit, onDrag: () -> Unit) {
    val moveLabel = stringResource(R.string.repos_projects_move)
    val press = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val open by rememberUpdatedState(onOpen)
    val drag by rememberUpdatedState(onDrag)
    val shown = row.kind != RowKind.HIDDEN
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().alpha(if (held) 0.4f else 1f)
            .then(
                if (!canMove) Modifier.clickable(enabled = shown) { onOpen(row) } else Modifier
                    .dragAndDropSource(block = {
                        detectTapGestures(
                            onPress = { at ->
                                val down = PressInteraction.Press(at)
                                press.emit(down)
                                press.emit(if (tryAwaitRelease()) PressInteraction.Release(down) else PressInteraction.Cancel(down))
                            },
                            onLongPress = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                drag()
                                startTransfer(DragAndDropTransferData(ClipData.newPlainText("", row.title), localState = row.id))
                            },
                            onTap = { if (shown) open(row) },
                        )
                    })
                    // without dragging, for screen readers and switches
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        if (shown) onClick { onOpen(row); true }
                        customActions = listOf(CustomAccessibilityAction(moveLabel) { onMenu(); true })
                    },
            )
            .clip(RoundedCornerShape(14.dp)).indication(press, ripple()),
    ) {
        Row(Modifier.padding(12.dp)) {
            Box(Modifier.padding(top = 1.dp)) { RowIcon(row) }
            Column(Modifier.padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (row.kind == RowKind.HIDDEN) AnnotatedString(stringResource(R.string.projects_hidden)) else threadTitle(row.title), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val where = if (row.repository != null) "${row.repository} #${row.number}" else if (row.kind == RowKind.DRAFT) stringResource(R.string.repos_projects_draft) else null
                if (where != null) Text(where, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                val labels = row.cells.values.flatMap { it.labels }
                if (labels.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { labels.take(4).forEach { LabelChip(it.name, it.color) } }
            }
        }
    }
}

// sheets

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CellSheet(row: ProjectRow, field: ProjectField, onDismiss: () -> Unit, onValue: (JsonObject?) -> Unit) {
    val cell = row.cells[field.id]
    if (field.kind == FieldKind.DATE) {
        val start = runCatching { LocalDate.parse(cell?.text) }.getOrNull()
        val picker = rememberDatePickerState(initialSelectedDateMillis = start?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli())
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                    val day = Instant.ofEpochMilli(picker.selectedDateMillis!!).atZone(ZoneOffset.UTC).toLocalDate()
                    onValue(ProjectTables.value(field, day.toString()))
                }) { Text(stringResource(R.string.projects_save)) }
            },
            dismissButton = {
                Row {
                    if (cell != null) TextButton(onClick = { onValue(null) }) { Text(stringResource(R.string.projects_remove)) }
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                }
            },
        ) { DatePicker(picker, Modifier.verticalScroll(rememberScrollState())) }
        return
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text(field.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp).semantics { heading() })
            Text(threadTitle(row.title), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
            if (field.kind == FieldKind.SINGLE_SELECT || field.kind == FieldKind.ITERATION) {
                (field.options.map { it } + FieldOption("", stringResource(R.string.projects_no_value, field.name))).forEach { o ->
                    val on = cell?.pick.orEmpty() == o.id
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.RadioButton) { if (on) onDismiss() else onValue(if (o.id.isEmpty()) null else ProjectTables.value(field, o.id)) }
                            .heightIn(min = 56.dp).padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(on, null)
                        Column(Modifier.padding(start = 16.dp)) {
                            if (o.color != null) LabelChip(o.name, o.color) else Text(o.name, style = MaterialTheme.typography.bodyLarge)
                            o.detail?.let { d -> Text(d.split(" – ").joinToString(" – ") { dateText(it) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            } else {
                var typed by rememberSaveable(row.id, field.id) { mutableStateOf(cell?.text.orEmpty()) }
                val number = field.kind == FieldKind.NUMBER
                val wrong = number && typed.isNotBlank() && ProjectTables.number(typed) == null
                OutlinedTextField(
                    typed, { typed = it }, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), singleLine = number, isError = wrong,
                    supportingText = if (wrong) ({ Text(stringResource(R.string.projects_not_a_number)) }) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text),
                )
                Row(Modifier.align(Alignment.End).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                    Button(enabled = !wrong && typed.trim() != cell?.text.orEmpty(), onClick = { onValue(if (typed.isBlank()) null else ProjectTables.value(field, typed.trim())) }) { Text(stringResource(R.string.projects_save)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DraftSheet(row: ProjectRow?, canEdit: Boolean, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var title by rememberSaveable(row?.id) { mutableStateOf(row?.title.orEmpty()) }
    var text by rememberSaveable(row?.id) { mutableStateOf(row?.body.orEmpty()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(if (row == null) R.string.projects_add_draft else R.string.repos_projects_draft), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            OutlinedTextField(title, { title = it.oneLine() }, Modifier.fillMaxWidth(), readOnly = !canEdit, label = { Text(stringResource(R.string.projects_title)) })
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), readOnly = !canEdit, minLines = 4, label = { Text(stringResource(R.string.projects_text)) })
            if (canEdit) Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                Button(enabled = title.isNotBlank() && (title != row?.title || text != row.body), onClick = { onSave(title.trim(), text) }) { Text(stringResource(R.string.projects_save)) }
            } else Spacer(Modifier.height(8.dp))
        }
    }
}
