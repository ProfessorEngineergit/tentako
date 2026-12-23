package io.github.professorengineergit.tentako.ui

import kotlin.math.roundToInt
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.RowDensity
import kotlinx.coroutines.delay

// rows sit in large rounded groups, each a tonal tile with small gaps, like Android's settings

/** set from search: the row scrolls into view and highlights briefly */
val LocalSettingFocus = compositionLocalOf<String?> { null }

/** tracks first/last row for the corner shapes */
class GroupBuilder {
    internal class Item(val key: String?, val content: @Composable () -> Unit)

    internal val items = mutableListOf<Item>()

    /** [key] lets search jump here */
    fun row(key: String? = null, content: @Composable () -> Unit) {
        items += Item(key, content)
    }
}

@Composable
private fun rowPadding(): Dp = if (LocalSettings.current.density == RowDensity.COMPACT) 10.dp else 16.dp

/** outer corners large, inner small */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsGroup(modifier: Modifier = Modifier, title: String? = null, build: GroupBuilder.() -> Unit) {
    val items = GroupBuilder().apply(build).items
    if (items.isEmpty()) return
    val big = groupCorner(LocalSettings.current.corners)
    val small = 4.dp
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (title != null) {
            Text(
                title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 12.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
            )
        } else {
            Spacer(Modifier.height(12.dp))
        }
        items.forEachIndexed { index, item ->
            key(item.key ?: "#$index") {
                val shape = RoundedCornerShape(
                    topStart = if (index == 0) big else small, topEnd = if (index == 0) big else small,
                    bottomStart = if (index == items.lastIndex) big else small, bottomEnd = if (index == items.lastIndex) big else small,
                )
                val focused = item.key != null && item.key == LocalSettingFocus.current
                var glow by remember { mutableStateOf(false) }
                val requester = remember { BringIntoViewRequester() }
                LaunchedEffect(focused) {
                    if (focused) {
                        delay(250)
                        requester.bringIntoView()
                        glow = true
                        delay(1400)
                        glow = false
                    }
                }
                val color by animateColorAsState(
                    if (glow) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    MaterialTheme.motionScheme.slowEffectsSpec(), label = "focus",
                )
                Surface(
                    color = color, shape = shape,
                    modifier = Modifier.fillMaxWidth().bringIntoViewRequester(requester).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
                ) { item.content() }
            }
            if (index != items.lastIndex) Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
fun SettingsNote(text: String) = Text(
    text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
)

/** one shape per category */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IconBadge(icon: ImageVector, container: Color, content: Color, index: Int, size: Dp = 42.dp) {
    val shapes = listOf(
        MaterialShapes.Cookie9Sided, MaterialShapes.Sunny, MaterialShapes.Cookie6Sided, MaterialShapes.Clover4Leaf,
        MaterialShapes.Pill, MaterialShapes.SoftBurst, MaterialShapes.Cookie4Sided, MaterialShapes.Gem,
    )
    val shape = shapes[index % shapes.size].toShape()
    Box(Modifier.size(size).clip(shape).background(container), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = content, modifier = Modifier.size(size * 0.5f))
    }
}

/** from the theme so they follow palette and accent */
@Composable
fun badgeColors(index: Int): Pair<Color, Color> {
    val c = MaterialTheme.colorScheme
    return when (index % 3) {
        0 -> c.primaryContainer to c.onPrimaryContainer
        1 -> c.secondaryContainer to c.onSecondaryContainer
        else -> c.tertiaryContainer to c.onTertiaryContainer
    }
}

@Composable
private fun RowText(title: String, summary: String?, modifier: Modifier = Modifier) = Column(modifier) {
    // long german words in large text: a hyphen, not a break anywhere
    val hyphens = if (LocalDensity.current.fontScale > 1.3f) Hyphens.Auto else Hyphens.None
    Text(title, style = MaterialTheme.typography.titleMedium.copy(hyphens = hyphens))
    if (summary != null) Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun NavRow(
    title: String,
    summary: String?,
    icon: ImageVector? = null,
    badge: Int = 0,
    /** colour of the icon, see [badgeColors] */
    tone: Int = badge,
    selected: Boolean = false,
    trailing: @Composable (() -> Unit)? = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = if (icon == null) 20.dp else 16.dp, vertical = rowPadding()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            val (container, content) = badgeColors(tone)
            IconBadge(icon, container, content, badge)
            Spacer(Modifier.size(16.dp))
        }
        RowText(title, summary, Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** whole row toggles */
@Composable
fun ToggleRow(title: String, summary: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Switch) {
            haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            onChange(it)
        }.padding(horizontal = 20.dp, vertical = rowPadding()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, summary, Modifier.weight(1f).padding(end = 16.dp))
        Switch(
            checked = checked, onCheckedChange = null, enabled = enabled,
            thumbContent = if (checked) {
                { Icon(Icons.Outlined.Check, null, Modifier.size(SwitchDefaults.IconSize)) }
            } else null,
        )
    }
}

/** connected button group inline, for a few short options */
@Composable
fun <T> SegmentRow(
    title: String,
    summary: String?,
    value: T,
    options: List<T>,
    label: @Composable (T) -> String,
    icon: ((T) -> ImageVector)? = null,
    enabled: Boolean = true,
    onSelect: (T) -> Unit,
) = Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = rowPadding())) {
    RowText(title, summary)
    Spacer(Modifier.height(10.dp))
    Segments(value, options, label, Modifier, icon, enabled, onSelect)
}

/** one of a few, the same everywhere; one below the other when the labels don't fit side by side */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> Segments(
    value: T,
    options: List<T>,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    icon: ((T) -> ImageVector)? = null,
    enabled: Boolean = true,
    onSelect: (T) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val labels = options.map { label(it) }
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    val widest = remember(labels, style, density) { with(density) { labels.maxOf { measurer.measure(it, style, maxLines = 1).size.width }.toDp() } }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gaps = ButtonGroupDefaults.ConnectedSpaceBetween * (options.size - 1)
        // cut off labels look alike, then rather one below the other
        val fits = segmentsFit(widest.value + SegmentPadding.value * 2 + if (icon != null) 24f else 0f, options.size, (maxWidth - gaps).value)
        if (!fits) Column {
            options.forEachIndexed { index, option ->
                Row(
                    Modifier.fillMaxWidth().clip(CircleShape).selectable(selected = option == value, enabled = enabled, role = Role.RadioButton) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(option)
                    }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = option == value, onClick = null, enabled = enabled)
                    Text(labels[index], modifier = Modifier.padding(start = 12.dp))
                }
            }
        }
        else Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            options.forEachIndexed { index, option ->
                ToggleButton(
                    checked = option == value, enabled = enabled, contentPadding = PaddingValues(horizontal = SegmentPadding),
                    // the default is the colour of the card below, the group would not be seen
                    colors = ToggleButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                    onCheckedChange = {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(option)
                    },
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                ) {
                    if (icon != null && option == value) {
                        Icon(icon(option), null, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                    }
                    Text(labels[index], maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private val SegmentPadding = 8.dp

/** all in dp; the segments are equally wide, so the widest decides */
internal fun segmentsFit(widest: Float, count: Int, room: Float): Boolean = widest * count <= room

/** opens a dialog with all options, for long lists */
@Composable
fun <T> ChoiceRow(title: String, value: T, options: List<T>, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    NavRow(title, label(value), trailing = null) { open = true }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                val scroll = rememberScrollState()
                // a long list opens where the choice is
                var chosen by remember { mutableIntStateOf(-1) }
                LaunchedEffect(chosen >= 0) { if (chosen >= 0) scroll.scrollTo(chosen - scroll.viewportSize / 3) }
                Column(Modifier.verticalScroll(scroll)) {
                    options.forEach { option ->
                        Row(
                            (if (option == value) Modifier.onPlaced { chosen = it.positionInParent().y.roundToInt() } else Modifier).fillMaxWidth().clip(CircleShape).selectable(selected = option == value, role = Role.RadioButton) {
                                onSelect(option)
                                open = false
                            }.padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option == value, onClick = null)
                            Text(label(option), modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun SliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = rowPadding())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value, valueRange = range, steps = steps,
            modifier = Modifier.semantics { contentDescription = title; stateDescription = valueText },
            onValueChange = {
                if (it != value) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                onChange(it)
            },
        )
    }
}

/** read-only */
@Composable
fun InfoRow(text: String, secondary: String? = null) =
    RowText(text, secondary, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = rowPadding()))

@Composable
fun Swatch(colors: List<Color>, label: String, selected: Boolean, shape: Shape = CircleShape, width: androidx.compose.ui.unit.Dp? = null, onClick: () -> Unit) {
    Column(
        Modifier.then(if (width != null) Modifier.width(width) else Modifier).clip(RoundedCornerShape(16.dp)).selectable(selected, role = Role.RadioButton, onClick = onClick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(48.dp).clip(shape)
                .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape),
            contentAlignment = Alignment.Center,
        ) {
            // one colour fills the dot, more split it into a top half and two quarters
            Column(Modifier.size(48.dp)) {
                Box(Modifier.fillMaxWidth().weight(1f).background(colors.first()))
                if (colors.size > 1) {
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        colors.drop(1).forEach { Box(Modifier.weight(1f).fillMaxHeight().background(it)) }
                    }
                }
            }
            if (selected) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                }
            }
        }
        Text(
            label, style = MaterialTheme.typography.labelMedium, maxLines = if (width != null) 2 else 1, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
        )
    }
}
