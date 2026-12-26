package io.github.professorengineergit.tentako.features.people.markdown

import android.content.Context
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.noties.jlatexmath.JLatexMathAndroid
import ru.noties.jlatexmath.JLatexMathDrawable

private sealed interface Formula {
    data object Working : Formula
    data object Failed : Formula
    class Ready(val drawing: Latex.Drawing) : Formula
}

/** one formula at a time, the library keeps its state in statics */
internal object Latex {
    private var letters: HiddenLetters? = null

    /** in pixels, [baseline] from the top */
    class Drawing(val width: Int, val height: Int, val baseline: Float, val draw: (AndroidCanvas) -> Unit)

    @Synchronized
    fun draw(context: Context, tex: String, color: Int, textSize: Float): Drawing {
        val letters = letters ?: HiddenLetters(context.applicationContext).also { JLatexMathAndroid.init(context.applicationContext); letters = it }
        val icon = JLatexMathDrawable.builder(tex).textSize(textSize).color(color).padding(0).build().icon()
        val graphics = letters.graphics()
        return Drawing(icon.iconWidth, icon.iconHeight, icon.iconHeight * icon.baseLine) {
            graphics.setCanvas(it)
            icon.paintIcon(null, graphics, 0, 0)
        }
    }
}

/** `$$...$$` or ```math, JLaTeXMath off the main thread, drawn as vectors. Unreadable TeX -> [fallback] */
@Composable
fun MathBlock(tex: String, fallback: @Composable () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val color = MaterialTheme.colorScheme.onSurface.toArgb()
    val textSize = with(LocalDensity.current) { MaterialTheme.typography.bodyLarge.fontSize.toPx() * 1.15f }
    val formula by produceState<Formula>(Formula.Working, tex, color, textSize) {
        value = withContext(Dispatchers.Default) {
            runCatching { Formula.Ready(Latex.draw(context, tex, color, textSize)) }.getOrElse { Formula.Failed }
        }
    }
    when (val f = formula) {
        is Formula.Ready -> {
            val density = LocalDensity.current
            val w = with(density) { f.drawing.width.coerceAtLeast(1).toDp() }
            val h = with(density) { f.drawing.height.coerceAtLeast(1).toDp() }
            Box(modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp).semantics { contentDescription = tex }) {
                Canvas(Modifier.size(w, h)) {
                    drawIntoCanvas {
                        val at = it.nativeCanvas.save()
                        f.drawing.draw(it.nativeCanvas)
                        it.nativeCanvas.restoreToCount(at)
                    }
                }
            }
        }
        Formula.Failed -> fallback()
        Formula.Working -> Unit
    }
}
