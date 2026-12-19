@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.svg.SvgDecoder
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.timeText
import kotlinx.coroutines.launch

class DiffStyle(val fontSize: Int, val charWidth: Dp, val lineHeight: Dp, val wrap: Boolean, val tabWidth: Int, val split: Boolean, val showWhitespace: Boolean) {
    val text = TextStyle(fontFamily = FontFamily.Monospace, fontSize = fontSize.sp, lineHeight = (fontSize * 1.5).sp)
    fun numberWidth(maxNumber: Int): Dp = charWidth * (maxNumber.toString().length.coerceAtLeast(2) + 1)
}

@Composable
fun rememberDiffStyle(prefs: PullsPrefs, split: Boolean): DiffStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(prefs, split, density) {
        val probe = measurer.measure("0000000000", TextStyle(fontFamily = FontFamily.Monospace, fontSize = prefs.fontSize.sp))
        with(density) {
            DiffStyle(
                prefs.fontSize, (probe.size.width / 10f).toDp(), probe.size.height.toDp(), prefs.wrap, prefs.tabWidth, split, prefs.showWhitespace,
            )
        }
    }
}

/** [start] = where the long press began, [end] = last tap */
data class LineSelection(val path: String, val start: DiffLine, val end: DiffLine) {
    fun covers(path: String, line: DiffLine): Boolean {
        if (path != this.path || line.hunk != start.hunk) return false
        val low = minOf(start.index, end.index)
        val high = maxOf(start.index, end.index)
        return line.index in low..high
    }
    val anchor: CommentAnchor? get() = Diff.anchor(start, end)
}

/** read-only diffs (commits, comparisons) pass none */
class DiffActions(
    val selection: LineSelection?,
    val onLine: (FileView, DiffLine) -> Unit,
    val onLongLine: (FileView, DiffLine) -> Unit,
    val isViewed: (FileChange) -> Boolean,
    val onViewed: (FileChange, Boolean) -> Unit,
    val onReply: (ReviewThread) -> Unit,
    val onResolve: (ReviewThread, Boolean) -> Unit,
    val onEditDraft: (DraftComment) -> Unit,
    val onDeleteDraft: (DraftComment) -> Unit,
)

/** demo diffs have no files behind them: hunk lines + placeholders */
private fun demoText(file: FileChange): String {
    val known = Diff.parse(file.patch).flatMap { it.lines }.filter { it.newNumber != null }.associate { it.newNumber!! to it.text }
    val last = (known.keys.maxOrNull() ?: 0) + 12
    return (1..last).joinToString("\n") { known[it] ?: "// unchanged line $it" }
}

class ImageSource(val oldRepo: String, val oldSha: String, val newRepo: String, val newSha: String) {
    /** for expanding context around hunks */
    suspend fun newText(file: FileChange): String =
        if (AppGraph.session.demo) demoText(file) else AppGraph.api.read("/repos/$newRepo/contents/${PullsRoutes.encodePath(file.filename)}?ref=$newSha", accept = GitHubApi.RAW) { it }.value

    fun old(file: FileChange) = raw(oldRepo, oldSha, file.previousFilename ?: file.filename)
    fun new(file: FileChange) = raw(newRepo, newSha, file.filename)
    private fun raw(repo: String, sha: String, path: String) = "https://raw.githubusercontent.com/$repo/$sha/${PullsRoutes.encodePath(path)}"
}

@Stable
class DiffPaneState(collapsed: Set<String> = emptySet()) {
    var collapsed by mutableStateOf(collapsed)
    var loadedLarge by mutableStateOf(setOf<String>())
    var contexts by mutableStateOf(mapOf<String, List<String>>())
    /** per file: unchanged lines revealed per gap */
    var revealed by mutableStateOf(mapOf<String, Map<Int, Int>>())
    internal var loadingContext by mutableStateOf(setOf<String>())
    val list = LazyListState()
    var rows: List<DiffRow> = emptyList()
        internal set
    internal val scrolls = HashMap<String, ScrollState>()

    fun toggle(path: String) {
        collapsed = if (path in collapsed) collapsed - path else collapsed + path
    }

    /** +1 for the screen header item */
    fun indexOf(file: Int): Int = DiffRows.headerIndex(rows, file).let { if (it < 0) 0 else it + 1 }

    fun currentFile(): Int {
        val i = list.firstVisibleItemIndex - 1
        return rows.getOrNull(i.coerceAtLeast(0))?.file ?: 0
    }

    suspend fun jumpTo(file: Int) = list.animateScrollToItem(indexOf(file))
}

private val IMAGE = Regex(""".*\.(png|jpe?g|gif|webp|bmp|svg|ico)$""", RegexOption.IGNORE_CASE)

/** based on GitHub's state colours so light and dark both work */
private class DiffColors(val add: Color, val addGutter: Color, val addWord: Color, val del: Color, val delGutter: Color, val delWord: Color, val hunk: Color, val selected: Color, val bar: Color)

@Composable
private fun diffColors(): DiffColors {
    val states = LocalStateColors.current
    val scheme = MaterialTheme.colorScheme
    return remember(states, scheme) {
        DiffColors(
            states.open.copy(alpha = 0.14f), states.open.copy(alpha = 0.26f), states.open.copy(alpha = 0.38f),
            states.closed.copy(alpha = 0.12f), states.closed.copy(alpha = 0.24f), states.closed.copy(alpha = 0.36f),
            scheme.primary.copy(alpha = 0.08f), scheme.primary.copy(alpha = 0.16f), scheme.primary,
        )
    }
}

@Composable
fun DiffPane(
    views: List<FileView>,
    pane: DiffPaneState,
    style: DiffStyle,
    comments: Map<String, FileComments>,
    actions: DiffActions?,
    images: ImageSource?,
    onWeb: (FileView) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(bottom = 96.dp),
    header: @Composable () -> Unit,
) {
    val rows = remember(views, pane.collapsed, pane.loadedLarge, style.split, style.showWhitespace, comments, pane.contexts, pane.revealed, images) {
        DiffRows.build(
            views, pane.collapsed, pane.loadedLarge, style.split, style.showWhitespace,
            anchored = { comments[it]?.anchored.orEmpty() }, hasOutdated = { comments[it]?.outdated?.isNotEmpty() == true },
            expansion = images?.let { { v: FileView -> Expansion(pane.contexts[v.path], pane.revealed[v.path].orEmpty()) } },
        )
    }
    val scope = rememberCoroutineScope()
    fun expand(view: FileView, hunk: Int) {
        val add = { pane.revealed = pane.revealed + (view.path to (pane.revealed[view.path].orEmpty().let { it + (hunk to (it[hunk] ?: 0) + Gaps.STEP) })) }
        if (view.path in pane.contexts) { add(); return }
        val source = images ?: return
        if (view.path in pane.loadingContext) return
        pane.loadingContext = pane.loadingContext + view.path
        scope.launch {
            val text = runCatching { source.newText(view.file) }.getOrNull()
            pane.loadingContext = pane.loadingContext - view.path
            if (text == null) { Snacks.show(Snack(R.string.pulls_context_failed)); return@launch }
            pane.contexts = pane.contexts + (view.path to text.replace("\r\n", "\n").removeSuffix("\n").split('\n'))
            add()
        }
    }
    pane.rows = rows
    val colors = diffColors()
    LazyColumn(modifier, state = pane.list, contentPadding = contentPadding) {
        item(key = "top", contentType = "top") { header() }
        // animate folding so the list doesn't jump
        fun animated(key: String, type: String, content: @Composable () -> Unit) = item(key = key, contentType = type) {
            Box(Modifier.animateItem()) { content() }
        }
        rows.forEach { row ->
            val view = views[row.file]
            val scroll = pane.scrolls.getOrPut(view.path) { ScrollState(0) }
            when (row) {
                is DiffRow.Header -> stickyHeader(key = row.key, contentType = "header") {
                    FileHeader(view, view.path !in pane.collapsed, actions, comments[view.path], onToggle = { pane.toggle(view.path) }, onWeb = { onWeb(view) }) { viewed ->
                        actions?.onViewed?.invoke(view.file, viewed)
                        // viewed files fold away like on GitHub
                        pane.collapsed = if (viewed) pane.collapsed + view.path else pane.collapsed - view.path
                    }
                }
                is DiffRow.Notice -> animated(row.key, "notice") {
                    Notice(view, row.large, images, onLoad = { pane.loadedLarge = pane.loadedLarge + view.path }, onWeb = { onWeb(view) })
                }
                is DiffRow.Outdated -> animated(row.key, "outdated") { OutdatedThreads(comments[view.path]?.outdated.orEmpty(), actions) }
                is DiffRow.HunkHeader -> animated(row.key, "hunk") { HunkHeader(view.hunks[row.hunk], colors, style) }
                is DiffRow.Whitespace -> animated(row.key, "notice") {
                    Hint(stringResource(R.string.pulls_whitespace_hidden), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
                is DiffRow.Unified -> animated(row.key, "line") {
                    UnifiedLine(view, row.line, style, colors, scroll, actions)
                }
                is DiffRow.Split -> animated(row.key, "split") {
                    SplitLine(view, row.pair, style, colors, scroll, actions)
                }
                is DiffRow.Comments -> animated(row.key, "comments") {
                    val here = comments[view.path]
                    LineComments(here?.threads?.get(row.line).orEmpty(), here?.drafts?.get(row.line).orEmpty(), actions)
                }
                is DiffRow.End -> animated(row.key, "end") { Spacer(Modifier.height(12.dp)) }
                is DiffRow.Expand -> animated(row.key, "expand") {
                    ExpandRow(row.remaining, view.path in pane.loadingContext, colors, style) { expand(view, row.hunk) }
                }
                is DiffRow.Extra -> animated(row.key, "line") {
                    if (style.split) SplitLine(view, SplitRow(row.line, row.line), style, colors, scroll, null)
                    else UnifiedLine(view, row.line, style, colors, scroll, null)
                }
            }
        }
    }
}

@Composable
private fun FileHeader(
    view: FileView,
    expanded: Boolean,
    actions: DiffActions?,
    comments: FileComments?,
    onToggle: () -> Unit,
    onWeb: () -> Unit,
    onViewed: (Boolean) -> Unit,
) {
    val file = view.file
    val states = LocalStateColors.current
    val turn by animateFloatAsState(if (expanded) 0f else -90f, label = "chevron")
    var menu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 1.dp) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(if (expanded) R.string.pulls_collapse else R.string.pulls_expand), onClick = onToggle)
                    .padding(start = 8.dp, end = 0.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.rotate(turn), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                StatusBadge(file.status)
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    val dir = file.filename.substringBeforeLast('/', "")
                    Text(file.filename.substringAfterLast('/'), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (dir.isNotEmpty() || file.previousFilename != null) {
                        Text(
                            if (file.previousFilename != null) stringResource(R.string.pulls_renamed_from, file.previousFilename) else dir,
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.StartEllipsis,
                        )
                    }
                }
                val count = comments?.let { c -> c.threads.values.sumOf { it.size } + c.outdated.size }
                if (count != null && count > 0) {
                    Icon(TentakoIcons.Discussion, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("$count ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("+${file.additions}", style = MaterialTheme.typography.labelMedium, color = states.open, fontFamily = FontFamily.Monospace)
                Text(" −${file.deletions}", style = MaterialTheme.typography.labelMedium, color = states.closed, fontFamily = FontFamily.Monospace)
                if (actions != null) {
                    val viewed = actions.isViewed(file)
                    FilterChip(
                        selected = viewed, onClick = { onViewed(!viewed) }, label = { Text(stringResource(R.string.pulls_viewed)) },
                        leadingIcon = if (viewed) { { Icon(Icons.Filled.Check, null, Modifier.size(FilterChipDefaults.IconSize)) } } else null,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.pulls_copy_path)) }, onClick = { menu = false; copy(context, file.filename) })
                        DropdownMenuItem(text = { Text(stringResource(R.string.open_in_web)) }, onClick = { menu = false; onWeb() })
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: FileStatus) {
    val states = LocalStateColors.current
    val (color, sign, label) = when (status) {
        FileStatus.ADDED -> Triple(states.open, "+", R.string.pulls_file_added)
        FileStatus.REMOVED -> Triple(states.closed, "−", R.string.pulls_file_removed)
        FileStatus.RENAMED, FileStatus.COPIED -> Triple(mergedColor(), "→", R.string.pulls_file_renamed)
        else -> Triple(checkColor(CheckState.PENDING), "•", R.string.pulls_file_modified)
    }
    val description = stringResource(label)
    Box(
        Modifier.padding(start = 4.dp).size(20.dp).background(color.copy(alpha = 0.18f), RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(sign, color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { contentDescription = description })
    }
}

@Composable
private fun ExpandRow(remaining: Int?, loading: Boolean, colors: DiffColors, style: DiffStyle, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().background(colors.hunk).clickable(enabled = !loading, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        else Icon(io.github.professorengineergit.tentako.ui.TentakoIcons.Unfold, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(
            if (remaining == null) stringResource(R.string.pulls_expand_context)
            else pluralStringResource(R.plurals.pulls_expand_lines, minOf(remaining, Gaps.STEP), minOf(remaining, Gaps.STEP)),
            style = MaterialTheme.typography.labelMedium, color = muted,
        )
    }
}

@Composable
private fun HunkHeader(hunk: Hunk, colors: DiffColors, style: DiffStyle) {
    Text(
        hunk.header, style = style.text, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().background(colors.hunk).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

private fun lineText(line: DiffLine, range: IntRange?, tabWidth: Int, word: Color): AnnotatedString {
    val text = Diff.expandTabs(line.text, tabWidth)
    if (range == null || range.isEmpty()) return AnnotatedString(text)
    val start = Diff.expandTabs(line.text.substring(0, range.first), tabWidth).length
    val end = Diff.expandTabs(line.text.substring(0, (range.last + 1).coerceAtMost(line.text.length)), tabWidth).length
    return buildAnnotatedString {
        append(text)
        addStyle(SpanStyle(background = word), start, end.coerceAtMost(text.length))
    }
}

private fun lineBackground(line: DiffLine?, colors: DiffColors, gutter: Boolean): Color = when (line?.kind) {
    LineKind.ADDED -> if (gutter) colors.addGutter else colors.add
    LineKind.DELETED -> if (gutter) colors.delGutter else colors.del
    else -> Color.Transparent
}

@Composable
private fun Modifier.lineTaps(view: FileView, line: DiffLine?, actions: DiffActions?): Modifier {
    if (actions == null || line == null || !line.commentable) return this
    val haptics = LocalHapticFeedback.current
    return this.combinedClickable(
        onClickLabel = stringResource(R.string.pulls_comment_line),
        onLongClickLabel = stringResource(R.string.pulls_select_lines),
        onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            actions.onLongLine(view, line)
        },
        onClick = { actions.onLine(view, line) },
    )
}

private fun Modifier.selected(selected: Boolean, colors: DiffColors): Modifier = if (!selected) this else drawBehind {
    drawRect(colors.selected)
    drawRect(colors.bar, size = Size(3.dp.toPx(), size.height))
}

@Composable
private fun UnifiedLine(view: FileView, line: DiffLine, style: DiffStyle, colors: DiffColors, scroll: ScrollState, actions: DiffActions?) {
    val numberWidth = style.numberWidth(view.maxNumber)
    val selected = actions?.selection?.covers(view.path, line) == true
    val gutter = lineBackground(line, colors, gutter = true)
    val text = remember(line, style.tabWidth, colors) { lineText(line, view.changes[line.index], style.tabWidth, if (line.kind == LineKind.ADDED) colors.addWord else colors.delWord) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().background(lineBackground(line, colors, gutter = false))
            .drawBehind { drawRect(gutter, Offset.Zero, Size((numberWidth * 2).toPx(), size.height)) }
            .selected(selected, colors).lineTaps(view, line, actions),
    ) {
        if (line.kind == LineKind.NOTE) {
            Text(line.text, style = style.text, color = muted, modifier = Modifier.padding(start = numberWidth * 2 + style.charWidth * 2))
            return@Row
        }
        Number(line.oldNumber, numberWidth, style)
        Number(line.newNumber, numberWidth, style)
        Text(
            when (line.kind) { LineKind.ADDED -> "+"; LineKind.DELETED -> "−"; else -> " " },
            style = style.text, color = muted, modifier = Modifier.width(style.charWidth * 2), textAlign = TextAlign.Center,
        )
        Code(text, view, style, scroll, Modifier.weight(1f))
    }
}

@Composable
private fun SplitLine(view: FileView, pair: SplitRow, style: DiffStyle, colors: DiffColors, scroll: ScrollState, actions: DiffActions?) {
    Row(Modifier.fillMaxWidth()) {
        Half(view, pair.left, Side.LEFT, style, colors, scroll, actions, Modifier.weight(1f))
        Box(Modifier.width(1.dp).height(style.lineHeight).background(MaterialTheme.colorScheme.outlineVariant))
        Half(view, pair.right, Side.RIGHT, style, colors, scroll, actions, Modifier.weight(1f))
    }
}

@Composable
private fun Half(view: FileView, line: DiffLine?, side: Side, style: DiffStyle, colors: DiffColors, scroll: ScrollState, actions: DiffActions?, modifier: Modifier) {
    val numberWidth = style.numberWidth(view.maxNumber)
    // context lines: only the right side starts a comment, same as GitHub
    val shown = if (line?.kind == LineKind.CONTEXT && side == Side.LEFT) null else line
    val selected = shown != null && actions?.selection?.covers(view.path, shown) == true
    val empty = line == null
    val gutter = lineBackground(line, colors, gutter = true)
    val word = if (line?.kind == LineKind.ADDED) colors.addWord else colors.delWord
    val text = remember(line, style.tabWidth, colors) { line?.let { lineText(it, view.changes[it.index], style.tabWidth, word) } ?: AnnotatedString("") }
    val emptyColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
    Row(
        modifier.background(if (empty) emptyColor else lineBackground(line, colors, gutter = false))
            .drawBehind { if (!empty) drawRect(gutter, Offset.Zero, Size(numberWidth.toPx(), size.height)) }
            .selected(selected, colors).lineTaps(view, shown ?: line?.takeIf { side == Side.LEFT && it.kind == LineKind.CONTEXT }, actions),
    ) {
        if (line == null) {
            Spacer(Modifier.height(style.lineHeight))
            return@Row
        }
        Number(if (side == Side.LEFT) line.oldNumber else line.newNumber, numberWidth, style)
        Code(text, view, style, scroll, Modifier.weight(1f))
    }
}

@Composable
private fun Number(number: Int?, width: Dp, style: DiffStyle) {
    Text(
        number?.toString().orEmpty(), style = style.text, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(width).padding(end = style.charWidth / 2),
    )
}

/** unwrapped: all lines share one width and one horizontal scroll, so the file moves together */
@Composable
private fun Code(text: AnnotatedString, view: FileView, style: DiffStyle, scroll: ScrollState, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.onSurface
    if (style.wrap) {
        Text(text, style = style.text, color = color, modifier = modifier.padding(end = 8.dp))
    } else {
        Box(modifier.horizontalScroll(scroll)) {
            Text(text, style = style.text, color = color, softWrap = false, maxLines = 1, modifier = Modifier.width(style.charWidth * (view.maxChars * 1.0f + 4f)))
        }
    }
}

@Composable
private fun Notice(view: FileView, large: Boolean, images: ImageSource?, onLoad: () -> Unit, onWeb: () -> Unit) {
    val file = view.file
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            large -> {
                Hint(pluralStringResource(R.plurals.pulls_large_diff, view.lineCount, view.lineCount))
                FilledTonalButton(onClick = onLoad) { Text(stringResource(R.string.pulls_load_diff)) }
            }
            images != null && IMAGE.matches(file.filename) -> ImageDiff(file, images)
            file.status == FileStatus.RENAMED && file.additions == 0 && file.deletions == 0 -> Hint(stringResource(R.string.pulls_renamed_only))
            else -> {
                Hint(stringResource(R.string.pulls_no_patch))
                TextButton(onClick = onWeb) { Text(stringResource(R.string.open_in_web)) }
            }
        }
    }
}

/** private repos need the web for now */
@Composable
private fun ImageDiff(file: FileChange, images: ImageSource) {
    val context = LocalContext.current
    val svg = file.filename.endsWith(".svg", ignoreCase = true)
    fun request(url: String) = ImageRequest.Builder(context).data(url).apply { if (svg) decoderFactory(SvgDecoder.Factory()) }.build()
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val showOld = file.status != FileStatus.ADDED
        val showNew = file.status != FileStatus.REMOVED
        if (showOld) LabeledImage(stringResource(R.string.pulls_image_old), request(images.old(file)), LocalStateColors.current.closed, Modifier.weight(1f))
        if (showNew) LabeledImage(stringResource(R.string.pulls_image_new), request(images.new(file)), LocalStateColors.current.open, Modifier.weight(1f))
    }
}

@Composable
private fun LabeledImage(label: String, request: ImageRequest, color: Color, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = color)
        Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(2.dp, color.copy(alpha = 0.5f)), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
            SubcomposeAsyncImage(
                model = request, contentDescription = label, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp, max = 320.dp).padding(8.dp),
                loading = { Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) { LoadingIndicator() } },
                error = { Hint(stringResource(R.string.pulls_image_failed), Modifier.padding(8.dp)) },
            )
        }
    }
}

@Composable
private fun OutdatedThreads(threads: List<ReviewThread>, actions: DiffActions?) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Surface(
            onClick = { open = !open }, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(TentakoIcons.Discussion, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    pluralStringResource(R.plurals.pulls_outdated, threads.size, threads.size), style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 8.dp).weight(1f),
                )
                Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.rotate(if (open) 180f else 0f))
            }
        }
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                threads.forEach { ThreadCard(it, actions, showHunk = true) }
            }
        }
    }
}

@Composable
private fun LineComments(threads: List<ReviewThread>, drafts: List<DraftComment>, actions: DiffActions?) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        threads.forEach { ThreadCard(it, actions, showHunk = false) }
        drafts.forEach { DraftCard(it, actions) }
    }
}

@Composable
fun ThreadCard(thread: ReviewThread, actions: DiffActions?, showHunk: Boolean) {
    var open by rememberSaveable(thread.root.id) { mutableStateOf(!thread.resolved) }
    val border by animateColorAsState(if (thread.resolved) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.outline, label = "border")
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, border = BorderStroke(1.dp, border), modifier = Modifier.fillMaxWidth()) {
        Column {
            if (thread.resolved || thread.outdated) {
                Row(
                    Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (thread.resolved) Pill(stringResource(R.string.pulls_resolved), LocalStateColors.current.merged)
                    if (thread.outdated) Pill(stringResource(R.string.pulls_outdated_label), checkColor(CheckState.PENDING))
                    Text(
                        if (open) "" else "${thread.root.author}: ${thread.root.body.lineSequence().firstOrNull().orEmpty()}",
                        style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 4.dp),
                    )
                    Icon(Icons.Filled.KeyboardArrowDown, stringResource(if (open) R.string.pulls_collapse else R.string.pulls_expand), Modifier.rotate(if (open) 180f else 0f))
                }
            }
            AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column {
                    if (showHunk && thread.root.diffHunk.isNotBlank()) {
                        Text(
                            thread.root.diffHunk.lines().takeLast(4).joinToString("\n"), style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(8.dp),
                        )
                    }
                    thread.comments.forEachIndexed { i, c ->
                        if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Avatar(c.author)
                                Text(c.author, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                                Text(" · " + timeText(c.createdAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            MarkdownText(c.body, Modifier.padding(top = 4.dp))
                        }
                    }
                    if (actions != null) {
                        Row(Modifier.padding(horizontal = 4.dp)) {
                            TextButton(onClick = { actions.onReply(thread) }) { Text(stringResource(R.string.pulls_reply)) }
                            if (thread.threadId != null && thread.canResolve) {
                                TextButton(onClick = { actions.onResolve(thread, !thread.resolved) }) {
                                    Text(stringResource(if (thread.resolved) R.string.pulls_unresolve else R.string.pulls_resolve))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** pending review comment, device-only until submitted */
@Composable
private fun DraftCard(draft: DraftComment, actions: DiffActions?) {
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, checkColor(CheckState.PENDING).copy(alpha = 0.6f)), modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill(stringResource(R.string.pulls_pending), checkColor(CheckState.PENDING))
                if (draft.startLine != null) Hint(stringResource(R.string.pulls_lines_range, draft.startLine, draft.line), Modifier.padding(start = 4.dp))
            }
            MarkdownText(draft.body, Modifier.padding(top = 4.dp, end = 8.dp))
            if (actions != null) {
                Row {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { actions.onDeleteDraft(draft) }) { Text(stringResource(R.string.pulls_delete)) }
                    TextButton(onClick = { actions.onEditDraft(draft) }) { Text(stringResource(R.string.pulls_edit)) }
                }
            }
        }
    }
}

@Composable
fun Pill(text: String, color: Color) {
    Surface(color = color.copy(alpha = 0.16f), contentColor = color, shape = CircleShape, modifier = Modifier.padding(end = 4.dp)) {
        Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

/** initials, not avatars: avatars cost requests on long threads */
@Composable
fun Avatar(login: String) {
    val hue = (login.hashCode() and 0xffff) % 360
    val color = Color.hsv(hue.toFloat(), 0.45f, 0.75f)
    Box(Modifier.size(22.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Text(login.take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}
