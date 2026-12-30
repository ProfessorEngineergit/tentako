package io.github.professorengineergit.tentako.screenshots

import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import android.graphics.Insets
import android.graphics.Rect
import android.os.Looper
import android.view.DisplayCutout
import android.view.WindowInsets
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onLast
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.professorengineergit.tentako.MainActivity
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.LayoutMode
import io.github.professorengineergit.tentako.data.WinterMode
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Onboarding
import io.github.professorengineergit.tentako.ui.Page
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.R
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

// frame, bars and first-run screens in the windows that break layouts: sideways with cutout and button bar, split, large font
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xhdpi", application = TestApplication::class)
class ShellScreenshotTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Before fun setUp() {
        Snacks.clear()
        assumeTrue(System.getProperty("tentako.screenshots") == "true")
    }

    private fun settle(times: Int = 20) = repeat(times) {
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(100)
    }

    /** dp; the button bar sits at the end when lying down */
    private fun bars(scenario: ActivityScenario<MainActivity>, top: Int, bottom: Int, left: Int, right: Int) = scenario.onActivity { activity ->
        val d = activity.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, px(top), 0, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, px(right), px(bottom)))
            .setInsets(WindowInsets.Type.displayCutout(), Insets.of(px(left), 0, 0, 0))
        if (left > 0) insets.setDisplayCutout(DisplayCutout(Insets.of(px(left), 0, 0, 0), Rect(0, px(100), px(left), px(160)), null, null, null))
        activity.window.decorView.dispatchApplyWindowInsets(insets.build())
    }

    private fun shoot(variant: String, lying: Boolean, layout: LayoutMode = LayoutMode.DEFAULT, only: Set<String>? = null) {
        compose.mainClock.autoAdvance = false
        AppGraph.settings.update { it.copy(layout = layout, winter = it.winter.with(WinterMode.OFF).copy(newYear = false)) }
        fun picture(name: String) = compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/shell-$variant/$name.png")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val inset = { if (lying) bars(scenario, 24, 0, 40, 48) else bars(scenario, 36, 24, 0, 0) }
            settle(3); inset(); settle(45)
            if (only == null) {
                picture("welcome")
                compose.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(2)
                settle(10); picture("welcome3")
                Onboarding.finishWelcome()
                settle(); picture("view")
                Onboarding.finishView()
                settle(); picture("signin")
            }
            Onboarding.finishWelcome()
            Onboarding.finishView()
            Onboarding.resetSetup()
            AppGraph.session.startDemo()
            if (only == null) { settle(); picture("setup") }
            Onboarding.finishSetup()
            settle()
            val screens = listOf<Pair<String, (MainViewModel) -> Unit>>(
                "inbox" to { m -> m.selectTab(Route.Inbox) },
                "pulls" to { m -> m.selectTab(Route.Pulls) },
                "hub" to { m -> m.selectTab(Route.ActionsHub) },
                "dashboard" to { m -> m.selectTab(Route.Dashboard) },
                "settings" to { m -> m.navigate(Route.Settings) },
            ) + Page.entries.map { page -> "settings-${page.key}" to { m: MainViewModel -> m.navigate(Route.SettingsPage(page.key)) } } + listOf<Pair<String, (MainViewModel) -> Unit>>(
                "thread" to { m -> m.navigate(Route.Thread("example/ink", 42)) },
                "issues" to { m -> m.navigate(Route.Screen("issues", listOf("example/reef", "issues"))) },
                "accounts" to { m -> m.accountSheet = true },
                "layout" to { m -> m.accountSheet = false; m.layoutSheet = true },
                "arrange" to { m -> m.layoutSheet = false; m.arranging = true },
                "snack" to { m -> m.arranging = false; Snacks.show(Snack(R.string.snack_done, action = R.string.undo)) },
            )
            for ((name, open) in screens) {
                if (only != null && name !in only) continue
                scenario.onActivity { activity ->
                    val model = ViewModelProvider(activity)[MainViewModel::class.java]
                    model.selectTab(Route.Inbox)
                    open(model)
                }
                settle(12)
                picture(name)
            }
            AppGraph.session.signOut()
        }
    }

    @Test fun upright() = shoot("upright", lying = false)

    @Test @Config(qualifiers = "+de-notnight") fun german() = shoot("de", lying = false)

    @Test @Config(qualifiers = "w640dp-h360dp-land-night-xhdpi") fun lying() = shoot("lying", lying = true)

    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xhdpi") fun lyingLarge() = shoot("lying-large", lying = true)

    @Test @Config(qualifiers = "w360dp-h400dp-night-xhdpi") fun split() = shoot("split", lying = false)

    @Test @Config(qualifiers = "w800dp-h1280dp-night-hdpi") fun tablet() = shoot("tablet", lying = false)

    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-hdpi") fun tabletWide() = shoot("wide", lying = false)

    @Test @Config(qualifiers = "de-w360dp-h740dp-night-xhdpi") fun hugeFont() {
        RuntimeEnvironment.setFontScale(2f)
        shoot("font200", lying = false)
    }

    @Test fun minimal() = shoot("minimal", lying = false, layout = LayoutMode.MINIMAL, only = setOf("inbox", "pulls", "settings", "thread", "layout"))

    @Test fun topTabs() = shoot("top-tabs", lying = false, layout = LayoutMode.TOP_TABS, only = setOf("inbox", "pulls", "settings", "thread", "layout"))

    @Test @Config(qualifiers = "w360dp-h740dp-notnight-xhdpi") fun small() = shoot("small", lying = false)

    @Test @Config(qualifiers = "zh-rCN-w360dp-h740dp-night-xhdpi") fun chinese() = shoot("zh", lying = false)
}
