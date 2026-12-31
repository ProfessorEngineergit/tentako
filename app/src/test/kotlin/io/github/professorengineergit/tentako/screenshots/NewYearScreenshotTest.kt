package io.github.professorengineergit.tentako.screenshots

import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.makeMeasureSpec
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import io.github.professorengineergit.tentako.R
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.professorengineergit.tentako.MainActivity
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Today
import io.github.professorengineergit.tentako.data.Winter
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Onboarding
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.SnowBurst
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.SwarmScene
import io.github.professorengineergit.tentako.ui.TentakoTheme
import java.time.LocalDate
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** the app as it looks on New Year's Eve, and when refreshing the day after */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xhdpi", application = TestApplication::class)
class NewYearScreenshotTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Before fun setUp() {
        assumeTrue(System.getProperty("tentako.screenshots") == "true")
        Snacks.clear()
        Today.fixed = LocalDate.of(2026, 12, 31)
    }

    @After fun tearDown() { Today.fixed = null }

    private fun settle(times: Int = 20) = repeat(times) {
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(100)
        Thread.sleep(5)
    }

    private fun shoot(variant: String) {
        compose.mainClock.autoAdvance = false
        AppGraph.settings.update { it.copy(simple = false, winter = Winter()) }
        fun picture(name: String) = compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/newyear-$variant/$name.png")
        Onboarding.finishWelcome()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun open(how: (MainViewModel) -> Unit) = scenario.onActivity { how(ViewModelProvider(it)[MainViewModel::class.java]) }
            settle(28); picture("start")
            Onboarding.finishView(); Onboarding.finishSetup()
            AppGraph.session.startDemo()
            open { it.selectTab(Route.Inbox) }
            settle(60); picture("inbox")
            val root = compose.onAllNodes(isRoot()).onLast()
            root.performTouchInput { down(center); repeat(6) { moveBy(Offset(0f, height / 14f)) } }
            settle(4); picture("pull")
            root.performTouchInput { up() }
            settle(20)
            scenario.onActivity { SnowBurst.fire(Offset(it.window.decorView.width / 2f, it.window.decorView.height * 0.45f)) }
            settle(9); picture("merge")
            root.performTouchInput { down(bottomCenter * 0.8f); repeat(8) { moveBy(Offset(0f, -height / 40f)) } }
            settle(3); picture("scrolled")
            root.performTouchInput { up() }
            settle(40)
            open { it.navigate(Route.Screen("people", listOf("stats"))) }
            settle(30); picture("stats")
            scenario.onActivity { it.setContent { TentakoTheme(AppGraph.settings.value) { SwarmScene(Modifier.fillMaxSize(), only = 3, centerFraction = 0.44f, sizeFraction = 0.42f, toFloor = true) } } }
            settle(30); picture("empty")
            for (layout in listOf(R.layout.widget_gold, R.layout.widget_gold_dark, R.layout.widget_gold_light)) scenario.onActivity {
                val view = it.layoutInflater.inflate(layout, android.widget.FrameLayout(it), false)
                it.setContentView(view)
                view.measure(makeMeasureSpec(700, EXACTLY), makeMeasureSpec(400, EXACTLY))
                view.layout(0, 0, 700, 400)
                view.captureRoboImage("build/outputs/roborazzi/newyear-$variant/widget-${it.resources.getResourceEntryName(layout)}.png")
            }
            AppGraph.session.signOut()
        }
    }

    @Test fun dark() = shoot("dark")

    @Test @Config(qualifiers = "+de-notnight") fun light() = shoot("light")
}
