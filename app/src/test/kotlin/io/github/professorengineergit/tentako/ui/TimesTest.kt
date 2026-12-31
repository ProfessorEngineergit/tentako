package io.github.professorengineergit.tentako.ui

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.text.format.DateUtils
import androidx.test.core.app.ApplicationProvider
import io.github.professorengineergit.tentako.data.DateStyle
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TimesTest {
    private val before = Locale.getDefault()
    private val zone = TimeZone.getDefault()
    // 23 December 2025, noon
    private val now = 1_766_491_200_000L

    @Before fun utc() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After fun back() { Locale.setDefault(before); TimeZone.setDefault(zone) }

    private fun speaking(tag: String): Context {
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val app = ApplicationProvider.getApplicationContext<Context>()
        return app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(locale) })
    }

    private fun Context.within(ago: Long, style: DateStyle = DateStyle.RELATIVE) = formatTimeWithin(this, now - ago, style, now)

    @Test fun germanSentence() {
        val c = speaking("de")
        assertEquals("gerade eben", c.within(20_000))
        assertTrue(c.within(5 * DateUtils.MINUTE_IN_MILLIS), c.within(5 * DateUtils.MINUTE_IN_MILLIS).startsWith("vor 5"))
        assertEquals("gestern", c.within(DateUtils.DAY_IN_MILLIS))
        val old = c.within(24 * DateUtils.DAY_IN_MILLIS)
        assertTrue(old, old.startsWith("am 29."))
        assertTrue(c.within(20_000, DateStyle.EXACT).startsWith("am 23."))
    }

    @Test fun englishSentence() {
        val c = speaking("en-US")
        assertEquals("just now", c.within(20_000))
        assertEquals("yesterday", c.within(DateUtils.DAY_IN_MILLIS))
        assertTrue(c.within(5 * DateUtils.MINUTE_IN_MILLIS).startsWith("5 min"))
        val old = c.within(24 * DateUtils.DAY_IN_MILLIS)
        assertTrue(old, old.startsWith("on Nov"))
    }

    @Test fun chineseNeedsNothing() {
        val c = speaking("zh-CN")
        for (ago in listOf(20_000L, DateUtils.DAY_IN_MILLIS, 24 * DateUtils.DAY_IN_MILLIS))
            assertEquals(formatTime(c, now - ago, DateStyle.RELATIVE, now), c.within(ago))
    }

    @Test fun onItsOwnItKeepsTheCapital() {
        assertEquals("Gerade eben", formatTime(speaking("de"), now - 5, DateStyle.RELATIVE, now))
        assertEquals("Yesterday", formatTime(speaking("en"), now - DateUtils.DAY_IN_MILLIS, DateStyle.RELATIVE, now))
    }

    @Test fun behindFromThereIsNoSecondPreposition() {
        val c = speaking("de")
        assertEquals("gestern", formatTimeAfterFrom(c, now - DateUtils.DAY_IN_MILLIS, now))
        assertTrue(formatTimeAfterFrom(c, now - 24 * DateUtils.DAY_IN_MILLIS, now).startsWith("29."))
        assertTrue(formatTimeAfterFrom(speaking("en"), now - 24 * DateUtils.DAY_IN_MILLIS, now).startsWith("Nov"))
    }

    @Test fun bothNamesAnOldDayOnce() {
        val c = speaking("en")
        assertTrue("·" in formatTime(c, now - DateUtils.HOUR_IN_MILLIS, DateStyle.BOTH, now))
        assertFalse("·" in formatTime(c, now - 24 * DateUtils.DAY_IN_MILLIS, DateStyle.BOTH, now))
    }

    @Test fun germanTimesInsideASentence() {
        assertEquals("vor 5 Min.", withinSentence("Vor 5 Min.", Locale.GERMAN))
        assertEquals("12. Dez.", withinSentence("12. Dez.", Locale.GERMAN))
    }

    @Test fun `both dates may only break between them`() {
        assertEquals("3\u00a0hr.\u00a0ago\u00a0· Dec\u00a031", unbroken("3 hr. ago · Dec 31"))
    }
}
