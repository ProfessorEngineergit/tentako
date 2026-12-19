package io.github.professorengineergit.tentako.screenshots

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.professorengineergit.tentako.MainActivity
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.Onboarding
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// frames of dragging tabs around, stitched into a GIF for the README
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xhdpi", application = TestApplication::class)
class ArrangeFramesTest {
    @get:Rule val compose = createEmptyComposeRule()
    private var frame = 0

    @Before fun setUp() {
        assumeTrue(System.getProperty("tentako.screenshots") == "true")
    }

    private fun tick(ms: Long = 40) {
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(ms)
    }

    private fun shot() {
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/arrange-frames/%03d.png".format(frame++))
    }

    private fun hold(frames: Int) = repeat(frames) { tick(); shot() }

    // root coordinates, so the pointer doesn't depend on which node still shows the label
    private fun drag(label: String, step: Offset, steps: Int) {
        // skip the real tab bar under the panel
        val height = compose.onRoot().fetchSemanticsNode().boundsInRoot.height
        val start = compose.onAllNodes(hasText(label), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.boundsInRoot.bottom < height * 0.93f }.maxBy { it.boundsInRoot.top }.boundsInRoot.center
        compose.onRoot().performTouchInput { down(start) }
        hold(4)
        repeat(steps) {
            compose.onRoot().performTouchInput { moveBy(step); advanceEventTime(40) }
            tick(); shot()
        }
        compose.onRoot().performTouchInput { up() }
        hold(8)
    }

    @Test fun frames() {
        compose.mainClock.autoAdvance = false
        AppGraph.session.startDemo()
        Onboarding.finishWelcome()
        Onboarding.finishSetup()
        ActivityScenario.launch(MainActivity::class.java).use {
            repeat(20) { tick(100) }
            hold(6)
            compose.onAllNodes(hasText("My work"))[0].performTouchInput { longClick(durationMillis = 1500) }
            repeat(10) { tick(); shot() }
            hold(6)
            drag("Explore", Offset(4f, -30f), 16)
            drag("Feed", Offset(-6f, 36f), 22)
            hold(10)
        }
    }
}
