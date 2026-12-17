package io.github.professorengineergit.tentako.widget

import android.content.Context
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import io.github.professorengineergit.tentako.screenshots.TestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every widget at the sizes a phone launcher gives them, the way the launcher would: a
 * responsive widget is drawn for the largest of its sizes that fits and then centred.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi", application = TestApplication::class)
@OptIn(ExperimentalGlanceApi::class)
class WidgetScreenshotTest {
    @Before fun onlyWhenAsked() = assumeTrue(System.getProperty("tentako.screenshots") == "true")

    /** Cells of a typical 5 by 5 phone grid: about 80 by 100 dp each. */
    private val cells = listOf(1 to 1, 2 to 1, 3 to 1, 4 to 1, 5 to 1, 2 to 2, 3 to 2, 4 to 2, 5 to 2, 4 to 3, 5 to 4)

    private fun size(cols: Int, rows: Int) = DpSize((cols * 80 - 16).dp, (rows * 100 - 16).dp)

    private class Shot(val widget: TentakoWidget, val state: WidgetState) : GlanceAppWidget() {
        override val sizeMode = SizeMode.Exact
        override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent {
            WidgetTheme(state.config.style) { widget.Content(state) }
        }
    }

    /** What Glance does on a launcher: the largest responsive size that fits, else the smallest. */
    private fun drawnSize(widget: TentakoWidget, cell: DpSize): DpSize = when (val mode = widget.sizeMode) {
        is SizeMode.Responsive -> mode.sizes.filter { it.width <= cell.width && it.height <= cell.height }
            .maxByOrNull { it.width.value * it.height.value } ?: mode.sizes.minBy { it.width.value * it.height.value }
        else -> cell
    }

    private var variant = ""

    private fun shoot(name: String, widget: TentakoWidget, state: WidgetState) {
        val context = RuntimeEnvironment.getApplication()
        val density = context.resources.displayMetrics.density
        for ((cols, rows) in cells) {
            val cell = size(cols, rows)
            val drawn = drawnSize(widget, cell)
            val views = runBlocking { Shot(widget, state).compose(context, size = drawn) }
            val frame = FrameLayout(context).apply { setBackgroundColor(Color.rgb(90, 110, 140)) }
            val child: View = views.apply(context, frame)
            frame.addView(child, FrameLayout.LayoutParams((drawn.width.value * density).toInt(), (drawn.height.value * density).toInt(), android.view.Gravity.CENTER))
            val w = (cell.width.value * density).toInt()
            val h = (cell.height.value * density).toInt()
            frame.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            frame.layout(0, 0, w, h)
            val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            frame.draw(android.graphics.Canvas(bitmap))
            val file = java.io.File("build/outputs/roborazzi/widgets$variant/$name-${cols}x$rows.png").apply { parentFile?.mkdirs() }
            file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test @Config(qualifiers = "+notnight") fun graphLight() { variant = "-light"; graph() }
    @Test fun graph() = shoot("graph", ContributionWidget(), WidgetState.preview(WidgetKind.GRAPH, graph = GraphConfig(weeks = 52)))
    @Test fun inbox() = shoot("inbox", InboxWidget(), WidgetState.preview(WidgetKind.INBOX))
    @Test fun badge() = shoot("badge", BadgeWidget(), WidgetState.preview(WidgetKind.BADGE))
    @Test fun reviews() = shoot("reviews", ReviewsWidget(), WidgetState.preview(WidgetKind.REVIEWS))
    @Test fun ci() = shoot("ci", CiWidget(), WidgetState.preview(WidgetKind.CI))
    @Test fun actions() = shoot("actions", ActionsWidget(), WidgetState.preview(WidgetKind.ACTIONS))
}
