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
import io.github.professorengineergit.tentako.data.Session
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

// launcher sizes; responsive widgets draw at the largest size that fits, centred
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi", application = TestApplication::class)
@OptIn(ExperimentalGlanceApi::class)
class WidgetScreenshotTest {
    @Before fun onlyWhenAsked() = assumeTrue(System.getProperty("tentako.screenshots") == "true")

    /** typical 5x5 phone grid, ~80x100 dp per cell */
    private val cells = listOf(1 to 1, 2 to 1, 3 to 1, 4 to 1, 5 to 1, 2 to 2, 3 to 2, 4 to 2, 5 to 2, 4 to 3, 5 to 4)

    private fun size(cols: Int, rows: Int) = DpSize((cols * 80 - 16).dp, (rows * 100 - 16).dp)

    private class Shot(val widget: TentakoWidget, val state: WidgetState) : GlanceAppWidget() {
        override val sizeMode = SizeMode.Exact
        override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent {
            WidgetTheme(state.config.style) { widget.Content(state) }
        }
    }

    /** largest responsive size that fits, else the smallest */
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

    private fun all(variant: String) {
        this.variant = variant
        for (kind in WidgetKind.entries) {
            val config = WidgetConfig.defaultFor(kind).let { if (kind == WidgetKind.SEARCH) it.copy(query = "is:open") else it }
            shoot(kind.name.lowercase(), Widgets.widget(kind) as TentakoWidget, WidgetState.preview(kind, config, GraphConfig(weeks = 52)))
        }
    }

    @Test fun dark() = all("")
    @Test @Config(qualifiers = "+notnight") fun light() = all("-light")

    @Test @Config(qualifiers = "+de") fun germanLargeFont() {
        RuntimeEnvironment.setFontScale(2f)
        all("-de-font2")
    }

    private val OLD = System.currentTimeMillis() - 5 * 3_600_000L

    /** signed out, loading, refused and empty */
    @Test @Config(qualifiers = "+de") fun states() {
        variant = "-states"
        val account = Session.Kind.ACCOUNT
        for (kind in listOf(WidgetKind.INBOX, WidgetKind.BADGE, WidgetKind.REVIEWS, WidgetKind.CI, WidgetKind.GRAPH, WidgetKind.SEARCH)) {
            val widget = Widgets.widget(kind) as TentakoWidget
            val config = WidgetConfig.defaultFor(kind).copy(query = "is:open", repos = listOf("example/ink", "example/reef"))
            fun state(session: Session.Kind, snapshot: Snapshot) = WidgetState(1, config, GraphConfig(), snapshot, session, interactive = false, owner = "ann ")
            fun loaded(problem: LoadProblem?, graph: GraphProblem?) = Snapshot(
                kind = account, owner = "ann ", inbox = InboxEntry(0, false, emptyList(), OLD, false, problem = problem),
                lists = listOf(WidgetSync.REVIEWS_QUERY, "is:open").associate { WidgetApi.key(SearchType.ISSUES, it) to ListEntry(problem = problem, fetchedAt = OLD) },
                runs = config.repos.associateWith { RunsEntry(problem = problem, fetchedAt = OLD) },
                calendars = mapOf(GraphConfig.ME to CalendarEntry(problem = graph)),
            )
            val name = kind.name.lowercase()
            shoot("$name-signedout", widget, state(Session.Kind.SIGNED_OUT, Snapshot()))
            shoot("$name-loading", widget, state(account, Snapshot(kind = account, owner = "ann ")))
            shoot("$name-expired", widget, state(account, loaded(LoadProblem.SIGN_IN, GraphProblem.SIGN_IN)))
            shoot("$name-down", widget, state(account, loaded(LoadProblem.UNAVAILABLE, GraphProblem.UNAVAILABLE)))
            shoot("$name-empty", widget, state(account, loaded(null, null)))
        }
    }
}
