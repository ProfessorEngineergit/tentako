package io.github.professorengineergit.tentako.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.Settings
import io.github.professorengineergit.tentako.data.Today
import io.github.professorengineergit.tentako.data.Winter
import io.github.professorengineergit.tentako.data.WinterMode
import io.github.professorengineergit.tentako.screenshots.TestApplication
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = TestApplication::class)
class NewYearGreetingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @After fun tearDown() { Today.fixed = null; ShadowToast.reset() }

    private fun open(day: LocalDate, motion: MotionLevel, winter: Winter = Winter()) {
        Today.fixed = day
        compose.mainClock.autoAdvance = false
        compose.setContent { CompositionLocalProvider(LocalSettings provides Settings(motion = motion, winter = winter)) { NewYear() } }
        // the show takes 7.6 seconds
        repeat(120) { compose.mainClock.advanceTimeBy(100); shadowOf(Looper.getMainLooper()).idle() }
    }

    private fun text(id: Int) = compose.activity.getString(id)

    @Test fun afterTheShowOnTheFirst() {
        open(LocalDate.of(2027, 1, 1), MotionLevel.FULL)
        assertEquals(text(R.string.newyear_day), ShadowToast.getTextOfLatestToast())
        assertEquals(false, Onboarding.greet(LocalDate.of(2027, 1, 1)))
    }

    @Test fun withoutMotionAndWinter() {
        open(LocalDate.of(2027, 1, 1), MotionLevel.OFF, Winter().with(WinterMode.OFF))
        assertEquals(text(R.string.newyear_day), ShadowToast.getTextOfLatestToast())
    }

    @Test fun notWhenSwitchedOff() {
        open(LocalDate.of(2027, 1, 1), MotionLevel.OFF, Winter(newYear = false))
        assertNull(ShadowToast.getLatestToast())
    }

    @Test fun notOnTheThird() {
        open(LocalDate.of(2027, 1, 3), MotionLevel.OFF)
        assertNull(ShadowToast.getLatestToast())
    }
}
