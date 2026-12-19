package io.github.professorengineergit.tentako.features.people.markdown

import android.content.Context
import android.graphics.drawable.Drawable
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
    class Ready(val drawable: Drawable) : Formula
}

private object Latex {
    @Volatile private var ready = false

    fun init(context: Context) {
        if (ready) return
        synchronized(this) {
            if (!ready) {
                JLatexMathAndroid.init(context.applicationContext)
                ready = true
            }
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
            runCatching {
                Latex.init(context)
                val drawable = JLatexMathDrawable.builder(tex)
                    .textSize(textSize)
                    .color(color)
                    .padding(0)
                    .build()
                Formula.Ready(drawable)
            }.getOrElse { Formula.Failed }
        }
    }
    when (val f = formula) {
        is Formula.Ready -> {
            val density = LocalDensity.current
            val w = with(density) { f.drawable.intrinsicWidth.coerceAtLeast(1).toDp() }
            val h = with(density) { f.drawable.intrinsicHeight.coerceAtLeast(1).toDp() }
            Box(modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp).semantics { contentDescription = tex }) {
                Canvas(Modifier.size(w, h)) {
                    f.drawable.setBounds(0, 0, f.drawable.intrinsicWidth, f.drawable.intrinsicHeight)
                    drawIntoCanvas { f.drawable.draw(it.nativeCanvas) }
                }
            }
        }
        Formula.Failed -> fallback()
        Formula.Working -> Unit
    }
}
