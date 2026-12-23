package io.github.professorengineergit.tentako.features.repos

import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import io.github.professorengineergit.tentako.ui.listEnd
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import io.github.professorengineergit.tentako.ui.CodeFont
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.isDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// GitHub's code colours (Primer "prettylights")
@Immutable
data class CodeColors(
    val background: Color, val text: Color, val lineNumber: Color, val selected: Color, val match: Color, val current: Color,
    val keyword: Color, val string: Color, val comment: Color, val number: Color, val type: Color, val meta: Color,
    val tag: Color, val attribute: Color, val property: Color,
) {
    fun of(kind: TokenType): SpanStyle = when (kind) {
        TokenType.KEYWORD -> SpanStyle(color = keyword)
        TokenType.STRING -> SpanStyle(color = string)
        TokenType.COMMENT -> SpanStyle(color = comment, fontStyle = FontStyle.Italic)
        TokenType.NUMBER -> SpanStyle(color = number)
        TokenType.TYPE -> SpanStyle(color = type)
        TokenType.META -> SpanStyle(color = meta)
        TokenType.TAG -> SpanStyle(color = tag)
        TokenType.ATTRIBUTE -> SpanStyle(color = attribute)
        TokenType.PROPERTY -> SpanStyle(color = property)
    }

    companion object {
        val Light = CodeColors(
            Color.White, Color(0xFF1F2328), Color(0xFF8C959F), Color(0x33E3B341), Color(0x40FFD33D), Color(0xFFFFB000),
            Color(0xFFCF222E), Color(0xFF0A3069), Color(0xFF59636E), Color(0xFF0550AE), Color(0xFF953800), Color(0xFF8250DF),
            Color(0xFF116329), Color(0xFF0550AE), Color(0xFF0550AE),
        )
        val Dark = CodeColors(
            Color(0xFF0D1117), Color(0xFFE6EDF3), Color(0xFF6E7681), Color(0x33E3B341), Color(0x40BB800A), Color(0xFFBB800A),
            Color(0xFFFF7B72), Color(0xFFA5D6FF), Color(0xFF8B949E), Color(0xFF79C0FF), Color(0xFFFFA657), Color(0xFFD2A8FF),
            Color(0xFF7EE787), Color(0xFF79C0FF), Color(0xFF79C0FF),
        )
    }
}

@Composable
fun codeColors(theme: SyntaxTheme): CodeColors {
    val dark = isDark(LocalSettings.current, isSystemInDarkTheme())
    return when (theme) {
        SyntaxTheme.GITHUB_LIGHT -> CodeColors.Light
        SyntaxTheme.GITHUB_DARK -> CodeColors.Dark
        SyntaxTheme.APP -> {
            val scheme = MaterialTheme.colorScheme
            (if (dark) CodeColors.Dark else CodeColors.Light).copy(background = scheme.surface, text = scheme.onSurface, lineNumber = scheme.onSurfaceVariant.copy(alpha = 0.7f))
        }
    }
}

class PreparedCode(val lines: List<String>, val tokens: List<List<Token>>?, val longest: Int)

// off the main thread
suspend fun prepareCode(text: String, fileName: String, tabWidth: Int, highlight: Boolean): PreparedCode = withContext(Dispatchers.Default) {
    val expanded = CodeText.expandTabs(text, tabWidth)
    val lines = CodeText.lines(expanded)
    val language = if (highlight && expanded.length <= CodeText.HIGHLIGHT_LIMIT) Highlighter.languageFor(fileName) else null
    val tokens = language?.let { CodeText.tokensPerLine(expanded, Highlighter.tokenize(expanded, it)) }
    PreparedCode(lines, tokens, lines.maxOfOrNull { it.length } ?: 0)
}

// line numbers stay put on horizontal scroll; pinch changes font size
@Composable
fun CodeView(
    code: PreparedCode,
    settings: CodeSettings,
    colors: CodeColors,
    listState: LazyListState,
    selection: LineRange?,
    matches: List<CodeText.Match>,
    currentMatch: Int,
    onLineClick: (Int) -> Unit,
    onLineLongClick: (Int) -> Unit,
    onZoom: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var size by remember(settings.fontSize) { mutableFloatStateOf(settings.fontSize.toFloat()) }
    val fontSize = size.sp
    val style = TextStyle(fontFamily = CodeFont, fontSize = fontSize, lineHeight = fontSize * 1.45f, color = colors.text)
    val wrap = settings.wrap || code.longest > CodeText.WIDE_LINE
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val charWidth = remember(size) { with(density) { measurer.measure("M", style).size.width.toDp() } }
    val digits = code.lines.size.toString().length
    val numberWidth = if (settings.lineNumbers) charWidth * (digits + 2) else 0.dp
    val contentWidth = numberWidth + charWidth * (code.longest + 2) + 16.dp
    val horizontal = rememberScrollState()
    // the lines alone don't bring a match far to the right into view
    LaunchedEffect(matches, currentMatch, wrap) {
        val match = matches.getOrNull(currentMatch)
        if (wrap || match == null) return@LaunchedEffect
        val view = snapshotFlow { horizontal.viewportSize }.first { it > 0 }
        with(density) {
            val text = (numberWidth + 4.dp).toPx()
            CodeText.sideways(horizontal.value, view, numberWidth.roundToPx(), (text + charWidth.toPx() * match.start).toInt(), (text + charWidth.toPx() * match.end).toInt())
        }?.let { horizontal.animateScrollTo(it) }
    }
    val matchesByLine = remember(matches) { matches.withIndex().groupBy { it.value.line } }

    Box(
        modifier.fillMaxSize().background(colors.background)
            .pointerInput(Unit) {
                // pinch to zoom, one finger stays scrolling
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var zoomed = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2) {
                            val zoom = event.calculateZoom()
                            if (zoom != 1f) {
                                size = (size * zoom).coerceIn(CodeSettings.MIN_FONT.toFloat(), CodeSettings.MAX_FONT.toFloat())
                                zoomed = true
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    if (zoomed) onZoom(size.toInt())
                }
            }
            .then(if (wrap) Modifier else Modifier.horizontalScroll(horizontal)),
    ) {
        LazyColumn(state = listState, contentPadding = listEnd(), modifier = if (wrap) Modifier.fillMaxSize() else Modifier.width(contentWidth).fillMaxHeight()) {
            items(code.lines.size, key = { it }) { index ->
                val selected = selection != null && index + 1 in selection.first..selection.last
                val text = remember(code, index, matchesByLine[index], currentMatch, colors) {
                    lineText(code.lines[index], code.tokens?.getOrNull(index), matchesByLine[index], currentMatch, colors)
                }
                Row(
                    Modifier.fillMaxWidth().background(if (selected) colors.selected else Color.Transparent)
                        .combinedClickable(onClick = { onLineClick(index + 1) }, onLongClick = { onLineLongClick(index + 1) }),
                ) {
                    if (settings.lineNumbers) {
                        Text(
                            "${index + 1}", style = style.copy(color = colors.lineNumber, textAlign = TextAlign.End),
                            modifier = Modifier.zIndex(1f).offset { IntOffset(if (wrap) 0 else horizontal.value, 0) }
                                .background(if (selected) colors.selected.compositeOver(colors.background) else colors.background)
                                .width(numberWidth).padding(end = charWidth),
                        )
                    }
                    Text(text, style = style, softWrap = wrap, modifier = Modifier.padding(start = 4.dp, end = 12.dp).semantics { contentDescription = code.lines[index] })
                }
            }
        }
    }
}

private fun Color.compositeOver(background: Color): Color {
    val a = alpha
    return Color(red * a + background.red * (1 - a), green * a + background.green * (1 - a), blue * a + background.blue * (1 - a), 1f)
}

private fun lineText(line: String, tokens: List<Token>?, matches: List<IndexedValue<CodeText.Match>>?, current: Int, colors: CodeColors): AnnotatedString =
    buildAnnotatedString {
        append(line)
        tokens?.forEach { t -> if (t.end <= line.length) addStyle(colors.of(t.type), t.start, t.end) }
        matches?.forEach { (i, m) ->
            if (m.end <= line.length) {
                addStyle(SpanStyle(background = if (i == current) colors.current else colors.match, fontWeight = if (i == current) FontWeight.Bold else null), m.start, m.end)
            }
        }
    }

@Composable
fun ScrollToLine(listState: LazyListState, line: Int?) {
    var done by remember { mutableStateOf(false) }
    LaunchedEffect(line) {
        if (line != null && !done) {
            listState.scrollToItem((line - 4).coerceAtLeast(0))
            done = true
        }
    }
}
