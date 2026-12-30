package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.features.translate.translationKey
import io.github.professorengineergit.tentako.features.translate.Translations
import io.github.professorengineergit.tentako.features.translate.TranslateLine
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Checkbox
import com.mikepenz.markdown.compose.elements.MarkdownCheckBox
import com.mikepenz.markdown.compose.components.markdownComponents
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikepenz.markdown.compose.MarkdownElement
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.ImageData
import com.mikepenz.markdown.model.ImageTransformer
import com.mikepenz.markdown.model.PlaceholderConfig
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.model.markdownAnnotatorConfig
import com.mikepenz.markdown.model.markdownDimens
import com.mikepenz.markdown.model.rememberMarkdownState
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.features.issues.TaskItem
import io.github.professorengineergit.tentako.features.issues.TaskList
import io.github.professorengineergit.tentako.features.people.PeopleSettings
import io.github.professorengineergit.tentako.features.people.markdown.AlertKind
import io.github.professorengineergit.tentako.features.people.markdown.Diagram
import io.github.professorengineergit.tentako.features.people.markdown.InlineSize
import io.github.professorengineergit.tentako.features.people.markdown.MarkdownImages
import io.github.professorengineergit.tentako.features.people.markdown.InlineMath
import io.github.professorengineergit.tentako.features.people.markdown.MathBlock
import io.github.professorengineergit.tentako.features.people.markdown.MdBlock
import io.github.professorengineergit.tentako.features.people.markdown.MdOptions
import io.github.professorengineergit.tentako.features.people.markdown.Mermaid
import io.github.professorengineergit.tentako.features.people.markdown.MermaidView
import io.github.professorengineergit.tentako.features.people.markdown.PictureSizes
import io.github.professorengineergit.tentako.features.people.markdown.RichMarkdown
import io.github.professorengineergit.tentako.features.people.markdown.SizedPainter
import io.github.professorengineergit.tentako.features.people.markdown.ownSize
import io.github.professorengineergit.tentako.features.people.markdown.pictureRequest
import io.github.professorengineergit.tentako.features.people.markdown.pictureSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.intellij.markdown.MarkdownElementTypes

/** makes the boxes of a text tappable. [tasks] are those of the text as written, [waiting] the ones on their way */
class Ticks internal constructor(internal val tasks: List<TaskItem>, val waiting: Set<Int>, val toggle: (index: Int) -> Unit)

/** [from] = number of the first box of a piece of the text */
private class Boxes(val ticks: Ticks, val from: Int = 0)

private val LocalBoxes = androidx.compose.runtime.compositionLocalOf<Boxes?> { null }

private fun texts(blocks: List<MdBlock>): List<MdBlock.Text> = blocks.flatMap {
    when (it) {
        is MdBlock.Text -> listOf(it)
        is MdBlock.Alert -> texts(it.blocks)
        is MdBlock.Details -> texts(it.blocks)
        else -> emptyList()
    }
}

/** false if the boxes on the screen are not the ones of the text as written, a tap could hit the wrong one */
internal fun sameBoxes(blocks: List<MdBlock>, tasks: List<TaskItem>): Boolean =
    texts(blocks).flatMap { TaskList.of(it.markdown) }.map { it.done } == tasks.map { it.done }

// for #123 links
val LocalMarkdownRepository = androidx.compose.runtime.compositionLocalOf<String?> { null }

/** parsed texts, so a comment that scrolls back in is there at once */
private object ParsedTexts {
    private data class Key(val markdown: String, val options: MdOptions)

    private val cache = object : android.util.LruCache<Key, List<MdBlock>>(1_500_000) {
        override fun sizeOf(key: Key, value: List<MdBlock>) = key.markdown.length + 200
    }

    fun cached(markdown: String, options: MdOptions): List<MdBlock>? = cache.get(Key(markdown, options))

    fun parse(markdown: String, options: MdOptions): List<MdBlock> = cached(markdown, options)
        ?: (if (RichMarkdown.isPlain(markdown)) listOf(MdBlock.Text(markdown)) else RichMarkdown.parse(markdown, options)).also { cache.put(Key(markdown, options), it) }
}

/** up to here a text is read while the screen is built, longer ones beside it */
private const val SHORT_TEXT = 4_000

/** null for the moment a long text takes */
@Composable
private fun rememberBlocks(markdown: String, options: MdOptions): List<MdBlock>? {
    var blocks by remember(markdown, options) {
        mutableStateOf(if (markdown.length <= SHORT_TEXT) ParsedTexts.parse(markdown, options) else ParsedTexts.cached(markdown, options))
    }
    LaunchedEffect(markdown, options) {
        if (blocks == null) blocks = withContext(Dispatchers.Default) { ParsedTexts.parse(markdown, options) }
    }
    // a tick changes one letter, the text must not vanish for it
    var last by remember { mutableStateOf<Pair<Int, List<MdBlock>>?>(null) }
    SideEffect { blocks?.let { if (last?.second !== it) last = markdown.length to it } }
    return blocks ?: last?.takeIf { it.first == markdown.length }?.second
}

/** false inside a file, where only an empty line ends a line. In everything people write on GitHub each one counts */
private val LocalBreaks = androidx.compose.runtime.compositionLocalOf { true }

/** a README, a wiki page or another .md file */
@Composable
fun MarkdownFile(markdown: String, modifier: Modifier = Modifier, repository: String? = LocalMarkdownRepository.current, title: String? = null, translate: Boolean = true) =
    androidx.compose.runtime.CompositionLocalProvider(LocalBreaks provides false) { MarkdownText(markdown, modifier, repository, title = title, translate = translate) }

/**
 * GFM plus GitHub's extras (alerts, details, Mermaid, math, footnotes, ...). With [repository], `#123` links to its issues/PRs.
 * [title] is translated together with it. [translate] is false for what the reader is writing
 */
@Composable
fun MarkdownText(
    markdown: String, modifier: Modifier = Modifier, repository: String? = LocalMarkdownRepository.current, ticks: Ticks? = null, title: String? = null, translate: Boolean = true,
) {
    if (!translate || !LocalSettings.current.translate) return MarkdownBody(markdown, modifier, repository, ticks)
    val breaks = LocalBreaks.current
    val translated = Translations.of(translationKey(markdown))
    // nobody scrolls through a whole README to find the button
    val above = !breaks || isLong(markdown)
    Column(modifier) {
        if (above) TranslateLine(markdown, title, breaks)
        MarkdownBody(translated ?: markdown, Modifier, repository, ticks.takeIf { translated == null })
        if (!above) TranslateLine(markdown, title, breaks)
    }
}

@Composable
private fun MarkdownBody(markdown: String, modifier: Modifier, repository: String?, ticks: Ticks?) {
    val options by PeopleSettings.state.collectAsStateWithLifecycle()
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val blocks = rememberBlocks(markdown, MdOptions(repository, dark, options.mermaid, options.math, options.smartText))
    if (blocks == null) {
        // about as high as the text will be, so the place in the page is kept
        val lines = remember(markdown) { markdown.length / 50 + markdown.count { it == '\n' } / 2 }
        Spacer(modifier.fillMaxWidth().height((lines * 20).coerceAtMost(20_000).dp))
        return
    }
    val anchors = LocalAnchors.current
    if (anchors != null) DisposableEffect(anchors, blocks) {
        val here = headings(blocks)
        anchors.headings = here
        onDispose { if (anchors.headings === here) anchors.headings = emptyList() }
    }
    val outer = androidx.compose.ui.platform.LocalUriHandler.current
    val handler = remember(anchors, outer) {
        object : androidx.compose.ui.platform.UriHandler {
            // #anchor scrolls within the page
            override fun openUri(uri: String) {
                if (uri.startsWith("#")) anchors?.jump(uri) else outer.openUri(uri)
            }
        }
    }
    val selection = rememberSelectionState()
    LaunchedEffect(selection, markdown) { snapshotFlow { selection.selectedTexts.isNotEmpty() }.collect { if (it) Marked.set(markdown, selection) else Marked.gone(selection) } }
    DisposableEffect(selection) { onDispose { Marked.gone(selection) } }
    // while a new text is still being read the old one stays, but not tappable
    val same = remember(blocks, ticks?.tasks) { ticks != null && sameBoxes(blocks, ticks.tasks) }
    val boxes = if (ticks != null && same) Boxes(ticks) else null
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalUriHandler provides handler, LocalBoxes provides boxes) { SelectionContainer(selection) {
        val only = blocks.singleOrNull() as? MdBlock.Text
        if (only != null) PlainMarkdown(only.markdown, modifier, TextAlign.Center.takeIf { only.center })
        else Blocks(blocks, options.diagramsOnTap, modifier, gradually = true)
    } }
}

/** as high as a line, so a box is level with its text at any font size */
private val boxesOnTheLine = markdownComponents(checkbox = { model ->
    MarkdownCheckBox(model.content, model.node, model.typography.text) { _, modifier ->
        val line = with(LocalDensity.current) { model.typography.text.lineHeight.toDp() }
        val at = model.content.indexOf('[', model.node.startOffset) + 1
        val done = model.content.getOrNull(at)?.lowercaseChar() == 'x'
        val boxes = LocalBoxes.current
        val index = remember(model.content, at, boxes?.from) { TaskList.of(model.content).indexOfFirst { it.at == at }.takeIf { it >= 0 && boxes != null }?.plus(boxes!!.from) }
        val task = index?.let { boxes?.ticks?.tasks?.getOrNull(it) }
        if (boxes == null || task == null) Box(modifier.heightIn(min = line), contentAlignment = Alignment.Center) { Checkbox(done, onCheckedChange = null) }
        else {
            val waiting = index in boxes.ticks.waiting
            val haptic = LocalHapticFeedback.current
            Box(
                modifier.heightIn(min = line).semantics { contentDescription = task.text }.toggleable(done != waiting, enabled = !waiting, role = Role.Checkbox) {
                    haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    boxes.ticks.toggle(index)
                },
                contentAlignment = Alignment.Center,
            ) { Checkbox(done != waiting, onCheckedChange = null) }
        }
    }
})

@Composable
internal fun PlainMarkdown(content: String, modifier: Modifier = Modifier, align: TextAlign? = null) {
    val type = MaterialTheme.typography
    val load = io.github.professorengineergit.tentako.features.repos.imagesAllowed()
    val shown = remember(content, load) { if (load) content else RichMarkdown.imagesAsLinks(content) }
    val links = remember(shown) { RichMarkdown.imageLinks(shown) }
    fun TextStyle.placed() = if (align != null) copy(textAlign = align) else this
    val code = type.bodyMedium.copy(fontFamily = CodeFont)
    val codeSpan = SpanStyle(fontFamily = CodeFont, fontSize = 0.88.em, background = MaterialTheme.colorScheme.surfaceContainerHigh)
    // the library leaves out whatever looks like a tag, also inside `code`
    val breaks = LocalBreaks.current
    val annotator = remember(codeSpan, breaks) {
        markdownAnnotator(markdownAnnotatorConfig(eolAsNewLine = breaks)) { text, node ->
            if (node.type == MarkdownElementTypes.CODE_SPAN) {
                withStyle(codeSpan) { append("\u00A0" + RichMarkdown.codeSpanText(text.substring(node.startOffset, node.endOffset)) + "\u00A0") }
                true
            } else false
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalImageLinks provides links) { Markdown(
        // short texts at once: the page would jump when they come in later
        markdownState = rememberMarkdownState(shown, retainState = true, immediate = shown.length <= SHORT_TEXT),
        imageTransformer = InlinePictures,
        annotator = annotator,
        typography = markdownTypography(
            // never smaller than the text below them
            h1 = type.titleLarge.copy(fontWeight = FontWeight.SemiBold).placed(), h2 = type.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold).placed(),
            h3 = type.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold).placed(), h4 = type.bodyLarge.copy(fontWeight = FontWeight.SemiBold).placed(),
            h5 = type.bodyLarge.copy(fontWeight = FontWeight.SemiBold).placed(), h6 = type.bodyLarge.copy(fontWeight = FontWeight.SemiBold).placed(),
            text = type.bodyLarge.placed(), paragraph = type.bodyLarge.placed(), code = code, inlineCode = code,
            textLink = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)),
        ),
        components = boxesOnTheLine,
        // narrower than the library default so 3-4 columns fit a phone; wider tables scroll
        dimens = markdownDimens(tableCellWidth = 104.dp, tableCellPadding = 12.dp),
        modifier = modifier.fillMaxWidth(),
        success = { state, components, inner ->
            Column(inner, horizontalAlignment = when (align) { TextAlign.Center -> Alignment.CenterHorizontally; TextAlign.End -> Alignment.End; else -> Alignment.Start }) {
                state.node.children.forEach { MarkdownElement(it, components, state.content) }
            }
        },
    ) }
}

data class Heading(val title: String, val level: Int, val id: String)

private val headingLink = Regex("""!?\[([^\]]{0,500}+)]\([^)]{0,2000}+\)""")
private val headingTag = Regex("<[^<>]+>")

/** what a table of contents lists, without what is folded away or quoted */
internal fun headings(blocks: List<MdBlock>): List<Heading> = blocks.mapNotNull { block ->
    val id = (block as? MdBlock.Text)?.anchor ?: return@mapNotNull null
    val line = block.markdown.lineSequence().first().trim()
    val title = line.trimStart('#').trim().trimEnd('#').replace(headingLink) { it.groupValues[1] }.replace(headingTag, "").replace("`", "").replace("*", "").trim()
    if (title.isEmpty()) null else Heading(title, line.takeWhile { it == '#' }.length, id)
}

// heading positions for #anchor links
class Anchors(private val scroll: androidx.compose.foundation.ScrollState, private val scope: kotlinx.coroutines.CoroutineScope) {
    private val tops = HashMap<String, Float>()
    var viewportTop = 0f
    var headings by mutableStateOf(emptyList<Heading>())
        internal set
    private var known by mutableIntStateOf(0)

    fun place(id: String, rootY: Float) { if (tops.put(id, rootY) == null) known++ }

    /** the text has come into view, on some pages other things stand above it */
    fun reached(): Boolean {
        val top = headings.firstOrNull()?.takeIf { known > 0 && scroll.value >= 0 }?.let { tops[it.id] } ?: return false
        return top < viewportTop + scroll.viewportSize * 0.7f
    }

    /** the heading of what is at the top of the page now */
    fun current(): String? = headings.lastOrNull { h -> tops[h.id]?.let { it <= viewportTop + 24f } == true }?.id

    fun jump(fragment: String): Boolean {
        val id = RichMarkdown.fragment(fragment)
        val y = tops[id] ?: return false
        val target = (scroll.value + y - viewportTop - 8f).toInt().coerceIn(0, scroll.maxValue)
        scope.launch { scroll.animateScrollTo(target, androidx.compose.animation.core.spring(0.9f, 300f)) }
        return true
    }
}

val LocalAnchors = androidx.compose.runtime.compositionLocalOf<Anchors?> { null }

@Composable
fun ProvideAnchors(scroll: androidx.compose.foundation.ScrollState, modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val anchors = remember(scroll) { Anchors(scroll, scope) }
    androidx.compose.runtime.CompositionLocalProvider(LocalAnchors provides anchors) {
        Box(modifier.onGloballyPositioned { anchors.viewportTop = it.positionInRoot().y }) { content() }
    }
}

/** fewer are found by scrolling */
private const val MIN_HEADINGS = 4

/** the contents of the text and the way back up, over the end of a page inside [ProvideAnchors] */
@Composable
fun androidx.compose.foundation.layout.BoxScope.PageButtons(scroll: androidx.compose.foundation.ScrollState) {
    val anchors = LocalAnchors.current
    var open by rememberSaveable { mutableStateOf(false) }
    val shown by remember(anchors) { derivedStateOf { anchors != null && scroll.maxValue > 0 && anchors.headings.size >= MIN_HEADINGS && anchors.reached() } }
    Box(Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current), contentAlignment = Alignment.BottomEnd) {
        // each has its own place, neither moves when the other comes or goes
        ToTop(scroll, along = shown)
        androidx.compose.animation.AnimatedVisibility(shown, Modifier.padding(start = 16.dp, end = 20.dp, bottom = jumpsHeight()), enter = fadeIn(), exit = fadeOut()) {
            SmallFloatingActionButton(onClick = { open = true }, containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                Icon(RepoIcons.Contents, stringResource(R.string.repos_on_this_page))
            }
        }
    }
    if (open && anchors != null) ContentsSheet(anchors) { open = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContentsSheet(anchors: Anchors, onDismiss: () -> Unit) {
    val here = remember { anchors.current() }
    val top = anchors.headings.minOfOrNull { it.level } ?: 1
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { Text(stringResource(R.string.repos_on_this_page), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) }
            items(anchors.headings, key = { it.id }) { h ->
                Text(
                    h.title, style = if (h.level == top) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                    fontWeight = if (h.id == here) FontWeight.Bold else null, color = if (h.id == here) MaterialTheme.colorScheme.primary else Color.Unspecified,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().clickable { onDismiss(); anchors.jump("#${h.id}") }
                        .padding(start = 24.dp + 16.dp * (h.level - top).coerceAtMost(3), end = 24.dp, top = 12.dp, bottom = 12.dp),
                )
            }
        }
    }
}

// src -> href
private val LocalImageLinks = androidx.compose.runtime.staticCompositionLocalOf<Map<String, String>> { emptyMap() }

@Composable
private fun Blocks(blocks: List<MdBlock>, diagramsOnTap: Boolean, modifier: Modifier = Modifier, gradually: Boolean = false) {
    // a long README takes several frames to build. what is on the screen comes first
    var count by rememberSaveable(blocks.size) { mutableIntStateOf(if (gradually) minOf(16, blocks.size) else blocks.size) }
    LaunchedEffect(blocks.size) {
        while (count < blocks.size) {
            withFrameNanos { }
            count += 6
        }
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.take(count).forEach { Block(it, diagramsOnTap) }
    }
}

@Composable
private fun Block(block: MdBlock, diagramsOnTap: Boolean) {
    when (block) {
        is MdBlock.Text -> {
            val anchors = LocalAnchors.current
            val boxes = LocalBoxes.current
            val here = boxes?.let { Boxes(it.ticks, block.box) }
            androidx.compose.runtime.CompositionLocalProvider(LocalBoxes provides here) { PlainMarkdown(
                block.markdown,
                if (anchors == null || (block.anchor == null && block.ids.isEmpty())) Modifier
                else Modifier.onGloballyPositioned { at ->
                    val y = at.positionInRoot().y
                    block.anchor?.let { anchors.place(it, y) }
                    block.ids.forEach { anchors.place(it, y) }
                },
                TextAlign.Center.takeIf { block.center },
            ) }
        }
        is MdBlock.Math -> MathBlock(block.tex, fallback = { CodeBlock(MdBlock.Code("tex", block.tex)) })
        is MdBlock.Mermaid -> MermaidBlock(block.source, diagramsOnTap)
        is MdBlock.Alert -> Alert(block, diagramsOnTap)
        is MdBlock.Details -> Details(block, diagramsOnTap)
        is MdBlock.Images -> MarkdownImages(block)
        is MdBlock.Code -> CodeBlock(block)
        is MdBlock.Table -> MdTable(block)
        is MdBlock.Footnotes -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PlainMarkdown(block.notes.mapIndexed { i, (_, text) -> "${RichMarkdown.superscript(i + 1)} $text" }.joinToString("  \n"))
        }
    }
}

@Composable
private fun DiagramSource(source: String, note: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CodeBlock(MdBlock.Code("mermaid", source))
        if (note) Text(
            stringResource(R.string.md_diagram_as_source), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MermaidBlock(source: String, onTap: Boolean) {
    val diagram = remember(source) { runCatching { Mermaid.parse(source) }.getOrElse { Diagram.Unsupported("") } }
    if (diagram is Diagram.Unsupported) return DiagramSource(source)
    var shown by rememberSaveable(source) { mutableStateOf(!onTap) }
    var asSource by rememberSaveable(source) { mutableStateOf(false) }
    val description = stringResource(R.string.md_diagram)
    Column {
        if (asSource) DiagramSource(source, note = false)
        else Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            if (shown) {
                var large by remember(source) { mutableStateOf(false) }
                val open = Modifier.clickable(!large, stringResource(R.string.md_diagram_large), Role.Button) {
                    ImageViewer.show(description) { MermaidView(diagram, description, Modifier.padding(8.dp)) }
                }
                MermaidView(diagram, description, open.horizontalScroll(rememberScrollState()).padding(8.dp)) {
                    SideEffect { large = true }
                    DiagramSource(source)
                }
            }
            else Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { shown = true }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
                Text(stringResource(R.string.md_show_diagram), modifier = Modifier.padding(start = 8.dp))
            }
        }
        // better said than silently wrong
        if (shown && diagram.partial) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.md_diagram_partial), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { asSource = !asSource }) { Text(stringResource(if (asSource) R.string.md_show_diagram else R.string.md_show_source)) }
        }
    }
}

private fun alertColor(kind: AlertKind, dark: Boolean): Color = when (kind) {
    AlertKind.NOTE -> if (dark) Color(0xFF4493F8) else Color(0xFF0969DA)
    AlertKind.TIP -> if (dark) Color(0xFF3FB950) else Color(0xFF1A7F37)
    AlertKind.IMPORTANT -> if (dark) Color(0xFFAB7DF8) else Color(0xFF8250DF)
    AlertKind.WARNING -> if (dark) Color(0xFFD29922) else Color(0xFF9A6700)
    AlertKind.CAUTION -> if (dark) Color(0xFFF85149) else Color(0xFFCF222E)
}

@Composable
private fun Alert(block: MdBlock.Alert, diagramsOnTap: Boolean) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val color = alertColor(block.kind, dark)
    val bar = with(LocalDensity.current) { 4.dp.toPx() }
    val (icon, title) = when (block.kind) {
        AlertKind.NOTE -> Icons.Outlined.Info to R.string.md_note
        AlertKind.TIP -> Icons.Outlined.CheckCircle to R.string.md_tip
        AlertKind.IMPORTANT -> Icons.Outlined.Notifications to R.string.md_important
        AlertKind.WARNING -> Icons.Outlined.Warning to R.string.md_warning
        AlertKind.CAUTION -> Icons.Outlined.Warning to R.string.md_caution
    }
    Column(
        Modifier.fillMaxWidth()
            .drawBehind {
                drawRect(color.copy(alpha = 0.08f))
                drawRect(color, Offset.Zero, Size(bar, size.height))
            }
            .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp), tint = color)
            Text(stringResource(title), color = color, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
        }
        Blocks(block.blocks, diagramsOnTap)
    }
}

@Composable
private fun Details(block: MdBlock.Details, diagramsOnTap: Boolean) {
    var open by rememberSaveable(block.summary) { mutableStateOf(block.open) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (open) Icons.Outlined.KeyboardArrowDown else Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    stringResource(if (open) R.string.md_collapse else R.string.md_expand),
                )
                Column(Modifier.weight(1f).padding(start = 4.dp)) { PlainMarkdown(block.summary) }
            }
            AnimatedVisibility(open) {
                Blocks(block.blocks, diagramsOnTap, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
            }
        }
    }
}

/** pictures between words, as large as the page asks for. Long press opens the link menu */
private object InlinePictures : ImageTransformer {
    private const val TALLEST = 600f

    @Composable
    override fun intrinsicSize(painter: Painter): Size = painter.intrinsicSize

    @Composable
    override fun transform(link: String): ImageData? = if (InlineMath.isFormula(link)) formula(link) else picture(link)

    @Composable
    private fun formula(link: String): ImageData {
        val context = LocalContext.current
        val density = LocalDensity.current
        val color = MaterialTheme.colorScheme.onSurface.toArgb()
        val textSize = with(density) { InlineMath.fontSize(link).sp.toPx() }
        val drawn by androidx.compose.runtime.produceState(InlineMath.cached(link, color, textSize), link, color, textSize) {
            val formula = withContext(Dispatchers.Default) { InlineMath.draw(context, link, color, textSize) }
            InlineMath.measured(link, formula.width / density.density to formula.height / density.density)
            value = formula
        }
        return ImageData(painter = drawn ?: androidx.compose.ui.graphics.painter.ColorPainter(Color.Transparent), contentDescription = null, contentScale = ContentScale.Fit)
    }

    @Composable
    private fun picture(link: String): ImageData {
        val (src, wish) = remember(link) { InlineSize.split(link) }
        val context = LocalContext.current
        val density = LocalDensity.current
        val haptics = LocalHapticFeedback.current
        val uri = androidx.compose.ui.platform.LocalUriHandler.current
        // the image covers the link, so handle the tap here
        val target = LocalImageLinks.current[link]
        val room = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }.value
        val moves = LocalSettings.current.motion != MotionLevel.OFF
        val request = remember(link, room, moves, context) {
            val width = wish.share?.let { it * room } ?: wish.width?.toFloat() ?: room
            pictureRequest(context, src, natural = wish.none, width = width.coerceAtMost(room), height = (wish.height?.toFloat() ?: TALLEST).coerceAtMost(TALLEST), moves = moves)
        }
        val painter = coil3.compose.rememberAsyncImagePainter(request)
        val state by painter.state.collectAsState()
        val done = state as? coil3.compose.AsyncImagePainter.State.Success
        LaunchedEffect(done) { done?.result?.image?.let(::ownSize)?.let { PictureSizes.put(link, it) } }
        val box = box(link, wish, room)
        val pixels = with(density) { Size(box.first.dp.toPx(), box.second.dp.toPx()) }
        val empty = MaterialTheme.colorScheme.surfaceContainerHigh
        return ImageData(
            painter = SizedPainter(if (done != null) painter else androidx.compose.ui.graphics.painter.ColorPainter(empty), pixels),
            modifier = Modifier.pointerInput(link, target) {
                detectTapGestures(
                    onTap = { if (target != null) runCatching { uri.openUri(target) } else ImageViewer.show(src) },
                    onLongPress = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); LinkMenu.show(target ?: src) },
                )
            },
            contentDescription = null,
            contentScale = ContentScale.Fit,
        )
    }

    private fun box(link: String, wish: InlineSize, room: Float): Pair<Float, Float> =
        pictureSize(PictureSizes[link], wish, room, TALLEST) ?: (wish.width?.toFloat()?.coerceAtMost(room) ?: 20f).let { it to (wish.height?.toFloat() ?: minOf(it, 20f)).coerceAtMost(TALLEST) }

    override fun placeholderConfig(
        link: String, density: androidx.compose.ui.unit.Density, containerSize: Size, imageWidth: com.mikepenz.markdown.model.ImageWidth,
        imageSize: Size, imageSizeChanged: ((String, Size) -> Unit)?,
    ): PlaceholderConfig {
        val room = if (containerSize.isSpecified && containerSize.width > 0f) containerSize.width / density.density else 320f
        if (InlineMath.isFormula(link)) {
            val (width, height) = InlineMath.size(link)
            val fit = (room / width).coerceAtMost(1f)
            return PlaceholderConfig(Size(width * fit, height * fit), PlaceholderVerticalAlign.TextCenter)
        }
        val (width, height) = box(link, InlineSize.split(link).second, room)
        return PlaceholderConfig(Size(width, height), PlaceholderVerticalAlign.Center)
    }
}

/** one at a time, shown by the app frame */
object LinkMenu {
    var link by mutableStateOf<String?>(null)
        private set

    fun show(url: String) { link = url }
    fun dismiss() { link = null }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkMenuSheet(main: MainViewModel) {
    val link = LinkMenu.link ?: return
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = LinkMenu::dismiss) {
        Text(
            link, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        @Composable
        fun Item(icon: ImageVector, text: Int, action: () -> Unit) {
            ListItem(
                headlineContent = { Text(stringResource(text)) },
                leadingContent = { Icon(icon, null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { LinkMenu.dismiss(); action() },
            )
        }
        Item(TentakoIcons.OpenInNew, R.string.open_in_web) { main.webLink = link }
        Item(TentakoIcons.Copy, R.string.copy_link) { io.github.professorengineergit.tentako.features.repos.copyText(context, "link", link) }
        Item(TentakoIcons.Share, R.string.share) { io.github.professorengineergit.tentako.features.repos.shareText(context, link) }
        Spacer(Modifier.height(24.dp))
    }
}
