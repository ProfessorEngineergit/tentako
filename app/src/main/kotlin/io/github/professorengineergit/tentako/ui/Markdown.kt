package io.github.professorengineergit.tentako.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikepenz.markdown.coil3.Coil3ImageTransformerImpl
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.ImageData
import com.mikepenz.markdown.model.ImageTransformer
import com.mikepenz.markdown.model.markdownDimens
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Images
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.ImageMode
import io.github.professorengineergit.tentako.features.people.PeopleSettings
import io.github.professorengineergit.tentako.features.people.markdown.AlertKind
import io.github.professorengineergit.tentako.features.people.markdown.Diagram
import io.github.professorengineergit.tentako.features.people.markdown.MathBlock
import io.github.professorengineergit.tentako.features.people.markdown.MdBlock
import io.github.professorengineergit.tentako.features.people.markdown.MdOptions
import io.github.professorengineergit.tentako.features.people.markdown.Mermaid
import io.github.professorengineergit.tentako.features.people.markdown.MermaidView
import io.github.professorengineergit.tentako.features.people.markdown.RichMarkdown
import kotlinx.coroutines.withTimeoutOrNull

/**
 * GitHub-flavoured Markdown with SVG, tables and task lists, following the image setting, plus
 * GitHub's extras: alerts, collapsible `<details>`, Mermaid diagrams and LaTeX math (both drawn
 * offline), footnotes, emoji shortcodes, @mentions and light/dark pictures. With [repository]
 * ("owner/repo"), `#123` links to that repository's issue or pull request.
 */
@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier, repository: String? = null) {
    val settings = LocalSettings.current
    val network by AppGraph.connectivity.state.collectAsStateWithLifecycle()
    val options by PeopleSettings.state.collectAsStateWithLifecycle()
    val loadImages = when (settings.images) {
        ImageMode.ALWAYS -> true
        ImageMode.UNMETERED -> network.unmetered
        ImageMode.NEVER -> false
    }
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val md = MdOptions(repository, dark, options.mermaid, options.math, options.smartText)
    val blocks = remember(markdown, loadImages, md) {
        val content = if (loadImages) markdown else Images.asLinks(markdown)
        if (RichMarkdown.isPlain(content)) listOf(MdBlock.Text(content)) else RichMarkdown.parse(content, md)
    }
    SelectionContainer {
        if (blocks.size == 1 && blocks[0] is MdBlock.Text) PlainMarkdown((blocks[0] as MdBlock.Text).markdown, modifier)
        else Blocks(blocks, options.diagramsOnTap, modifier)
    }
}

@Composable
private fun PlainMarkdown(content: String, modifier: Modifier = Modifier) {
    val type = MaterialTheme.typography
    Markdown(
        content = content,
        imageTransformer = CssPixelImages,
        typography = markdownTypography(h1 = type.titleLarge, h2 = type.titleMedium, h3 = type.titleSmall),
        // Narrower cells than the library's, so three or four columns fit a phone; wider tables scroll.
        dimens = markdownDimens(tableCellWidth = 104.dp, tableCellPadding = 12.dp),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun Blocks(blocks: List<MdBlock>, diagramsOnTap: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { Block(it, diagramsOnTap) }
    }
}

@Composable
private fun Block(block: MdBlock, diagramsOnTap: Boolean) {
    when (block) {
        is MdBlock.Text -> PlainMarkdown(block.markdown)
        is MdBlock.Math -> MathBlock(block.tex, fallback = { PlainMarkdown("```tex\n${block.tex}\n```") })
        is MdBlock.Mermaid -> MermaidBlock(block.source, diagramsOnTap)
        is MdBlock.Alert -> Alert(block, diagramsOnTap)
        is MdBlock.Details -> Details(block, diagramsOnTap)
        is MdBlock.Images -> MarkdownImages(block)
        is MdBlock.Footnotes -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PlainMarkdown(block.notes.mapIndexed { i, (_, text) -> "${RichMarkdown.superscript(i + 1)} $text" }.joinToString("  \n"))
        }
    }
}

@Composable
private fun MermaidBlock(source: String, onTap: Boolean) {
    val diagram = remember(source) { runCatching { Mermaid.parse(source) }.getOrElse { Diagram.Unsupported("") } }
    if (diagram is Diagram.Unsupported) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PlainMarkdown("```mermaid\n$source\n```")
            Text(
                stringResource(R.string.md_diagram_as_source), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    var shown by rememberSaveable(source) { mutableStateOf(!onTap) }
    val description = stringResource(R.string.md_diagram)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        if (shown) MermaidView(diagram, description, Modifier.padding(8.dp))
        else Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { shown = true }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
            Text(stringResource(R.string.md_show_diagram), modifier = Modifier.padding(start = 8.dp))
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

/**
 * Image sizes on the web are CSS pixels. Read them as dp, or badges shrink to unreadable specks.
 * A long press on an image opens the link menu; a tap still goes to a link around it.
 */
private object CssPixelImages : ImageTransformer by Coil3ImageTransformerImpl {
    @Composable
    override fun intrinsicSize(painter: Painter): Size =
        Coil3ImageTransformerImpl.intrinsicSize(painter) * LocalDensity.current.density

    @Composable
    override fun transform(link: String): ImageData? {
        val data = Coil3ImageTransformerImpl.transform(link) ?: return null
        val haptics = LocalHapticFeedback.current
        return data.copy(modifier = data.modifier.pointerInput(link) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                // Taps are left alone, so a link around the image still opens.
                val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
                if (up == null) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    LinkMenu.show(link)
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
        })
    }
}

/** The menu for a long-pressed link or image: one at a time, shown by the app's frame. */
object LinkMenu {
    var link by mutableStateOf<String?>(null)
        private set

    fun show(url: String) { link = url }
    fun dismiss() { link = null }
}

/** Open, open on the web, copy, share: for the link in [LinkMenu]. */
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

/**
 * A row of pictures laid out with HTML: centred when the README centres them, at the size it
 * gives (CSS pixels as dp, never wider than the screen), each opening its link. Without a size a
 * picture shows at its own pixel size, like on github.com.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MarkdownImages(block: io.github.professorengineergit.tentako.features.people.markdown.MdBlock.Images) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    val allowed = io.github.professorengineergit.tentako.features.repos.imagesAllowed()
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val full = maxWidth
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = if (block.center) Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            block.items.forEach { image ->
                val haptics = LocalHapticFeedback.current
                val painter = coil3.compose.rememberAsyncImagePainter(if (allowed) image.src else null)
                val state by painter.state.collectAsState()
                val intrinsic = (state as? coil3.compose.AsyncImagePainter.State.Success)?.painter?.intrinsicSize
                val ratio = intrinsic?.takeIf { it.width > 0 && it.height > 0 }?.let { it.width / it.height }
                val width: androidx.compose.ui.unit.Dp? = when {
                    image.widthShare != null -> full * image.widthShare!!
                    image.width != null -> image.width!!.dp
                    image.height != null && ratio != null -> (image.height!! * ratio).dp
                    intrinsic != null && intrinsic.width > 0 -> with(LocalDensity.current) { intrinsic.width.toDp() } * LocalDensity.current.density
                    else -> null
                }?.coerceAtMost(full)
                val height: androidx.compose.ui.unit.Dp = when {
                    width != null && ratio != null -> width / ratio
                    image.height != null -> image.height!!.dp
                    else -> 24.dp
                }
                val shape = RoundedCornerShape(4.dp)
                Box(
                    Modifier.size(width ?: (height * 3), height)
                        .then(if (state is coil3.compose.AsyncImagePainter.State.Success) Modifier else Modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh))
                        .pointerInput(image) {
                            detectTapGestures(
                                onTap = { image.link?.let { runCatching { uri.openUri(it) } } },
                                onLongPress = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); LinkMenu.show(image.link ?: image.src) },
                            )
                        }
                        .semantics { contentDescription = image.alt.ifEmpty { image.link ?: "" } },
                ) {
                    androidx.compose.foundation.Image(painter, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                }
            }
        }
    }
}
