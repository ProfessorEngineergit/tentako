package io.github.professorengineergit.tentako.screenshots

import android.os.Looper
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.professorengineergit.tentako.MainActivity
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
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

/** runs, logs and the form that starts a workflow */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "de-w360dp-h740dp-night-xhdpi", application = TestApplication::class)
class ActionsShotsTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Before fun setUp() = assumeTrue(System.getProperty("tentako.screenshots") == "true")

    private fun settle() = repeat(20) {
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(100)
    }

    private fun tour(variant: String) {
        compose.mainClock.autoAdvance = false
        AppGraph.session.startDemo()
        Onboarding.finishWelcome()
        Onboarding.finishView()
        Onboarding.finishSetup()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun open(vararg path: String) {
                scenario.onActivity { activity ->
                    val model = ViewModelProvider(activity)[MainViewModel::class.java]
                    model.selectTab(Route.Explore)
                    model.navigate(Route.Screen("actions", path.toList()))
                }
                settle()
            }
            fun string(id: Int) = AppGraph.context.getString(id)
            fun shot(name: String) {
                settle()
                captureScreenRoboImage("build/outputs/roborazzi/actions-$variant/$name.png")
            }
            fun back() {
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                settle()
            }
            open("example/ink"); shot("runs")
            compose.onAllNodes(hasContentDescription(string(R.string.more)))[0].performClick(); shot("runs-menu"); back()
            open("example/ink", "runs", "9001"); shot("running")
            open("example/ink", "runs", "9002"); shot("approval")
            open("example/ink", "runs", "9003"); shot("waiting")
            compose.onAllNodes(hasText(string(R.string.actions_review_deployments)))[0].performClick(); shot("review"); back()
            open("example/ink", "runs", "9004"); shot("failed")
            open("example/ink", "jobs", "90042", "logs"); shot("log")
            compose.onAllNodes(hasContentDescription(string(R.string.actions_search_log)))[0].performClick()
            settle()
            compose.onAllNodes(hasSetTextAction())[0].performTextInput("gradle"); repeat(8) { Thread.sleep(100); settle() }; shot("log-search")
            open("example/ink", "jobs", "90012", "logs"); shot("log-running")
            open("example/ink", "workflows"); shot("workflows")
            open("example/ink", "workflows", "2", "run"); shot("dispatch")
            open("example/ink", "workflows", "3", "run"); shot("dispatch-other")
            open("settings"); shot("settings")
        }
    }

    @Test fun small() = tour("small")
    @Test @Config(qualifiers = "de-w800dp-h360dp-land-night-xhdpi") fun landscape() = tour("land")
    @Test fun large() {
        RuntimeEnvironment.setFontScale(2f)
        tour("large")
    }
}
