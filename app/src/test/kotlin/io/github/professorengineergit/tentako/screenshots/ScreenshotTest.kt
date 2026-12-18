package io.github.professorengineergit.tentako.screenshots

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.professorengineergit.tentako.MainActivity
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.LayoutMode
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Onboarding
import io.github.professorengineergit.tentako.ui.Route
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

/**
 * Pictures of the app in demo mode, so a change to a screen can be looked at without a device.
 * Run with `./gradlew :app:testFdroidDebugUnitTest -Pscreenshots --tests '*ScreenshotTest*'`;
 * the images land in app/build/outputs/roborazzi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi", application = TestApplication::class)
class ScreenshotTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Before fun setUp() {
        assumeTrue(System.getProperty("tentako.screenshots") == "true")
    }

    private val screens: List<Pair<String, (MainViewModel) -> Unit>> = listOf(
        "inbox" to { m -> m.selectTab(Route.Inbox) },
        "work" to { m -> m.selectTab(Route.Work) },
        "explore" to { m -> m.selectTab(Route.Explore) },
        "you" to { m -> m.selectTab(Route.You) },
        "pulls" to { m -> m.selectTab(Route.Pulls) },
        "actions-hub" to { m -> m.selectTab(Route.ActionsHub) },
        "settings" to { m -> m.navigate(Route.Settings) },
        "thread" to { m -> m.navigate(Route.Thread("example/ink", 42)) },
        "issue" to { m -> m.navigate(Route.Thread("example/reef", 17)) },
        "repo" to { m -> m.navigate(Route.Screen("repos", listOf("example/ink"))) },
        "pull-files" to { m -> m.navigate(Route.Screen("pulls", listOf("example/ink", "42", "files"))) },
        "runs" to { m -> m.navigate(Route.Screen("actions", listOf("example/ink"))) },
        "profile" to { m -> m.navigate(Route.Screen("people", listOf("user", "coral"))) },
        "gists" to { m -> m.navigate(Route.Screen("people", listOf("gists"))) },
        "gist" to { m -> m.navigate(Route.Screen("people", listOf("gist", "aa11bb22cc33dd44ee55"))) },
        "discussions" to { m -> m.navigate(Route.Screen("people", listOf("discussions"))) },
        "feed" to { m -> m.navigate(Route.Feed) },
        "search-commits" to { m -> m.navigate(Route.Screen("repos", listOf("search", "commits", ""))) },
        "search-discussions" to { m -> m.navigate(Route.Screen("repos", listOf("search", "discussions", ""))) },
        "releases" to { m -> m.navigate(Route.Screen("repos", listOf("example/ink", "releases"))) },
        "security" to { m -> m.navigate(Route.Screen("repos", listOf("example/ink", "security"))) },
        "insights" to { m -> m.navigate(Route.Screen("repos", listOf("example/ink", "insights"))) },
        "stars" to { m -> m.navigate(Route.Screen("repos", listOf("stars"))) },
        "project" to { m -> m.navigate(Route.Screen("repos", listOf("project", "demo-project"))) },
        "wiki" to { m -> m.navigate(Route.Screen("repos", listOf("example/ink", "wiki"))) },
    )

    private fun settle() {
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.mainClock.advanceTimeBy(100)
        }
    }

    private fun shoot(variant: String, signedIn: Boolean = true, layout: LayoutMode = LayoutMode.DEFAULT, only: Set<String>? = null) {
        compose.mainClock.autoAdvance = false
        if (signedIn) {
            AppGraph.session.startDemo()
            Onboarding.finishWelcome()
            Onboarding.finishSetup()
        }
        AppGraph.settings.update { it.copy(layout = layout) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            settle()
            if (!signedIn) {
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/$variant/welcome.png")
                // A few seconds later the strokes have lined up into a symbol.
                repeat(200) { compose.mainClock.advanceTimeBy(16) }
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/$variant/welcome-formed.png")
                // A finger through the symbol stirs the strokes up.
                compose.onRoot().performTouchInput {
                    down(Offset(width * 0.35f, height * 0.22f))
                    repeat(12) { moveBy(Offset(width * 0.025f, height * 0.006f)); advanceEventTime(16) }
                }
                repeat(10) { shadowOf(Looper.getMainLooper()).idle(); compose.mainClock.advanceTimeBy(16) }
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/$variant/welcome-touch.png")
                compose.onRoot().performTouchInput { up() }
                return
            }
            for ((name, open) in screens) {
                if (only != null && name !in only) continue
                scenario.onActivity { activity ->
                    val model = ViewModelProvider(activity)[MainViewModel::class.java]
                    model.selectTab(Route.Inbox)
                    open(model)
                }
                settle()
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/$variant/$name.png")
            }
        }
    }

    // Dark first: most people who use GitHub on a phone use it dark.
    @Test fun dark() = shoot("dark")

    @Test @Config(qualifiers = "+notnight") fun light() = shoot("light")

    @Test @Config(qualifiers = "+de") fun german() = shoot("de")

    @Test @Config(qualifiers = "w840dp-h1200dp-night-xhdpi") fun tablet() = shoot("tablet", only = setOf("inbox", "thread", "repo", "pull-files"))

    @Test fun maintainer() = shoot("maintainer", layout = LayoutMode.MAINTAINER, only = setOf("inbox"))

    @Test fun welcome() = shoot("welcome", signedIn = false)

    /** A long press selects; taps then add more. */
    @Test fun selection() {
        compose.mainClock.autoAdvance = false
        AppGraph.session.startDemo()
        Onboarding.finishWelcome()
        Onboarding.finishSetup()
        ActivityScenario.launch(MainActivity::class.java).use {
            settle()
            compose.onAllNodes(hasText("Render SVG images", substring = true))[0].performTouchInput { longClick() }
            settle()
            compose.onAllNodes(hasText("Swipe gestures", substring = true))[0].performClick()
            settle()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/dark/inbox-selecting.png")
        }
    }

    /** A long press on the tab bar opens arranging; a tab dragged down from the tray joins the bar. */
    @Test fun arranging() {
        compose.mainClock.autoAdvance = false
        AppGraph.session.startDemo()
        Onboarding.finishWelcome()
        Onboarding.finishSetup()
        ActivityScenario.launch(MainActivity::class.java).use {
            settle()
            compose.onAllNodes(hasText("My work"))[0].performTouchInput { longClick(durationMillis = 1500) }
            settle()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/dark/arrange.png")
            compose.onAllNodes(hasText("Feed"))[0].performTouchInput {
                down(center)
                repeat(20) { moveBy(Offset(-8f, 30f)); advanceEventTime(16) }
            }
            settle()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/dark/arrange-dragging.png")
            compose.onAllNodes(hasText("Feed"))[0].performTouchInput { up() }
            settle()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/dark/arrange-done.png")
        }
    }

    @Test fun largeFont() {
        RuntimeEnvironment.setFontScale(1.5f)
        shoot("font150", only = setOf("inbox", "thread", "repo", "settings", "you"))
    }
}
