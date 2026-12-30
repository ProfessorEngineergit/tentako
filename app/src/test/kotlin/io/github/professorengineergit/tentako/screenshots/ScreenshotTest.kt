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
import io.github.professorengineergit.tentako.data.WinterMode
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

// demo mode screenshots. `./gradlew :app:testFdroidDebugUnitTest -Pscreenshots --tests '*ScreenshotTest*'`, output in app/build/outputs/roborazzi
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
        "readme" to { m -> m.navigate(Route.Screen("repos", listOf("example/ink", "blob", "main", "README.md"))) },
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
            Onboarding.finishView()
            Onboarding.finishSetup()
        }
        AppGraph.settings.update { it.copy(layout = layout, winter = it.winter.with(WinterMode.OFF).copy(newYear = false)) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            settle()
            if (!signedIn) {
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/$variant/welcome.png")
                // strokes have lined up by now
                repeat(200) { compose.mainClock.advanceTimeBy(16) }
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/$variant/welcome-formed.png")
                // finger through the symbol stirs them up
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

    // dark first, most people use GitHub dark on a phone
    @Test fun dark() = shoot("dark")

    @Test @Config(qualifiers = "+notnight") fun light() = shoot("light")

    @Test @Config(qualifiers = "+de") fun german() = shoot("de")

    @Test @Config(qualifiers = "+zh-rCN") fun chinese() = shoot("zh", only = setOf("inbox", "explore", "stars", "thread", "repo", "pull-files", "settings", "work"))

    @Test @Config(qualifiers = "w840dp-h1200dp-night-xhdpi") fun tablet() = shoot("tablet", only = setOf("inbox", "thread", "repo", "pull-files"))

    @Test fun maintainer() = shoot("maintainer", layout = LayoutMode.MAINTAINER, only = setOf("inbox"))

    @Test fun welcome() = shoot("welcome", signedIn = false)

    @Test fun selection() {
        compose.mainClock.autoAdvance = false
        AppGraph.session.startDemo()
        Onboarding.finishWelcome()
        Onboarding.finishView()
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

    // a notification half way, then past the point where letting go does it
    @Test fun swiping() {
        compose.mainClock.autoAdvance = false
        AppGraph.session.startDemo()
        Onboarding.finishWelcome()
        Onboarding.finishView()
        Onboarding.finishSetup()
        ActivityScenario.launch(MainActivity::class.java).use {
            settle()
            val row = compose.onAllNodes(hasText("Swipe gestures", substring = true))[0]
            row.performTouchInput { down(Offset(width * 0.85f, centerY)); repeat(8) { moveBy(Offset(-width * 0.028f, 0f)); advanceEventTime(16) } }
            settle()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/dark/swipe-half.png")
            row.performTouchInput { repeat(10) { moveBy(Offset(-width * 0.03f, 0f)); advanceEventTime(16) } }
            settle()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/dark/swipe-armed.png")
            row.performTouchInput { cancel() }
        }
    }

    // sign-in with the enterprise switch on, then browsing as a guest
    @Test fun signInAndGuest() {
        compose.mainClock.autoAdvance = false
        Onboarding.finishWelcome()
        Onboarding.finishView()
        ActivityScenario.launch(MainActivity::class.java).use {
            settle()
            compose.onAllNodes(hasText("GitHub Enterprise Server"))[0].performClick()
            settle()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/dark/signin.png")
            AppGraph.session.startGuest()
            settle()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/dark/guest.png")
            AppGraph.session.leaveGuest()
        }
    }

    // pull to refresh: the octopus gathers out of particles as you pull
    @Test fun pulling() {
        compose.mainClock.autoAdvance = false
        AppGraph.session.startDemo()
        Onboarding.finishWelcome()
        Onboarding.finishView()
        Onboarding.finishSetup()
        ActivityScenario.launch(MainActivity::class.java).use {
            settle()
            val row = compose.onAllNodes(hasText("Swipe gestures", substring = true))[0]
            row.performTouchInput { down(Offset(width * 0.5f, 10f)); repeat(10) { moveBy(Offset(0f, 22f)); advanceEventTime(16) } }
            repeat(6) { compose.mainClock.advanceTimeBy(16) }
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/dark/pull-half.png")
            row.performTouchInput { repeat(10) { moveBy(Offset(0f, 30f)); advanceEventTime(16) } }
            repeat(30) { compose.mainClock.advanceTimeBy(16) }
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/dark/pull-full.png")
            row.performTouchInput { cancel() }
        }
    }

    // long press on the tab bar to arrange, drag a tab down from the tray into the bar
    @Test fun arranging() {
        compose.mainClock.autoAdvance = false
        AppGraph.session.startDemo()
        Onboarding.finishWelcome()
        Onboarding.finishView()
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
