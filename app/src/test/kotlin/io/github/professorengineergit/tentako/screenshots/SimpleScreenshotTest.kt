package io.github.professorengineergit.tentako.screenshots

import androidx.compose.ui.test.performClick
import io.github.professorengineergit.tentako.ui.ViewStartScreen
import io.github.professorengineergit.tentako.data.Winter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.professorengineergit.tentako.MainActivity
import io.github.professorengineergit.tentako.features.repos.Starred
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.WinterMode
import io.github.professorengineergit.tentako.features.issues.MarkKind
import io.github.professorengineergit.tentako.features.issues.MarkerPage
import io.github.professorengineergit.tentako.features.issues.PictureMark
import io.github.professorengineergit.tentako.features.issues.Spot
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Onboarding
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoTheme
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** the simple view, and the switch that leads there and back */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xhdpi", application = TestApplication::class)
class SimpleScreenshotTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Before fun setUp() {
        Snacks.clear()
        assumeTrue(System.getProperty("tentako.screenshots") == "true")
    }

    private fun settle(times: Int = 15) = repeat(times) {
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(100)
    }

    private fun shoot(variant: String) {
        compose.mainClock.autoAdvance = false
        AppGraph.settings.update { it.copy(simple = true, winter = it.winter.with(WinterMode.OFF).copy(newYear = false)) }
        fun picture(name: String) = compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/simple-$variant/$name.png")
        Onboarding.finishWelcome()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun show(name: String, open: (MainViewModel) -> Unit) {
                scenario.onActivity { Snacks.clear(); open(ViewModelProvider(it)[MainViewModel::class.java]) }
                settle()
                picture(name)
            }
            settle(20); picture("start")
            Onboarding.finishView()
            AppGraph.session.startDemo()
            Onboarding.finishSetup()
            // was here four hours ago
            AppGraph.context.getSharedPreferences("feed_taste", 0).edit().putLong("${Starred.account()}|at", System.currentTimeMillis() - 4 * 3_600_000L).commit()
            settle()
            show("apps") { it.selectTab(Route.Apps) }
            compose.onAllNodes(hasText("example/weather", substring = true))[0].performTouchInput { down(centerLeft); repeat(4) { moveBy(androidx.compose.ui.geometry.Offset(viewConfiguration.touchSlop + width / 8f, 0f)) } }
            settle(4); picture("apps-swipe")
            compose.onAllNodes(isRoot()).onLast().performTouchInput { cancel() }
            settle()
            io.github.professorengineergit.tentako.features.repos.Apps.notYet("example/weather", 1L)
            settle()
            show("switch") { it.viewMenu = true }
            show("feed") { it.viewMenu = false; it.selectTab(Route.of(io.github.professorengineergit.tentako.data.TabId.FEED)) }
            compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(5)
            settle(); picture("feed-seen")
            compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(0)
            settle()
            compose.onAllNodes(hasText("coral", substring = true))[0].performTouchInput { longClick() }
            settle(); picture("feed-less")
            show("feed-more") { it.selectTab(Route.Apps); it.selectTab(Route.of(io.github.professorengineergit.tentako.data.TabId.FEED)) }
            compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(3)
            settle()
            val more = AppGraph.context.getString(io.github.professorengineergit.tentako.R.string.feed_show_all, 5)
            compose.onAllNodes(hasText(more)).fetchSemanticsNodes().firstOrNull()?.let { compose.onAllNodes(hasText(more))[0].performClick() }
            settle()
            compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(4)
            settle(); picture("feed-more")
            show("reports") { it.selectTab(Route.Work) }
            show("search") { it.selectTab(Route.Explore) }
            show("report") { it.navigate(Route.Screen("issues", listOf("report"))) }
            show("form") { it.replaceTop(Route.Screen("issues", listOf("example/reef", "new"))) }
            show("repo") { it.selectTab(Route.Apps); it.navigate(Route.Screen("repos", listOf("example/reef"))) }
            show("discussions") { it.replaceTop(Route.Screen("people", listOf("example/reef", "discussions"))) }
            show("settings") { it.navigate(Route.SettingsPage("general")) }
            show("all-switch") { it.selectTab(Route.Inbox); it.setSimple(false); it.viewMenu = true }
            scenario.onActivity { it.setContent { TentakoTheme(AppGraph.settings.value) { MarkerPage(0, 2, sample(), true, SAMPLE, {}, {}, {}, {}) } } }
            settle(); picture("marker")
            AppGraph.settings.update { it.copy(winter = Winter(newYear = false)) }
            scenario.onActivity { it.setContent { TentakoTheme(AppGraph.settings.value) { ViewStartScreen {} } } }
            settle(20); picture("start-snow")
            AppGraph.session.signOut()
        }
    }

    private fun sample(): Bitmap = Bitmap.createBitmap(720, 1400, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b)
        c.drawColor(Color.WHITE)
        val p = Paint().apply { color = Color.LTGRAY }
        repeat(10) { c.drawRect(60f, 120f + it * 120, 560f - it * 20, 160f + it * 120, p) }
    }

    @Test fun upright() = shoot("upright")

    @Test @Config(qualifiers = "+de-notnight") fun german() = shoot("de")

    @Test @Config(qualifiers = "w800dp-h1280dp-night-hdpi") fun tablet() = shoot("tablet")

    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-hdpi") fun wide() = shoot("wide")

    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xhdpi") fun lying() = shoot("lying")

    @Test @Config(qualifiers = "zh-rCN-w360dp-h740dp-night-xhdpi") fun chinese() = shoot("zh")

    @Test @Config(qualifiers = "vi-w360dp-h740dp-notnight-xhdpi") fun vietnamese() = shoot("vi")

    @Test @Config(qualifiers = "de-w360dp-h740dp-night-xhdpi") fun hugeFont() {
        RuntimeEnvironment.setFontScale(2f)
        shoot("font200")
    }

    private companion object {
        val SAMPLE = listOf(PictureMark(MarkKind.HIDE, listOf(Spot(0.1f, 0.16f), Spot(0.7f, 0.21f))), PictureMark(MarkKind.BOX, listOf(Spot(0.06f, 0.4f), Spot(0.8f, 0.6f))))
    }
}
