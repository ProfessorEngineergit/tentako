package io.github.professorengineergit.tentako.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.features.people.markdown.MdBlock
import io.github.professorengineergit.tentako.features.repos.Highlighter
import io.github.professorengineergit.tentako.features.repos.ReposSettings
import io.github.professorengineergit.tentako.features.repos.codeColors

private val aliases = mapOf(
    "kotlin" to "kt", "javascript" to "js", "typescript" to "ts", "python" to "py", "ruby" to "rb", "rust" to "rs",
    "shell" to "sh", "console" to "sh", "shellsession" to "sh", "zsh" to "sh", "csharp" to "cs", "c#" to "cs", "c++" to "cpp",
    "objc" to "m", "objective-c" to "m", "golang" to "go", "jsonc" to "jsonc", "json5" to "jsonc", "yml" to "yaml",
    "docker" to "dockerfile", "make" to "makefile", "groovy" to "groovy", "html" to "html", "xml" to "xml", "vue" to "vue",
)

/** fenced code: github colours, scrolls sideways, copy button */
@Composable
fun CodeBlock(block: MdBlock.Code) {
    val settings by ReposSettings.state.collectAsStateWithLifecycle()
    val base = codeColors(settings.theme)
    // on the app theme the block would melt into the page
    val surface = MaterialTheme.colorScheme.surface
    val colors = if (base.background == surface) base.copy(background = MaterialTheme.colorScheme.surfaceContainerLow) else base
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val copied = stringResource(R.string.md_code_copied)
    val text = remember(block, colors) {
        val name = aliases[block.language] ?: block.language
        val language = if (name.isEmpty()) null else Highlighter.languageFor(if (name == "dockerfile" || name == "makefile") name else "x.$name")
        if (language == null) AnnotatedString(block.code)
        else {
            val tokens = runCatching { Highlighter.tokenize(block.code, language) }.getOrDefault(emptyList())
            buildAnnotatedString {
                append(block.code)
                tokens.forEach { t -> if (t.end <= block.code.length) addStyle(colors.of(t.type), t.start, t.end) }
            }
        }
    }
    Surface(color = colors.background, contentColor = colors.text, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        val scroll = rememberScrollState()
        // the button has its own column, on top of the code it hid the end of lines
        Row(verticalAlignment = Alignment.Top) {
            Text(
                text, style = TextStyle(fontFamily = CodeFont, fontSize = 13.sp, lineHeight = 19.sp), softWrap = false,
                modifier = Modifier.weight(1f).fadingInto(colors.background, scroll).horizontalScroll(scroll).padding(horizontal = 14.dp, vertical = 12.dp),
            )
            IconButton(
                onClick = {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("code", block.code))
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    // android 13+ shows its own confirmation
                    if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(context, copied, android.widget.Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.size(44.dp),
            ) { Icon(TentakoIcons.Copy, stringResource(R.string.md_copy_code), tint = colors.lineNumber, modifier = Modifier.size(18.dp)) }
        }
    }
}

/** columns as wide as their text (within limits), not a fixed width per column */
@Composable
fun MdTable(block: MdBlock.Table) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // measured bold and a bit large so words never split mid-way
    val body = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
    val columns = block.header.size
    val widths = remember(block, body, density) {
        val plain = Regex("!\\[[^\\]]{0,500}+]\\([^)]{0,2000}+\\)|<[^<>]+>|[*_`~]|\\[([^\\]]{0,500}+)]\\([^)]{0,2000}+\\)")
        val formula = Regex("!\\[([^\\]]{0,500}+)]\\(math:[^)]{0,2000}+\\)")
        List(columns) { c ->
            val cells = (listOf(block.header[c]) + block.rows.map { it.getOrElse(c) { "" } }).map { formula.replace(it) { m -> m.groupValues[1] } }
            // the longest texts decide, measuring each of a thousand cells takes a while
            val widest = cells.sortedByDescending { it.length }.take(12).maxOf { cell ->
                val images = Regex("!\\[").findAll(cell).count()
                val parts = cell.split("<br>")
                parts.maxOf { part ->
                    val t = plain.replace(part) { m -> m.groupValues.getOrNull(1).orEmpty() }.trim()
                    if (t.isEmpty()) 0 else measurer.measure(t.take(80), body, softWrap = false).size.width
                } + with(density) { (images * 28).dp.roundToPx() }
            }
            with(density) { (widest.toDp() + 32.dp).coerceIn(56.dp, 300.dp) }
        }
    }
    val line = MaterialTheme.colorScheme.outlineVariant
    Surface(
        shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, line), modifier = Modifier.widthIn(max = 2000.dp),
    ) {
        val scroll = rememberScrollState()
        Column(Modifier.fadingInto(MaterialTheme.colorScheme.surface, scroll).horizontalScroll(scroll)) {
            TableRow(block.header, widths, block.align, header = true)
            var all by androidx.compose.runtime.saveable.rememberSaveable(block.rows.size) { androidx.compose.runtime.mutableStateOf(block.rows.size <= 80) }
            block.rows.take(if (all) block.rows.size else 60).forEachIndexed { i, row ->
                HorizontalDivider(Modifier.width(widths.fold(0.dp) { a, b -> a + b }), color = line)
                TableRow(row, widths, block.align, header = false, stripe = i % 2 == 1)
            }
            if (!all) androidx.compose.material3.TextButton(onClick = { all = true }, modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(stringResource(R.string.people_show_more))
            }
        }
    }
}

/** without any of these a cell is just text */
private const val MARKUP = "*_`~[]<>&\\!#:|\n"

@Composable
private fun TableRow(cells: List<String>, widths: List<androidx.compose.ui.unit.Dp>, align: List<Char>, header: Boolean, stripe: Boolean = false) {
    val bg = when {
        header -> MaterialTheme.colorScheme.surfaceContainerHigh
        stripe -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surface
    }
    Row(Modifier.background(bg), verticalAlignment = Alignment.Top) {
        widths.forEachIndexed { c, w ->
            val raw = cells.getOrElse(c) { "" }.replace("<br>", "  \n")
            val text = if (header && raw.isNotBlank()) "**$raw**" else raw
            val alignment = when (align.getOrElse(c) { 'l' }) { 'c' -> Alignment.TopCenter; 'r' -> Alignment.TopEnd; else -> Alignment.TopStart }
            Box(Modifier.width(w).padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = alignment) {
                when {
                    text.isBlank() -> Unit
                    raw.none { it in MARKUP } -> Text(
                        raw, style = MaterialTheme.typography.bodyLarge, fontWeight = if (header) FontWeight.Bold else null,
                        modifier = Modifier.padding(vertical = 2.dp),
                        textAlign = when (alignment) { Alignment.TopCenter -> TextAlign.Center; Alignment.TopEnd -> TextAlign.End; else -> null },
                    )
                    else -> PlainMarkdown(text, align = when (alignment) { Alignment.TopCenter -> TextAlign.Center; Alignment.TopEnd -> TextAlign.End; else -> null })
                }
            }
        }
    }
}
