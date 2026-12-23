package io.github.professorengineergit.tentako.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.professorengineergit.tentako.features.actions.ActionsSettingsStore
import io.github.professorengineergit.tentako.features.issues.IssuesSettings
import io.github.professorengineergit.tentako.features.people.PeopleSettings
import io.github.professorengineergit.tentako.features.pulls.PullsSettings
import io.github.professorengineergit.tentako.features.repos.ReposSettings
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

    /** a new setting has to be added to SettingsJson.SHAPES, or an import would silently leave it out */
    @Test
    fun everySettingTheAppWritesCanBeImported() {
        AppGraph.settings.update { it }
        ActionsSettingsStore.update { it }
        IssuesSettings.update { it }
        PeopleSettings.update { it }
        PullsSettings.update { it }
        ReposSettings.update { it }
        SettingsJson.FILES.forEach { (file, skipped) ->
            val values = context.getSharedPreferences(file, 0).all
            assertTrue(file, values.isNotEmpty())
            values.filterKeys { it !in skipped }.forEach { (key, value) ->
                assertTrue("$file/$key = $value", SettingsJson.fits(file, key, value!!))
            }
        }
    }

    @Test
    fun anImportSurvivesTheNextStart() {
        val store = SettingsStore(context)
        store.update { it.copy(undoSeconds = 5, quietUntil = 7) }
        val file = """{"format": "tentako-settings", "version": 1, "files": {"settings": {"undoSeconds": {"string": "5"}, "quietUntil": {"int": 6}}}}"""
        SettingsBackup.apply(context, SettingsJson.decode(file), store)
        assertEquals(6, store.value.quietUntil)
        assertEquals(5, SettingsStore(context).value.undoSeconds)
    }
}
