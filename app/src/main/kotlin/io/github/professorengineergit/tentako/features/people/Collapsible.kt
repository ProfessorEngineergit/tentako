package io.github.professorengineergit.tentako.features.people

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import kotlin.math.min
import kotlin.math.roundToInt

/** long content stops after [limit] with a button for the rest. A little more than that is shown whole. Closing goes back to its start */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Collapsible(limit: Dp, modifier: Modifier = Modifier, fade: Color = MaterialTheme.colorScheme.surface, content: @Composable () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var long by rememberSaveable { mutableStateOf(false) }
    val start = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val close: () -> Unit = { scope.launch { start.bringIntoView(Rect(0f, 0f, 1f, 1f)); open = false } }
    Column(modifier.fillMaxWidth().bringIntoViewRequester(start), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth()) {
            Box(
                Modifier.fillMaxWidth().animateContentSize().clipToBounds().layout { measurable, constraints ->
                    val child = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                    val cap = limit.roundToPx()
                    val tooLong = child.height > cap * 1.25f
                    if (tooLong != long) long = tooLong
                    layout(child.width, if (tooLong && !open) min(child.height, cap) else child.height) { child.place(0, 0) }
                },
            ) { content() }
            if (long && !open) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(56.dp).background(Brush.verticalGradient(listOf(fade.copy(alpha = 0f), fade))))
            }
            // reading on, the way back stays at the top
            if (long && open) SmallExtendedFloatingActionButton(
                onClick = close, Modifier.align(Alignment.TopCenter).belowEdge(),
                containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Icon(Icons.Outlined.KeyboardArrowUp, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.people_show_less))
            }
        }
        if (long) TextButton(onClick = {
            if (open) close() else open = true
        }) { Text(stringResource(if (open) R.string.people_show_less else R.string.people_show_more)) }
    }
}

/** follows the upper edge of what is in sight, while the start is above it and enough is left below */
private fun Modifier.belowEdge() = layout { measurable, constraints ->
    val button = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val gap = 8.dp.roundToPx()
    // takes no room of its own
    layout(button.width, 0) {
        val text = coordinates?.parentLayoutCoordinates ?: return@layout
        val above = (text.boundsInRoot().top - text.positionInRoot().y).roundToInt()
        if (above > button.height && above + gap + button.height < text.size.height) button.place(0, above + gap)
    }
}
