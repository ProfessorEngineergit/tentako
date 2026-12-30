package io.github.professorengineergit.tentako.ui

import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Session

/** Top right on every tab. The simple view says its name there, so nobody forgets that there is more */
@Composable
fun LayoutButton(main: MainViewModel) {
    val simple = LocalSettings.current.simple
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    Box {
        if (simple) {
            val description = stringResource(R.string.view_switch)
            FilledTonalButton(
                onClick = { main.viewMenu = true }, contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
                modifier = Modifier.padding(horizontal = 8.dp).semantics { contentDescription = description },
            ) {
                Icon(TentakoIcons.Switch, null, Modifier.padding(end = 6.dp).size(18.dp))
                Text(stringResource(R.string.view_simple), style = MaterialTheme.typography.labelLarge.upTo(1.3f), maxLines = 1)
            }
        } else IconButton(onClick = { main.viewMenu = true }) { Icon(LayoutIcons.Layout, stringResource(R.string.view_switch)) }
        DropdownMenu(
            expanded = main.viewMenu, onDismissRequest = { main.viewMenu = false },
            shape = RoundedCornerShape(28.dp), containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(Modifier.width(296.dp).padding(horizontal = 12.dp, vertical = 4.dp).selectableGroup(), Arrangement.spacedBy(8.dp)) {
                listOf(true, false).forEach { mode ->
                    ViewChoice(mode, chosen = simple == mode, compact = true) {
                        main.viewMenu = false
                        main.setSimple(mode)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(top = 8.dp, bottom = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            val row = PaddingValues(horizontal = 24.dp)
            // a guest has one tab only, nothing to rearrange
            if (!simple && session != Session.Kind.GUEST) DropdownMenuItem(
                text = { Text(stringResource(R.string.view_arrange)) }, contentPadding = row, leadingIcon = { Icon(LayoutIcons.Layout, null) },
                onClick = { main.viewMenu = false; main.layoutSheet = true },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tab_settings)) }, contentPadding = row, leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                onClick = { main.viewMenu = false; main.navigate(Route.Settings) },
            )
        }
    }
}

/** one of the two views, in the switch and on the first start */
@Composable
private fun ViewChoice(simple: Boolean, chosen: Boolean, compact: Boolean, modifier: Modifier = Modifier, tall: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val fill by animateColorAsState(if (chosen) colors.primaryContainer else colors.surfaceContainerHigh, label = "viewFill")
    val edge by animateColorAsState(if (chosen) colors.primary else colors.surfaceContainerHigh, label = "viewEdge")
    val shape = RoundedCornerShape(if (compact) 18.dp else 24.dp)
    Surface(modifier, shape = shape, color = fill, contentColor = if (chosen) colors.onPrimaryContainer else colors.onSurface, border = BorderStroke(2.dp, edge)) {
        val pick = Modifier.fillMaxWidth().clip(shape).selectable(chosen, role = Role.RadioButton) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onClick()
        }
        if (tall) return@Surface Column(pick.heightIn(min = 260.dp).padding(28.dp), Arrangement.spacedBy(10.dp)) {
            Icon(if (simple) TentakoIcons.Apps else TentakoIcons.Commit, null, Modifier.size(56.dp), tint = if (chosen) colors.primary else colors.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            Text(stringResource(if (simple) R.string.view_start_simple else R.string.view_start_all), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(if (simple) R.string.view_start_simple_text else R.string.view_start_all_text),
                style = MaterialTheme.typography.bodyLarge, color = if (chosen) colors.onPrimaryContainer else colors.onSurfaceVariant,
            )
        }
        Row(pick.padding(if (compact) 14.dp else 20.dp), Arrangement.spacedBy(if (compact) 14.dp else 18.dp), Alignment.CenterVertically) {
            Icon(if (simple) TentakoIcons.Apps else TentakoIcons.Commit, null, Modifier.size(if (compact) 24.dp else 32.dp), tint = if (chosen) colors.primary else colors.onSurfaceVariant)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(if (compact) (if (simple) R.string.view_simple else R.string.view_all) else if (simple) R.string.view_start_simple else R.string.view_start_all),
                    style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(if (compact) (if (simple) R.string.view_simple_text else R.string.view_all_text) else if (simple) R.string.view_start_simple_text else R.string.view_start_all_text),
                    style = MaterialTheme.typography.bodyMedium, color = if (chosen) colors.onPrimaryContainer else colors.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Before the first sign-in, and once after the update. Nothing is chosen in advance: one tap further would skip it.
 * Behind it the strokes of the welcome screen, snow in winter, fireworks around New Year
 */
@Composable
fun ViewStartScreen(onDone: (simple: Boolean) -> Unit) {
    var chosen by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val wide = LocalWindowShape.current.wide
    val ground = MaterialTheme.colorScheme.background
    BoxWithConstraints(Modifier.fillMaxSize().background(ground)) {
        val height = maxHeight
        val density = LocalDensity.current
        val whole = with(density) { Rect(0f, 0f, maxWidth.toPx(), maxHeight.toPx()) }
        // what the choice leaves free
        var stage by remember(whole) { mutableStateOf<Rect?>(null) }
        val free = stage
        val roomy = free != null && free.height > with(density) { 110.dp.toPx() }
        if (free != null) SwarmScene(
            Modifier.fillMaxSize(), centerFraction = if (roomy) free.center.y / whole.height else 0.5f,
            sizeFraction = minOf(free.width * 0.6f, free.height * 0.72f) / whole.width, symbols = roomy,
        )
        if (free != null) Canvas(Modifier.fillMaxSize()) {
            // the text has to stay readable
            drawRect(Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground.copy(alpha = 0.88f)), startY = free.bottom - 24.dp.toPx(), endY = free.bottom + 24.dp.toPx()))
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { stage = it.boundsInRoot() })
            Column(
                Modifier.heightIn(max = height).verticalScroll(rememberScrollState()).padding(vertical = 16.dp).widthIn(max = if (wide) 880.dp else 560.dp).fillMaxWidth(),
                Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.view_start_title), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                if (wide) Row(Modifier.selectableGroup().padding(top = 8.dp), Arrangement.spacedBy(20.dp)) {
                    listOf(true, false).forEach { mode -> ViewChoice(mode, chosen == mode, compact = false, Modifier.weight(1f), tall = true) { chosen = mode } }
                } else Column(Modifier.selectableGroup().padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
                    listOf(true, false).forEach { mode -> ViewChoice(mode, chosen == mode, compact = false) { chosen = mode } }
                }
                Text(
                    stringResource(R.string.view_start_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = { chosen?.let(onDone) }, enabled = chosen != null, modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.view_start_go), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
