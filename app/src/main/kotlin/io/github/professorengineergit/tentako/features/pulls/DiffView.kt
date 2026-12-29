@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.data.plainText
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import io.github.professorengineergit.tentako.core.CheckState
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.features.repos.CodeColors
import io.github.professorengineergit.tentako.features.repos.ReposSettings
import io.github.professorengineergit.tentako.features.repos.SyntaxTheme
import io.github.professorengineergit.tentako.features.repos.Token
import io.github.professorengineergit.tentako.features.repos.codeColors
import io.github.professorengineergit.tentako.ui.CodeFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import io.github.professorengineergit.tentako.features.people.markdown.SvgPictures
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

class DiffStyle(
    val fontSize: Int, val charWidth: Dp, val lineHeight: Dp, val wrap: Boolean, val tabWidth: Int, val split: Boolean, val showWhitespace: Boolean,
    /** Compose can't lay out anything wider than 2^18 pixels */
    val widest: Dp,
) {
    // code reads left to right, also on an Arabic phone
    val text = TextStyle(fontFamily = CodeFont, fontSize = fontSize.sp, lineHeight = (fontSize * 1.5).sp, textDirection = TextDirection.Ltr)
    fun numberWidth(maxNumber: Int): Dp = charWidth * (maxNumber.toString().length.coerceAtLeast(2) + 1)
    fun codeWidth(columns: Int): Dp = minOf(charWidth * (columns + 4f), widest)
}

/** side by side only where a side still holds a normal line of code */
fun splitFor(mode: DiffMode, paneWidth: Dp, charWidth: Dp, wrap: Boolean) = when (mode) {
    DiffMode.AUTO -> paneWidth / 2 - charWidth * 6 >= charWidth * (if (wrap) 60 else 80)
    DiffMode.UNIFIED -> false
    DiffMode.SPLIT -> true
}

@Composable
fun rememberDiffStyle(prefs: PullsPrefs, paneWidth: Dp): DiffStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val probe = remember(prefs.fontSize, density) { measurer.measure("0000000000", TextStyle(fontFamily = CodeFont, fontSize = prefs.fontSize.sp, lineHeight = (prefs.fontSize * 1.5).sp)) }
    val charWidth = with(density) { (probe.size.width / 10f).toDp() }
    val split = splitFor(prefs.diffMode, paneWidth, charWidth, prefs.wrap)
    return remember(prefs, split, density) {
        with(density) {
            DiffStyle(prefs.fontSize, charWidth, probe.size.height.toDp(), prefs.wrap, prefs.tabWidth, split, prefs.showWhitespace, 250_000.toDp())
        }
    }
}

/** [start] = the first line, [end] = last tap */
data class LineSelection(val path: String, val start: DiffLine, val end: DiffLine) {
    fun covers(path: String, line: DiffLine): Boolean {
        if (path != this.path || line.hunk != start.hunk) return false
        val low = minOf(start.index, end.index)
        val high = maxOf(start.index, end.index)
        return line.index in low..high
    }
    val anchor: CommentAnchor? get() = Diff.anchor(start, end)
}

/** A tap starts here, another one in the same hunk extends, one elsewhere starts anew. The only line once more lets go */
internal fun LineSelection?.tapped(path: String, line: DiffLine): LineSelection? = when {
    this == null || path != this.path || line.hunk != start.hunk -> LineSelection(path, line, line)
    start.index == end.index && line.index == start.index -> null
    else -> copy(end = line)
}

/** read-only diffs (commits, comparisons) pass none */
class DiffActions(
    val repository: String,
    val number: Int,
    val selection: LineSelection?,
    val onLine: (FileView, DiffLine) -> Unit,
    val onLongLine: (FileView, DiffLine) -> Unit,
    /** on the numbers and the sign: straight to a comment */
    val onGutter: (FileView, DiffLine) -> Unit,
    val isViewed: (FileChange) -> Boolean,
    val onViewed: (FileChange, Boolean) -> Unit,
    val onReply: (ReviewThread) -> Unit,
    val onResolve: (ReviewThread, Boolean) -> Unit,
    val onEditDraft: (DraftComment) -> Unit,
    val onDeleteDraft: (DraftComment) -> Unit,
    /** guests only read */
    val canWrite: Boolean = true,
    /** the answer to resolve is still on its way */
    val isResolving: (ReviewThread) -> Boolean = { false },
    /** a reply was typed, undone or refused and waits here */
    val replyStarted: (ReviewThread) -> Boolean = { false },
)

/** demo diffs have no files behind them: hunk lines + placeholders */
private fun demoText(file: FileChange): String {
    val known = Diff.parse(file.patch).flatMap { it.lines }.filter { it.newNumber != null }.associate { it.newNumber!! to it.text }
    val last = (known.keys.maxOrNull() ?: 0) + 12
    return (1..last).joinToString("\n") { known[it] ?: "// unchanged line $it" }
}

data class ImageSource(val oldRepo: String, val oldSha: String, val newRepo: String, val newSha: String) {
    /** for expanding context around hunks */
    suspend fun newText(file: FileChange): String =
        if (AppGraph.session.demo) demoText(file) else AppGraph.api.read("/repos/$newRepo/contents/${PullsRoutes.encodePath(file.filename)}?ref=$newSha", accept = GitHubApi.RAW) { it }.value

    /** a server has no public image host */
    val pictures: Boolean get() = !Hosts.enterprise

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
    /** the file it came back to, while that is said */
    var resumedAt by mutableStateOf<String?>(null)
    var content by mutableStateOf(DiffContent(emptyList(), emptyList()))
        internal set
    internal val scrolls = HashMap<String, ScrollState>()
    /** syntax colours, by file */
    internal var tokens by mutableStateOf(mapOf<String, Map<Int, List<Token>>>())
    internal var contextTokens by mutableStateOf(mapOf<String, List<List<Token>>>())
    private var jumped: Jump? = null

    private class Jump(val file: Int, val index: Int, val offset: Int)

    fun toggle(path: String) {
        collapsed = if (path in collapsed) collapsed - path else collapsed + path
    }

    /** other files, other lines: only the folds of what is still viewed stay */
    fun newHead(viewed: Set<String>) {
        collapsed = viewed
        contexts = emptyMap()
        revealed = emptyMap()
        tokens = emptyMap()
        contextTokens = emptyMap()
        jumped = null
    }

    /** +1 for the screen header item */
    fun indexOf(file: Int): Int = content.starts.getOrNull(file)?.let { it + 1 } ?: 0

    /** the file on top of the screen, except at the very end, where the last ones can't get there */
    fun currentFile(): Int {
        val index = list.firstVisibleItemIndex
        val offset = list.firstVisibleItemScrollOffset
        jumped?.let { if (it.index == index && it.offset == offset) return it.file }
        if (!list.canScrollForward && list.canScrollBackward) return content.views.lastIndex.coerceAtLeast(0)
        return content.rows.getOrNull((index - 1).coerceAtLeast(0))?.file ?: 0
    }

    suspend fun jumpTo(file: Int) {
        list.animateScrollToItem(indexOf(file))
        jumped = Jump(file, list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
    }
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
    /** one line per file header, for screens with little height */
    compactHeaders: Boolean = false,
    header: @Composable () -> Unit,
) {
    val collapsed = pane.collapsed
    val loadedLarge = pane.loadedLarge
    val contexts = pane.contexts
    val revealed = pane.revealed
    fun build() = DiffContent(
        views,
        DiffRows.build(
            views, collapsed, loadedLarge, style.split, style.showWhitespace,
            anchored = { comments[it]?.anchored.orEmpty() }, hasOutdated = { comments[it]?.outdated?.isNotEmpty() == true },
            hasOnFile = { comments[it]?.onFile?.isNotEmpty() == true },
            expansion = images?.let { { v: FileView -> Expansion(contexts[v.path], revealed[v.path].orEmpty()) } },
        ),
    )
    val keys = arrayOf(views, collapsed, loadedLarge, style.split, style.showWhitespace, comments, contexts, revealed, images)
    // a small diff is there at once, a big one must not hold up the frame
    val small = remember(views) { views.sumOf { it.lineCount } <= 3000 }
    val content = if (small) {
        remember(*keys) { build() }.also { built -> SideEffect { if (pane.content !== built) pane.content = built } }
    } else {
        LaunchedEffect(*keys) { pane.content = withContext(Dispatchers.Default) { build() } }
        pane.content
    }
    val scope = rememberCoroutineScope()
    fun expand(view: FileView, hunk: Int) {
        val add = { pane.revealed = pane.revealed + (view.path to (pane.revealed[view.path].orEmpty().let { it + (hunk to (it[hunk] ?: 0) + Gaps.STEP) })) }
        if (view.path in pane.contexts) { add(); return }
        val source = images ?: return
        if (view.path in pane.loadingContext) return
        pane.loadingContext = pane.loadingContext + view.path
        scope.launch {
            val text = PullsData.quietly { source.newText(view.file) }
            pane.loadingContext = pane.loadingContext - view.path
            if (text == null) { Snacks.show(Snack(R.string.pulls_context_failed)); return@launch }
            val lines = withContext(Dispatchers.Default) { Diff.fileLines(text) }
            pane.contexts = pane.contexts + (view.path to lines)
            add()
            pane.contextTokens = pane.contextTokens + (view.path to withContext(Dispatchers.Default) { DiffHighlight.of(view.path, lines) })
        }
    }
    val highlight = ReposSettings.state.collectAsStateWithLifecycle().value.highlight
    if (highlight) LaunchedEffect(pane, content) {
        // what is on screen first, then the file after it
        snapshotFlow { pane.list.layoutInfo.visibleItemsInfo.mapNotNull { content.rows.getOrNull(it.index - 1)?.file }.distinct() }.collect { visible ->
            for (file in visible + ((visible.maxOrNull() ?: return@collect) + 1)) {
                val view = content.views.getOrNull(file) ?: continue
                if (view.path in pane.tokens || view.path in pane.collapsed || (view.large && view.path !in pane.loadedLarge)) continue
                val tokens = withContext(Dispatchers.Default) { DiffHighlight.of(view) }
                pane.tokens = pane.tokens + (view.path to tokens)
            }
        }
    }
    val colors = diffColors()
    // always the app's own colours, the code sits on the app's background here
    val code = codeColors(SyntaxTheme.APP)
    LazyColumn(modifier, state = pane.list, contentPadding = contentPadding) {
        item(key = "top", contentType = "top") { header() }
        content.views.forEachIndexed { file, view ->
            val start = content.starts[file]
            stickyHeader(key = content.rows[start].key, contentType = "header") {
                FileHeader(view, view.path !in pane.collapsed, actions, comments[view.path], compactHeaders, onToggle = { pane.toggle(view.path) }, onWeb = { onWeb(view) }) { viewed ->
                    actions?.onViewed?.invoke(view.file, viewed)
                    // viewed files fold away like on GitHub
                    pane.collapsed = if (viewed) pane.collapsed + view.path else pane.collapsed - view.path
                }
            }
            items(content.end(file) - start - 1, key = { content.rows[start + 1 + it].key }, contentType = { content.rows[start + 1 + it]::class }) { i ->
                // folding moves the rest, so the list doesn't jump
                Box(if (small) Modifier.animateItem() else Modifier) {
                    val scroll = pane.scrolls.getOrPut(view.path) { ScrollState(0) }
                    val here = comments[view.path]
                    when (val row = content.rows[start + 1 + i]) {
                        is DiffRow.Header -> Unit
                        is DiffRow.Notice -> Notice(view, row.large, images, onLoad = { pane.loadedLarge = pane.loadedLarge + view.path }, onWeb = { onWeb(view) })
                        is DiffRow.OnFile -> LineComments(here?.onFile.orEmpty(), emptyList(), actions)
                        is DiffRow.Outdated -> OutdatedThreads(here?.outdated.orEmpty(), actions)
                        is DiffRow.HunkHeader -> HunkHeader(view.hunks[row.hunk], colors, style)
                        is DiffRow.Whitespace -> Hint(stringResource(R.string.pulls_whitespace_hidden), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        is DiffRow.Unified -> UnifiedLine(view, row.line, pane.tokens[view.path]?.get(row.line.index), style, colors, code, scroll, actions)
                        is DiffRow.Split -> SplitLine(view, row.pair, { pane.tokens[view.path]?.get(it.index) }, style, colors, code, scroll, actions)
                        is DiffRow.Comments -> LineComments(here?.threads?.get(row.line).orEmpty(), here?.drafts?.get(row.line).orEmpty(), actions)
                        is DiffRow.End -> Spacer(Modifier.height(12.dp))
                        is DiffRow.Expand -> ExpandRow(row.remaining, view.path in pane.loadingContext, colors) { expand(view, row.hunk) }
                        is DiffRow.Extra -> {
                            val tokens = pane.contextTokens[view.path]?.getOrNull((row.line.newNumber ?: 0) - 1)
                            if (style.split) SplitLine(view, SplitRow(row.line, row.line), { tokens }, style, colors, code, scroll, null)
                            else UnifiedLine(view, row.line, tokens, style, colors, code, scroll, null)
                        }
                    }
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
    compact: Boolean,
    onToggle: () -> Unit,
    onWeb: () -> Unit,
    onViewed: (Boolean) -> Unit,
) {
    val file = view.file
    val states = LocalStateColors.current
    val turn by animateFloatAsState(if (expanded) 0f else -90f, label = "chevron")
    var menu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val place = if (file.previousFilename != null) stringResource(R.string.pulls_renamed_from, file.previousFilename) else file.filename.substringBeforeLast('/', "")
    val name = @Composable { modifier: Modifier ->
        Text(file.filename.substringAfterLast('/'), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, modifier = modifier)
    }
    val details = @Composable { modifier: Modifier ->
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Text("+${file.additions}", style = MaterialTheme.typography.labelSmall, color = states.open, fontFamily = CodeFont)
            Text(" −${file.deletions}", style = MaterialTheme.typography.labelSmall, color = states.closed, fontFamily = CodeFont)
            val count = comments?.count ?: 0
            if (count > 0) {
                Icon(TentakoIcons.Discussion, null, Modifier.padding(start = 8.dp).size(14.dp), tint = muted)
                Text(" $count", style = MaterialTheme.typography.labelSmall, color = muted)
            }
            if (place.isNotEmpty()) Text(
                place, style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1, overflow = TextOverflow.StartEllipsis,
                modifier = Modifier.padding(start = 8.dp).weight(1f, fill = false),
            )
        }
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        BoxWithConstraints {
            // the name comes first: without room for the word the box stays alone
            val roomy = maxWidth / LocalDensity.current.fontScale >= 340.dp
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(if (expanded) R.string.pulls_collapse else R.string.pulls_expand), onClick = onToggle)
                        .heightIn(min = if (compact) 40.dp else 52.dp).padding(start = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.rotate(turn), tint = muted)
                    StatusBadge(file.status)
                    if (compact) Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        name(Modifier.padding(start = 8.dp).weight(1f, fill = false))
                        details(Modifier.padding(start = 12.dp).weight(1f, fill = false))
                    } else Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        name(Modifier)
                        details(Modifier)
                    }
                    if (actions != null) {
                        val viewed = actions.isViewed(file)
                        val label = stringResource(R.string.pulls_viewed)
                        Row(
                            Modifier.padding(start = 4.dp).clip(RoundedCornerShape(8.dp)).toggleable(viewed, role = Role.Checkbox, onValueChange = onViewed)
                                .semantics { if (!roomy) contentDescription = label }.heightIn(min = if (compact) 40.dp else 48.dp).padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(viewed, onCheckedChange = null, Modifier.size(20.dp))
                            if (roomy) Text(label, style = MaterialTheme.typography.labelMedium, color = muted, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }, Modifier.size(width = 40.dp, height = if (compact) 40.dp else 48.dp)) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more), tint = muted) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.pulls_copy_path)) }, onClick = { menu = false; copy(context, file.filename) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.open_in_web)) }, onClick = { menu = false; onWeb() })
                        }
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
        // a sign in a box, it doesn't grow with the text
        val size = with(LocalDensity.current) { 12.dp.toSp() }
        Text(sign, color = color, fontSize = size, lineHeight = size, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { contentDescription = description })
    }
}

@Composable
private fun ExpandRow(remaining: Int?, loading: Boolean, colors: DiffColors, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().background(colors.hunk).clickable(enabled = !loading, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        else Icon(TentakoIcons.Unfold, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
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

private fun lineText(line: DiffLine, range: IntRange?, tokens: List<Token>?, tabWidth: Int, word: Color, code: CodeColors): AnnotatedString {
    val shown = Diff.shown(line.text, tabWidth)
    if ((range == null || range.isEmpty()) && tokens.isNullOrEmpty()) return AnnotatedString(shown)
    val columns = DiffHighlight.columns(line.text.take(Diff.LONGEST), tabWidth)
    fun at(position: Int) = columns[position.coerceIn(0, columns.lastIndex)]
    return buildAnnotatedString {
        append(shown)
        tokens?.forEach { t -> addStyle(code.of(t.type), at(t.start), at(t.end)) }
        if (range != null && !range.isEmpty()) addStyle(SpanStyle(background = word), at(range.first), at(range.last + 1))
    }
}

private fun lineBackground(line: DiffLine?, colors: DiffColors, gutter: Boolean): Color = when (line?.kind) {
    LineKind.ADDED -> if (gutter) colors.addGutter else colors.add
    LineKind.DELETED -> if (gutter) colors.delGutter else colors.del
    else -> Color.Transparent
}

@Composable
private fun Modifier.lineTaps(view: FileView, line: DiffLine?, actions: DiffActions?, gutter: Dp): Modifier {
    if (actions == null || !actions.canWrite || line == null || !line.commentable) return this
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val comment = stringResource(R.string.pulls_comment_line)
    // where the finger went down, a click from a screen reader has no place
    val down = remember { floatArrayOf(Float.MAX_VALUE) }
    return this.pointerInput(Unit) {
        awaitEachGesture { down[0] = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position.x }
    }.semantics { customActions = listOf(CustomAccessibilityAction(comment) { actions.onGutter(view, line); true }) }.combinedClickable(
        onClickLabel = stringResource(R.string.pulls_select_lines),
        onLongClickLabel = stringResource(R.string.pulls_select_lines),
        onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            actions.onLongLine(view, line)
        },
        onClick = {
            val x = down[0]
            down[0] = Float.MAX_VALUE
            if (x < with(density) { gutter.toPx() }) actions.onGutter(view, line) else actions.onLine(view, line)
        },
    )
}

private fun Modifier.selected(selected: Boolean, colors: DiffColors): Modifier = if (!selected) this else drawBehind {
    drawRect(colors.selected)
    drawRect(colors.bar, size = Size(3.dp.toPx(), size.height))
}

@Composable
private fun UnifiedLine(view: FileView, line: DiffLine, tokens: List<Token>?, style: DiffStyle, colors: DiffColors, code: CodeColors, scroll: ScrollState, actions: DiffActions?) {
    val numberWidth = style.numberWidth(view.maxNumber)
    val selected = actions?.selection?.covers(view.path, line) == true
    val gutter = lineBackground(line, colors, gutter = true)
    val text = remember(line, tokens, style.tabWidth, colors, code) { lineText(line, view.changes[line.index], tokens, style.tabWidth, if (line.kind == LineKind.ADDED) colors.addWord else colors.delWord, code) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().background(lineBackground(line, colors, gutter = false))
            .drawBehind { drawRect(gutter, Offset.Zero, Size((numberWidth * 2).toPx(), size.height)) }
            .selected(selected, colors).lineTaps(view, line, actions, numberWidth * 2 + style.charWidth * 2),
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
private fun SplitLine(view: FileView, pair: SplitRow, tokens: (DiffLine) -> List<Token>?, style: DiffStyle, colors: DiffColors, code: CodeColors, scroll: ScrollState, actions: DiffActions?) {
    // a wrapped line makes both sides tall
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Half(view, pair.left, Side.LEFT, pair.left?.let(tokens), style, colors, code, scroll, actions, Modifier.weight(1f).fillMaxHeight())
        Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
        Half(view, pair.right, Side.RIGHT, pair.right?.let(tokens), style, colors, code, scroll, actions, Modifier.weight(1f).fillMaxHeight())
    }
}

@Composable
private fun Half(view: FileView, line: DiffLine?, side: Side, tokens: List<Token>?, style: DiffStyle, colors: DiffColors, code: CodeColors, scroll: ScrollState, actions: DiffActions?, modifier: Modifier) {
    val numberWidth = style.numberWidth(view.maxNumber)
    // context lines: only the right side starts a comment, same as GitHub
    val shown = if (line?.kind == LineKind.CONTEXT && side == Side.LEFT) null else line
    val selected = shown != null && actions?.selection?.covers(view.path, shown) == true
    val empty = line == null
    val gutter = lineBackground(line, colors, gutter = true)
    val word = if (line?.kind == LineKind.ADDED) colors.addWord else colors.delWord
    val text = remember(line, tokens, style.tabWidth, colors, code) { line?.let { lineText(it, view.changes[it.index], tokens, style.tabWidth, word, code) } ?: AnnotatedString("") }
    val emptyColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
    Row(
        modifier.background(if (empty) emptyColor else lineBackground(line, colors, gutter = false))
            .drawBehind { if (!empty) drawRect(gutter, Offset.Zero, Size(numberWidth.toPx(), size.height)) }
            .selected(selected, colors).lineTaps(view, shown ?: line?.takeIf { side == Side.LEFT && it.kind == LineKind.CONTEXT }, actions, numberWidth),
    ) {
        if (line == null) {
            Spacer(Modifier.height(style.lineHeight))
            return@Row
        }
        if (line.kind == LineKind.NOTE) {
            Text(line.text, style = style.text, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = numberWidth))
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
            Text(text, style = style.text, color = color, softWrap = false, maxLines = 1, modifier = Modifier.width(style.codeWidth(view.columns)))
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
            images != null && images.pictures && IMAGE.matches(file.filename) -> ImageDiff(file, images)
            file.status == FileStatus.RENAMED && file.additions == 0 && file.deletions == 0 -> Hint(stringResource(R.string.pulls_renamed_only))
            file.additions == 0 && file.deletions == 0 && file.sha == EMPTY_BLOB -> Hint(stringResource(R.string.pulls_empty_file))
            else -> {
                Hint(stringResource(R.string.pulls_no_patch))
                TextButton(onClick = onWeb) { Text(stringResource(R.string.open_in_web)) }
            }
        }
    }
}

/** git's name for a file without content */
private const val EMPTY_BLOB = "e69de29bb2d1d6434b8b29ae775ad8c2e48c5391"

@Composable
private fun ImageDiff(file: FileChange, images: ImageSource) {
    val context = LocalContext.current
    val svg = file.filename.endsWith(".svg", ignoreCase = true)
    fun request(url: String) = ImageRequest.Builder(context).data(url).apply { if (svg) decoderFactory(SvgPictures()) }.build()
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
                        if (open) "" else "${thread.root.author}: ${plainText(thread.root.body, 120)}",
                        style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 4.dp),
                    )
                    Icon(Icons.Filled.KeyboardArrowDown, stringResource(if (open) R.string.pulls_collapse else R.string.pulls_expand), Modifier.rotate(if (open) 180f else 0f))
                }
            }
            AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column {
                    if (showHunk && thread.root.diffHunk.isNotBlank()) {
                        Text(
                            thread.root.diffHunk.lines().takeLast(4).joinToString("\n") { Diff.shown(it, 4) }, style = TextStyle(fontFamily = CodeFont, fontSize = 11.sp, textDirection = TextDirection.Ltr),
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
                            if (actions == null) MarkdownText(c.body, Modifier.padding(top = 4.dp))
                            else ReviewText(actions.repository, actions.number, c.nodeId, c.author, c.body, comment = true, Modifier.padding(top = 4.dp))
                        }
                    }
                    if (actions != null && actions.canWrite) {
                        Row(Modifier.padding(horizontal = 4.dp)) {
                            TextButton(onClick = { actions.onReply(thread) }) { Text(stringResource(if (actions.replyStarted(thread)) R.string.continue_draft else R.string.pulls_reply)) }
                            if (thread.threadId != null && thread.canResolve) {
                                TextButton(onClick = { actions.onResolve(thread, !thread.resolved) }, enabled = !actions.isResolving(thread)) {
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
private fun DraftCard(draft: DraftComment, actions: DiffActions?) = DraftFrame {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Pill(stringResource(R.string.pulls_pending), checkColor(CheckState.PENDING))
        if (draft.startLine != null) Hint(stringResource(R.string.pulls_lines_range, draft.startLine, draft.line), Modifier.padding(start = 4.dp))
    }
    MarkdownText(draft.body, Modifier.padding(top = 4.dp, end = 8.dp), translate = false)
    if (actions != null) Row {
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { actions.onDeleteDraft(draft) }) { Text(stringResource(R.string.pulls_delete)) }
        TextButton(onClick = { actions.onEditDraft(draft) }) { Text(stringResource(R.string.pulls_edit)) }
    }
}

@Composable
private fun DraftFrame(content: @Composable ColumnScope.() -> Unit) = Surface(
    shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
    border = BorderStroke(1.dp, checkColor(CheckState.PENDING).copy(alpha = 0.6f)), modifier = Modifier.fillMaxWidth(),
) { Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp), content = content) }

/** a pending comment whose line is gone: what it was about, and what can still be done with it */
@Composable
fun StrayDraftCard(draft: DraftComment, actions: DiffActions, onToSummary: () -> Unit) = DraftFrame {
    Pill(stringResource(R.string.pulls_draft_stray), checkColor(CheckState.PENDING))
    Hint("${draft.path.substringAfterLast('/')}:${draft.line}", Modifier.padding(top = 4.dp))
    draft.lines?.let { lines ->
        Text(
            lines.takeLast(3).joinToString("\n") { Diff.shown(it, 4) }, style = TextStyle(fontFamily = CodeFont, fontSize = 11.sp, textDirection = TextDirection.Ltr),
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 6, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp, end = 8.dp).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(8.dp)).padding(8.dp),
        )
    }
    MarkdownText(draft.body, Modifier.padding(top = 4.dp, end = 8.dp), translate = false)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = { actions.onDeleteDraft(draft) }) { Text(stringResource(R.string.pulls_delete)) }
        TextButton(onClick = { actions.onEditDraft(draft) }) { Text(stringResource(R.string.pulls_edit)) }
        TextButton(onClick = onToSummary) { Text(stringResource(R.string.pulls_draft_to_summary)) }
    }
}

@Composable
fun Pill(text: String, color: Color) {
    Surface(color = color.copy(alpha = 0.16f), contentColor = color, shape = CircleShape, modifier = Modifier.padding(end = 4.dp)) {
        Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

@Composable
fun Avatar(login: String, url: String? = null, profile: Boolean = true) =
    io.github.professorengineergit.tentako.features.repos.Avatar(login, url, 22.dp, profile = profile)
