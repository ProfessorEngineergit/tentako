package io.github.professorengineergit.tentako.features.people

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import kotlin.math.min

/** long content stops after [limit] with a button for the rest. A little more than that is shown whole. Closing goes back to its start */
@Composable
fun Collapsible(limit: Dp, modifier: Modifier = Modifier, fade: Color = MaterialTheme.colorScheme.surface, content: @Composable () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var long by rememberSaveable { mutableStateOf(false) }
    val start = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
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
        }
        if (long) TextButton(onClick = {
            if (!open) open = true
            else scope.launch { start.bringIntoView(Rect(0f, 0f, 1f, 1f)); open = false }
        }) { Text(stringResource(if (open) R.string.people_show_less else R.string.people_show_more)) }
    }
}
