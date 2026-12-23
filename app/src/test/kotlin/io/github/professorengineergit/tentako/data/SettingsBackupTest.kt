package io.github.professorengineergit.tentako.data

import org.junit.Assert.assertFalse
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.professorengineergit.tentako.screenshots.TestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApplication::class)
class SettingsBackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun anImportSurvivesTheNextStart() {
        val store = SettingsStore(context)
        store.update { it.copy(undoSeconds = 5, quietUntil = 7) }
        val file = """{"format": "tentako-settings", "version": 1, "files": {"settings": {"undoSeconds": {"string": "5"}, "quietUntil": {"int": 6}}}}"""
        SettingsBackup.apply(context, SettingsJson.decode(file), store)
        assertEquals(6, store.value.quietUntil)
        assertEquals(5, SettingsStore(context).value.undoSeconds)
    }

    @Test
    fun quietHoursComeBackAsTheyWere() {
        val night = Settings(quietFrom = 23, quietUntil = 6)
        val off = night.withQuietHours(false)
        assertFalse(off.quietHours)
        assertEquals(23 to 6, off.withQuietHours(true).let { it.quietFrom to it.quietUntil })
        assertEquals(12 to 14, Settings(quietFrom = 12, quietUntil = 14).withQuietHours(false).withQuietHours(true).let { it.quietFrom to it.quietUntil })
        // the same hour twice always meant off
        assertFalse(Settings(quietFrom = 5, quietUntil = 5).quietHours)
        assertTrue(Settings(quietFrom = 5, quietUntil = 5).withQuietHours(true).quietHours)
    }
}
