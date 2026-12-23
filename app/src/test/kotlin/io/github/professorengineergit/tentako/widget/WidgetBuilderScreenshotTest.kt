package io.github.professorengineergit.tentako.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.screenshots.TestApplication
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "de-w411dp-h891dp-night-xhdpi", application = TestApplication::class)
class WidgetBuilderScreenshotTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Before fun onlyWhenAsked() = assumeTrue(System.getProperty("tentako.screenshots") == "true")

    private fun settle() = repeat(20) {
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(100)
    }

    private fun shoot(variant: String, kinds: List<WidgetKind> = WidgetKind.entries, pages: Int = 5) {
        compose.mainClock.autoAdvance = false
        AppGraph.session.startDemo()
        for (kind in kinds) {
            val intent = Intent(RuntimeEnvironment.getApplication(), WidgetBuilderActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 99).putExtra(WidgetBuilderActivity.EXTRA_KIND, kind.name)
            ActivityScenario.launch<WidgetBuilderActivity>(intent).use {
                settle()
                for (page in 0 until pages) {
                    compose.onRoot().captureRoboImage("build/outputs/roborazzi/builder-$variant/${kind.name.lowercase()}-$page.png")
                    // above the bottom bar, and in the right half, where the options are in landscape
                    compose.onRoot().performTouchInput {
                        swipe(Offset(width * 0.75f, height * 0.68f), Offset(width * 0.75f, height * 0.38f), durationMillis = 600)
                    }
                    settle()
                }
            }
        }
    }

    @Test fun dark() = shoot("dark")
    @Test @Config(qualifiers = "+notnight") fun light() = shoot("light", pages = 2)
    @Test @Config(qualifiers = "+w891dp-h411dp-land") fun landscape() = shoot("land", pages = 2)
    @Test @Config(qualifiers = "+w320dp-h568dp") fun smallLargeFont() {
        RuntimeEnvironment.setFontScale(2f)
        shoot("small-font2", pages = 7)
    }
}
