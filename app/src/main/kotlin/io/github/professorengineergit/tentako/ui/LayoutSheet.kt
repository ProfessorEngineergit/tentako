package io.github.professorengineergit.tentako.ui

import androidx.compose.material3.TextButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.selection.toggleable
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.LayoutMode
import io.github.professorengineergit.tentako.data.TabLabels
import io.github.professorengineergit.tentako.data.Tabs

@StringRes
internal fun layoutName(mode: LayoutMode) = when (mode) {
    LayoutMode.DEFAULT -> R.string.layout_default
    LayoutMode.TOP_TABS -> R.string.layout_top_tabs
    LayoutMode.MAINTAINER -> R.string.layout_maintainer
    LayoutMode.MINIMAL -> R.string.layout_minimal
}

@StringRes
private fun layoutText(mode: LayoutMode) = when (mode) {
    LayoutMode.DEFAULT -> R.string.layout_default_text
    LayoutMode.TOP_TABS -> R.string.layout_top_tabs_text
    LayoutMode.MAINTAINER -> R.string.layout_maintainer_text
    LayoutMode.MINIMAL -> R.string.layout_minimal_text
}

/** opens from a long press on the tab bar or the layout button */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayoutSheet(main: MainViewModel) {
    val settings = LocalSettings.current
    val level = settings.motion
    // chosen tabs in order first, then the disabled ones
    val rows = settings.tabs + Tabs.CHOOSABLE.filter { it !in settings.tabs }
    ModalBottomSheet(onDismissRequest = { main.layoutSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text(
                    stringResource(R.string.layout_title), style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LayoutMode.entries.forEach { mode ->
                        LayoutChoice(mode, selected = settings.layout == mode, level = level, modifier = Modifier.weight(1f)) { main.setLayout(mode) }
                    }
                }
                Text(
                    stringResource(layoutText(settings.layout)), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                )
                SheetHeader(stringResource(R.string.layout_tabs))
                Text(
                    stringResource(if (settings.layout == LayoutMode.MINIMAL) R.string.layout_tabs_text_menu else R.string.layout_tabs_text), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            items(rows, key = { it.name }) { tab ->
                val on = tab in settings.tabs
                val index = settings.tabs.indexOf(tab)
                val name = stringResource(tabLabel(tab))
                Row(
                    Modifier.animateItem(Motion.itemFade(level), Motion.itemPlacement(level), Motion.itemFade(level))
                        .fillMaxWidth().toggleable(on, enabled = if (on) settings.tabs.size > 1 else settings.tabs.size < Tabs.MAX, role = Role.Checkbox) { main.setTabs(Tabs.toggle(settings.tabs, tab)) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = on, onCheckedChange = null, enabled = if (on) settings.tabs.size > 1 else settings.tabs.size < Tabs.MAX, modifier = Modifier.padding(12.dp))
                    Icon(tabIcon(tab), null, Modifier.padding(horizontal = 8.dp))
                    TabText(name, Modifier.weight(1f), grow = Float.MAX_VALUE)
                    IconButton(enabled = on && index > 0, onClick = { main.setTabs(Tabs.move(settings.tabs, tab, -1)) }) {
                        Icon(Icons.Filled.KeyboardArrowUp, stringResource(R.string.layout_move_up, name))
                    }
                    IconButton(enabled = on && index < settings.tabs.lastIndex, onClick = { main.setTabs(Tabs.move(settings.tabs, tab, 1)) }) {
                        Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.layout_move_down, name))
                    }
                }
            }
            item {
                if (settings.tabs.size >= Tabs.MAX) Text(
                    stringResource(R.string.arrange_full, Tabs.MAX), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
                // the menu always says the names
                if (settings.layout != LayoutMode.MINIMAL) SheetHeader(stringResource(R.string.layout_labels))
                if (settings.layout != LayoutMode.MINIMAL) Choice(
                    TabLabels.entries, settings.tabLabels,
                    label = { when (it) { TabLabels.ALWAYS -> R.string.layout_labels_always; TabLabels.SELECTED -> R.string.layout_labels_selected; TabLabels.NEVER -> R.string.layout_labels_never } },
                ) { value -> AppGraph.settings.update { it.copy(tabLabels = value) } }
                SheetHeader(stringResource(R.string.layout_motion))
                Choice(
                    MotionLevel.entries, settings.motion,
                    label = { when (it) { MotionLevel.FULL -> R.string.motion_full; MotionLevel.REDUCED -> R.string.motion_reduced; MotionLevel.OFF -> R.string.motion_off } },
                ) { value -> AppGraph.settings.update { it.copy(motion = value) } }
                TextButton(onClick = { main.layoutSheet = false; main.navigate(Route.Settings) }, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                    Text(stringResource(R.string.layout_all_settings))
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun <T> Choice(options: List<T>, selected: T, label: (T) -> Int, onSelect: (T) -> Unit) =
    Segments(selected, options, { stringResource(label(it)) }, Modifier.padding(horizontal = 20.dp), onSelect = onSelect)

@Composable
internal fun LayoutChoice(mode: LayoutMode, selected: Boolean, level: MotionLevel, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val border by animateColorAsState(if (selected) colors.primary else colors.outlineVariant, label = "layoutBorder")
    val scale by animateFloatAsState(if (selected) 1f else 0.94f, Motion.bouncy(level), label = "layoutScale")
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).selectable(selected = selected, onClick = onClick, role = Role.RadioButton).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
            modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale }
                .border(2.dp, border, RoundedCornerShape(16.dp)),
        ) {
            LayoutPreview(mode, Modifier.padding(10.dp).size(width = 52.dp, height = 92.dp))
        }
        Spacer(Modifier.height(6.dp))
        CompositionLocalProvider(LocalContentColor provides if (selected) colors.primary else colors.onSurface) {
            TabText(stringResource(layoutName(mode)), style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** just enough to tell layouts apart */
@Composable
fun LayoutPreview(mode: LayoutMode, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val frame = colors.surface
    val ink = colors.onSurfaceVariant.copy(alpha = 0.55f)
    val accent = colors.primary
    Canvas(modifier) {
        val r = CornerRadius(8.dp.toPx())
        drawRoundRect(frame, cornerRadius = r)
        val pad = 5.dp.toPx()
        val line = 3.dp.toPx()
        val w = size.width - 2 * pad
        fun bar(y: Float, width: Float = w, color: Color = ink, x: Float = pad) =
            drawRoundRect(color, Offset(x, y), Size(width, line), CornerRadius(line / 2))
        fun rows(fromY: Float, toY: Float, x: Float = pad, width: Float = w) {
            var y = fromY
            while (y + line < toY) {
                bar(y, width * 0.9f, x = x)
                bar(y + line * 1.7f, width * 0.6f, ink.copy(alpha = 0.3f), x = x)
                y += line * 4.5f
            }
        }
        when (mode) {
            LayoutMode.DEFAULT -> {
                bar(pad, w * 0.5f, accent)
                rows(pad + line * 3, size.height - pad - line * 4)
                bottomBar(pad, w, ink, accent)
            }
            LayoutMode.TOP_TABS -> {
                val tabW = w / 4
                for (i in 0 until 4) drawRoundRect(if (i == 0) accent else ink, Offset(pad + i * tabW + 1, pad), Size(tabW - 2, line), CornerRadius(line / 2))
                rows(pad + line * 3, size.height - pad)
            }
            LayoutMode.MAINTAINER -> {
                bar(pad, w * 0.5f, accent)
                val tile = (w - pad) / 2
                for (i in 0 until 4) {
                    val x = pad + (i % 2) * (tile + pad)
                    val y = pad + line * 3 + (i / 2) * (tile * 0.7f + pad)
                    drawRoundRect(if (i == 0) accent else ink.copy(alpha = 0.35f), Offset(x, y), Size(tile, tile * 0.7f), CornerRadius(4.dp.toPx()))
                }
                rows(pad + line * 3 + 2 * (tile * 0.7f + pad), size.height - pad - line * 4)
                bottomBar(pad, w, ink, accent)
            }
            LayoutMode.MINIMAL -> {
                for (i in 0 until 3) drawRoundRect(accent, Offset(pad, pad + i * line * 1.2f), Size(line * 3, line * 0.7f), CornerRadius(line / 3))
                rows(pad + line * 5, size.height - pad)
            }
        }
    }
}

private fun DrawScope.bottomBar(pad: Float, w: Float, ink: Color, accent: Color) {
    val y = size.height - pad - 4.dp.toPx()
    val dot = 4.dp.toPx()
    for (i in 0 until 4) {
        val x = pad + w * (i + 0.5f) / 4 - dot / 2
        drawRoundRect(if (i == 0) accent else ink, Offset(x, y), Size(dot, dot), CornerRadius(dot / 2))
    }
}
