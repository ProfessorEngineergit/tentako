package io.github.professorengineergit.tentako.features.actions

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.LinesBar
import io.github.professorengineergit.tentako.features.repos.shareText
import io.github.professorengineergit.tentako.features.repos.copyText
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.runtime.rememberCoroutineScope
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.features.repos.ProblemLine
import io.github.professorengineergit.tentako.features.repos.ProblemState
import io.github.professorengineergit.tentako.ui.TentakoLoader
import io.github.professorengineergit.tentako.ui.RefreshBox
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import io.github.professorengineergit.tentako.ui.CodeFont
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.PillField
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.StaleBanner
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

/** characters. an intent holds one megabyte in all, two bytes each, and other apps' calls count too */
private const val SHARE_LIMIT = 100_000

/** chars, unwrapped view */
private const val MAX_COLUMNS = 1_500

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LogScreen(repository: String, jobId: Long, step: Int?, main: MainViewModel) {
    val model: LogViewModel = viewModel(key = "actions-log:$repository:$jobId") { LogViewModel(repository, jobId) }
    val state by model.state.collectAsStateWithLifecycle()
    val found by model.matches.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val settings by ActionsSettingsStore.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val job = state.job?.value
    val webUrl = job?.webUrl?.takeIf { it.isNotEmpty() } ?: "${Hosts.web}/$repository/actions"
    var menu by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var match by rememberSaveable { mutableIntStateOf(0) }
    var searchedFor by rememberSaveable { mutableStateOf("") }
    // only a tap on search brings the keyboard, turning the phone does not
    var focusSearch by remember { mutableStateOf(false) }
    var openSections by rememberSaveable { mutableStateOf<Set<Int>?>(null) }
    var openGroups by rememberSaveable { mutableStateOf(setOf<Int>()) }
    var target by remember { mutableStateOf<Int?>(null) }
    var targetSection by remember { mutableStateOf<Int?>(null) }
    // brought to its step or to the error, later the place is the reader's
    var arrived by rememberSaveable { mutableStateOf(false) }
    // numbers of the first line picked and of the last one tapped
    var pickedFrom by rememberSaveable { mutableStateOf<Int?>(null) }
    var pickedTo by rememberSaveable { mutableStateOf<Int?>(null) }
    val log = state.log
    if (log != null && openSections == null) openSections = LogRows.initiallyOpen(log)

    val places = state.places
    val matches = found.lines
    val rows = remember(log, openSections, openGroups) { if (log == null) emptyList() else LogRows.visible(log, openSections.orEmpty(), openGroups) }
    val list = rememberLazyListState()

    /** expands what hides the line, then scrolls once rows exist */
    fun reveal(line: Int) {
        val place = places[line] ?: return
        openSections = openSections.orEmpty() + place.section
        place.group?.let { openGroups = openGroups + it }
        target = line
    }
    LaunchedEffect(target, rows) {
        val line = target ?: return@LaunchedEffect
        val index = LogRows.indexOf(rows, line)
        if (index >= 0) {
            list.animateScrollToItem((index - 3).coerceAtLeast(0))
            target = null
        }
    }
    LaunchedEffect(targetSection, rows) {
        val index = LogRows.indexOfSection(rows, targetSection ?: return@LaunchedEffect)
        if (index >= 0) list.scrollToItem(index)
        targetSection = null
    }
    LaunchedEffect(log) {
        if (log == null || arrived) return@LaunchedEffect
        arrived = true
        val section = step?.let { LogRows.sectionOf(log, it) }
        if (section != null) {
            openSections = openSections.orEmpty() + section
            targetSection = section
        } else if (step == null && job?.state?.isFailure == true) state.firstError?.let(::reveal)
    }
    val from = pickedFrom
    val to = pickedTo
    val picked = remember(rows, from, to) { if (from == null || to == null) emptyList() else LogRows.picked(rows, from, to) }
    fun unpick() {
        pickedFrom = null
        pickedTo = null
    }
    /** [use] gets the picked lines, as much of them as another app takes */
    fun take(use: (String) -> Unit) {
        val text = picked.joinToString("\n") { it.text }
        if (text.length > SHARE_LIMIT) Snacks.show(Snack(R.string.actions_share_cut))
        use(text.takeLast(SHARE_LIMIT))
        unpick()
    }
    BackHandler(enabled = picked.isNotEmpty()) { unpick() }
    // the bar keeps its number while it slides away
    var count by remember { mutableIntStateOf(0) }
    if (picked.isNotEmpty()) count = picked.size
    LaunchedEffect(query) { model.search(query) }
    LaunchedEffect(found) {
        if (found.query != query || found.query == searchedFor) return@LaunchedEffect
        searchedFor = found.query
        match = 0
        matches.firstOrNull()?.let(::reveal)
    }
    WhileActive(state.running, settings.autoRefreshSeconds) { model.load(refresh = true, quiet = true) }

    ScreenScaffold(
        title = job?.name ?: stringResource(R.string.actions_log_title),
        subtitle = repository,
        main = main,
        bottomBar = {
            AnimatedVisibility(picked.isNotEmpty(), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                LinesBar(pluralStringResource(R.plurals.selected_count, count, count), stringResource(R.string.actions_select_hint), onCancel = ::unpick) {
                    IconButton(onClick = { take { copyText(context, "log", it) } }) { Icon(TentakoIcons.Copy, stringResource(R.string.repos_copy)) }
                    IconButton(onClick = { take { shareText(context, it) } }) { Icon(TentakoIcons.Share, stringResource(R.string.share)) }
                }
            }
        },
        actions = {
            if (log != null) {
                IconButton(onClick = { searching = !searching; focusSearch = searching; if (!searching) query = "" }) {
                    if (searching) Icon(Icons.Filled.Close, stringResource(R.string.actions_search_close))
                    else Icon(Icons.Filled.Search, stringResource(R.string.actions_search_log))
                }
                state.firstError?.let { line ->
                    IconButton(onClick = { reveal(line) }) { Icon(ActionsIcons.ErrorJump, stringResource(R.string.actions_first_error)) }
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (settings.wrapLines) R.string.actions_wrap_off else R.string.actions_wrap_on)) },
                        leadingIcon = { Icon(ActionsIcons.Wrap, null) },
                        onClick = { menu = false; ActionsSettingsStore.update { it.copy(wrapLines = !it.wrapLines) } },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(if (settings.timestamps) R.string.actions_timestamps_off else R.string.actions_timestamps_on)) },
                        leadingIcon = { Icon(ActionsIcons.Clock, null) },
                        onClick = { menu = false; ActionsSettingsStore.update { it.copy(timestamps = !it.timestamps) } },
                    )
                    DropdownMenuItem(text = { Text(stringResource(R.string.actions_font_bigger)) }, onClick = {
                        ActionsSettingsStore.update { s -> s.copy(logFontSize = ActionsSettings.FONT_SIZES.firstOrNull { it > s.logFontSize } ?: s.logFontSize) }
                    })
                    DropdownMenuItem(text = { Text(stringResource(R.string.actions_font_smaller)) }, onClick = {
                        ActionsSettingsStore.update { s -> s.copy(logFontSize = ActionsSettings.FONT_SIZES.lastOrNull { it < s.logFontSize } ?: s.logFontSize) }
                    })
                    if (log != null) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.actions_expand_all)) }, onClick = {
                            menu = false
                            openSections = log.sections.map { it.id }.toSet()
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.actions_collapse_all)) }, onClick = {
                            menu = false
                            openSections = emptySet()
                            openGroups = emptySet()
                        })
                    }
                    if (log != null) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.actions_share_log)) }, onClick = {
                            menu = false
                            scope.launch {
                                val (text, cut) = model.shareText(SHARE_LIMIT) ?: return@launch
                                if (cut) Snacks.show(Snack(R.string.actions_share_cut))
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_SUBJECT, job?.name.orEmpty()).putExtra(Intent.EXTRA_TEXT, text)
                                runCatching { context.startActivity(Intent.createChooser(send, null)) }
                            }
                        })
                    }
                    DropdownMenuItem(text = { Text(stringResource(R.string.open_in_web)) }, onClick = { menu = false; main.webLink = webUrl })
                    DropdownMenuItem(text = { Text(stringResource(R.string.actions_settings)) }, onClick = {
                        menu = false
                        main.navigate(io.github.professorengineergit.tentako.ui.Route.Screen(ActionsFeature.id, listOf(ActionsLinks.SETTINGS)))
                    })
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().underBars(padding)) {
            StaleBanner(state.job?.stale, state.job?.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if (searching && log != null) {
                SearchBar(
                    query = query, onQuery = { query = it }, focused = focusSearch,
                    count = matches.size.takeIf { found.query == query }, current = if (matches.isEmpty()) 0 else match.coerceAtMost(matches.size - 1) + 1,
                    onPrevious = {
                        if (matches.isNotEmpty()) { match = (match - 1 + matches.size) % matches.size; reveal(matches[match]) }
                    },
                    onNext = {
                        if (matches.isNotEmpty()) { match = (match + 1) % matches.size; reveal(matches[match]) }
                    },
                )
            }
            state.problem?.takeIf { log != null }?.let { p -> ProblemLine(p) { model.load(refresh = true) } }
            if (state.truncated) {
                Notice(stringResource(R.string.actions_log_cut, settings.maxLogMegabytes), stringResource(R.string.open_in_web)) { main.webLink = webUrl }
            }
            RefreshBox(isRefreshing = state.loading && (log != null || state.running), onRefresh = { model.load(refresh = true) }, modifier = Modifier.fillMaxSize()) {
                when {
                    state.running -> EmptyState(
                        ActionsIcons.InProgress, stringResource(R.string.actions_log_running), stringResource(R.string.actions_log_running_text),
                        stringResource(R.string.open_in_web),
                    ) { main.webLink = webUrl }
                    log == null && state.problem != null -> ProblemState(state.problem!!, { main.webLink = webUrl }) { model.load(refresh = true) }
                    log == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                    log.lineCount == 0 -> EmptyState(ActionsIcons.Workflow, stringResource(R.string.actions_log_empty))
                    else -> LogList(
                        rows = rows, list = list, settings = settings, query = found.query,
                        currentMatch = matches.getOrNull(match),
                        picked = if (picked.isEmpty()) IntRange.EMPTY else picked.first().number..picked.last().number,
                        // like in a diff: another line extends, the only one once more lets go
                        onPick = { line ->
                            if (picked.isEmpty()) pickedFrom = line
                            if (picked.singleOrNull()?.number == line) unpick() else pickedTo = line
                        },
                        onToggleSection = { id -> openSections = openSections.orEmpty().let { if (id in it) it - id else it + id } },
                        onToggleGroup = { id -> openGroups = if (id in openGroups) openGroups - id else openGroups + id },
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, focused: Boolean, count: Int?, current: Int, onPrevious: () -> Unit, onNext: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (focused) focus.requestFocus() }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        PillField(
            query, onQuery, stringResource(R.string.actions_search_log),
            trailingIcon = if (query.isBlank() || count == null) null else { {
                Text(stringResource(R.string.actions_search_count, current, count), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp))
            } },
            modifier = Modifier.weight(1f).focusRequester(focus),
        )
        IconButton(onClick = onPrevious, enabled = count != null && count > 0) { Icon(Icons.Filled.KeyboardArrowUp, stringResource(R.string.actions_search_previous)) }
        IconButton(onClick = onNext, enabled = count != null && count > 0) { Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.actions_search_next)) }
    }
}

@Composable
private fun Notice(text: String, action: String, onAction: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LogList(
    rows: List<LogRow>,
    list: androidx.compose.foundation.lazy.LazyListState,
    settings: ActionsSettings,
    query: String,
    currentMatch: Int?,
    /** line numbers */
    picked: IntRange,
    onPick: (Int) -> Unit,
    onToggleSection: (Int) -> Unit,
    onToggleGroup: (Int) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val pickColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    val palette = logPalette()
    val style = TextStyle(fontFamily = CodeFont, fontSize = settings.logFontSize.sp, lineHeight = (settings.logFontSize * 1.45f).sp)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val charWidth = remember(style) { with(density) { measurer.measure("0000000000", style).size.width.toDp() / 10 } }
    val gutterChars = remember(rows) { (rows.maxOfOrNull { (it as? LogRow.Line)?.line?.number ?: 0 } ?: 0).toString().length.coerceAtLeast(3) }
    val longest = remember(rows) { rows.maxOfOrNull { (it as? LogRow.Line)?.line?.text?.length ?: 0 } ?: 0 }
    val timeFormat = remember { DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault()) }

    val content = @Composable { modifier: Modifier ->
        LazyColumn(modifier, state = list, contentPadding = listEnd(48.dp)) {
            items(rows, key = { it.key }) { row ->
                when (row) {
                    is LogRow.Section -> SectionRow(row, onToggleSection)
                    is LogRow.GroupHeader -> Row(
                        Modifier.fillMaxWidth().background(if (row.group.header.number in picked) pickColor else Color.Transparent)
                            .clickable { onToggleGroup(row.group.id) }.padding(horizontal = 4.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (row.open) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowRight,
                            stringResource(if (row.open) R.string.actions_collapse else R.string.actions_expand), Modifier.size(16.dp),
                        )
                        Text(
                            lineText(row.group.header, palette, query, row.group.header.number == currentMatch),
                            style = style.copy(fontWeight = FontWeight.SemiBold), softWrap = settings.wrapLines, maxLines = if (settings.wrapLines) Int.MAX_VALUE else 1,
                            overflow = TextOverflow.Clip,
                        )
                    }
                    is LogRow.Line -> {
                        val line = row.line
                        val background = when (line.kind) {
                            LineKind.ERROR -> palette.errorBackground
                            LineKind.WARNING -> palette.warningBackground
                            else -> Color.Transparent
                        }
                        Row(
                            Modifier.fillMaxWidth().background(background).background(if (line.number in picked) pickColor else Color.Transparent).combinedClickable(
                                onClick = { if (!picked.isEmpty()) onPick(line.number) },
                                onLongClickLabel = stringResource(R.string.pulls_select_lines),
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onPick(line.number)
                                },
                            ).semantics { if (line.number in picked) selected = true }.padding(start = if (row.inGroup) 20.dp else 4.dp, end = 8.dp),
                        ) {
                            Text(
                                line.number.toString().padStart(gutterChars), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.padding(end = 8.dp),
                            )
                            if (settings.timestamps) {
                                Text(
                                    line.time?.let { timeFormat.format(Instant.ofEpochMilli(it)) } ?: "        ", style = style,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp),
                                )
                            }
                            Text(
                                lineText(line, palette, query, line.number == currentMatch), style = style,
                                softWrap = settings.wrapLines, maxLines = if (settings.wrapLines) Int.MAX_VALUE else 1, overflow = TextOverflow.Clip,
                                modifier = if (settings.wrapLines) Modifier.weight(1f) else Modifier,
                            )
                        }
                    }
                }
            }
        }
    }
    if (settings.wrapLines) {
        content(Modifier.fillMaxSize())
    } else {
        // unwrapped: everything scrolls sideways together, like a terminal
        val columns = (gutterChars + longest.coerceAtMost(MAX_COLUMNS) + (if (settings.timestamps) 9 else 0) + 4)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = maxOf(maxWidth, charWidth * columns + 32.dp)
            Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                content(Modifier.width(width).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun SectionRow(row: LogRow.Section, onToggle: (Int) -> Unit) {
    val section = row.section
    Column {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).clickable { onToggle(section.id) }
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (row.open) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowRight,
                stringResource(if (row.open) R.string.actions_collapse else R.string.actions_expand), Modifier.size(20.dp),
            )
            section.state?.let { RunStateIcon(it, Modifier.padding(horizontal = 6.dp), 18.dp) }
            Text(section.name ?: stringResource(R.string.actions_log_title), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

data class LogPalette(val ansi: List<Color>, val errorBackground: Color, val warningBackground: Color, val error: Color, val warning: Color, val command: Color, val debug: Color, val notice: Color, val match: Color, val currentMatch: Color)

@Composable
private fun logPalette(): LogPalette {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val run = runColors()
    val ansi = if (dark) listOf(
        0xFF6E7681, 0xFFFF7B72, 0xFF3FB950, 0xFFD29922, 0xFF58A6FF, 0xFFBC8CFF, 0xFF39C5CF, 0xFFB1BAC4,
        0xFF8B949E, 0xFFFFA198, 0xFF56D364, 0xFFE3B341, 0xFF79C0FF, 0xFFD2A8FF, 0xFF56D4DD, 0xFFFFFFFF,
    ) else listOf(
        0xFF24292F, 0xFFCF222E, 0xFF116329, 0xFF4D2D00, 0xFF0969DA, 0xFF8250DF, 0xFF1B7C83, 0xFF6E7781,
        0xFF57606A, 0xFFA40E26, 0xFF1A7F37, 0xFF633C01, 0xFF218BFF, 0xFFA475F9, 0xFF3192AA, 0xFF8C959F,
    )
    return LogPalette(
        ansi = ansi.map { Color(it) },
        errorBackground = run.failure.copy(alpha = 0.12f),
        warningBackground = run.attention.copy(alpha = 0.12f),
        error = run.failure, warning = run.attention,
        command = MaterialTheme.colorScheme.primary,
        debug = if (dark) Color(0xFFBC8CFF) else Color(0xFF8250DF),
        notice = MaterialTheme.colorScheme.primary,
        match = run.attention.copy(alpha = 0.35f),
        currentMatch = run.attention.copy(alpha = 0.75f),
    )
}

private fun AnsiColor.toColor(palette: LogPalette): Color = when (this) {
    is AnsiColor.Indexed -> if (index < 16) palette.ansi[index] else Color(0xFF000000L or (Ansi.paletteRgb(index) ?: 0).toLong())
    is AnsiColor.Rgb -> Color(0xFF000000L or rgb.toLong())
}

@Composable
private fun lineText(line: LogLine, palette: LogPalette, query: String, current: Boolean): AnnotatedString {
    val errorLabel = stringResource(R.string.actions_log_error_prefix)
    val warningLabel = stringResource(R.string.actions_log_warning_prefix)
    val noticeLabel = stringResource(R.string.actions_log_notice_prefix)
    return remember(line, palette, query, current, errorLabel) {
        buildAnnotatedString {
            val prefix = when (line.kind) {
                LineKind.ERROR -> errorLabel
                LineKind.WARNING -> warningLabel
                LineKind.NOTICE -> noticeLabel
                else -> ""
            }
            val kindColor = when (line.kind) {
                LineKind.ERROR -> palette.error
                LineKind.WARNING -> palette.warning
                LineKind.COMMAND -> palette.command
                LineKind.DEBUG -> palette.debug
                LineKind.NOTICE -> palette.notice
                else -> null
            }
            if (prefix.isNotEmpty()) {
                pushStyle(SpanStyle(color = kindColor ?: Color.Unspecified, fontWeight = FontWeight.Bold))
                append(prefix)
                append(' ')
                pop()
            }
            val offset = length
            val text = line.text.take(MAX_COLUMNS * 4)
            append(text)
            kindColor?.let { addStyle(SpanStyle(color = it), offset, length) }
            for (span in line.spans) {
                val start = (offset + span.start).coerceAtMost(length)
                val end = (offset + span.end).coerceAtMost(length)
                if (start >= end) continue
                addStyle(
                    SpanStyle(
                        color = span.foreground?.toColor(palette) ?: Color.Unspecified,
                        background = span.background?.toColor(palette) ?: Color.Unspecified,
                        fontWeight = if (span.bold) FontWeight.Bold else null,
                        fontStyle = if (span.italic) FontStyle.Italic else null,
                        textDecoration = if (span.underline) TextDecoration.Underline else null,
                    ),
                    start, end,
                )
            }
            if (query.isNotBlank()) {
                var from = text.indexOf(query, ignoreCase = true)
                while (from >= 0) {
                    addStyle(SpanStyle(background = if (current) palette.currentMatch else palette.match), offset + from, offset + from + query.length)
                    from = text.indexOf(query, from + query.length, ignoreCase = true)
                }
            }
        }
    }
}
