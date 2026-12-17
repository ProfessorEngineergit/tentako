package io.github.professorengineergit.tentako.screenshots

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.professorengineergit.tentako.R
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The 512 px icon for store listings, drawn from the launcher icon so the two never differ. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w600dp-h600dp-mdpi", application = TestApplication::class)
class StoreIconTest {
    @get:Rule val compose = createComposeRule()

    @Before fun setUp() {
        assumeTrue(System.getProperty("tentako.screenshots") == "true")
    }

    @Test fun icon() {
        compose.setContent {
            val side = with(LocalDensity.current) { 512.toDp() }
            Box(Modifier.size(side).testTag("icon").background(colorResource(R.color.ic_background))) {
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
            }
        }
        compose.onNodeWithTag("icon").captureRoboImage("build/outputs/roborazzi/store/icon.png")
    }
}
