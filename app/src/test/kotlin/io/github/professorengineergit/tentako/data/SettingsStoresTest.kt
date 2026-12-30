package io.github.professorengineergit.tentako.data

import kotlinx.serialization.json.Json
import io.github.professorengineergit.tentako.ui.SavedReply
import io.github.professorengineergit.tentako.ui.SavedReplies
import io.github.professorengineergit.tentako.background.AutoBackup
import io.github.professorengineergit.tentako.background.BackupEvery
import io.github.professorengineergit.tentako.background.ReleaseWatch
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.professorengineergit.tentako.features.actions.ActionsSettingsStore
import io.github.professorengineergit.tentako.features.issues.IssuesSettings
import io.github.professorengineergit.tentako.features.people.PeopleSettings
import io.github.professorengineergit.tentako.features.pulls.PullsSettings
import io.github.professorengineergit.tentako.features.repos.ReposSettings
import io.github.professorengineergit.tentako.features.repos.ReposHistory
import io.github.professorengineergit.tentako.screenshots.TestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
// a sandbox of its own: the stores live as long as the process and keep the files of the test that started the app first
@Config(sdk = [35], application = TestApplication::class, instrumentedPackages = ["tentako.own.sandbox"])
class SettingsStoresTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    // for the same reason the only test in here
    @Test
    fun storesOfTheAreas() {
        aBackupBeforeAnyChangeIsNotEmpty()
        everySettingTheAppWritesCanBeImported()
        anImportSurvivesALaterChange()
        savedRepliesComeAlongAndNoneIsLost()
        pinsComeAlongAndNoneIsLost()
        theAutomaticBackupWritesAndSaysWhenItCannot()
    }

    private fun pinsComeAlongAndNoneIsLost() {
        ReposHistory.togglePin("octo/ink")
        ReposHistory.togglePin("octo/reef")
        val file = java.io.File(context.cacheDir, "pins.json")
        runBlocking { SettingsBackup.export(context, android.net.Uri.fromFile(file)) }
        ReposHistory.clearPins()
        ReposHistory.togglePin("octo/new")
        SettingsBackup.apply(context, SettingsJson.decode(file.readText()), AppGraph.settings)
        assertEquals(listOf("octo/new", "octo/ink", "octo/reef"), ReposHistory.state.value.pinned)
    }

    private fun theAutomaticBackupWritesAndSaysWhenItCannot() {
        val file = java.io.File(context.cacheDir, "auto.json")
        runBlocking { AutoBackup.use(context, android.net.Uri.fromFile(file), BackupEvery.WEEK) }
        assertTrue("pins" in SettingsJson.decode(file.readText()))
        assertTrue(AutoBackup.state.value.savedAt > 0)
        file.delete()
        runBlocking { AutoBackup.saveIfDue(context) }
        assertTrue(file.exists())
        runBlocking { AutoBackup.use(context, android.net.Uri.fromFile(java.io.File(context.cacheDir, "gone/auto.json")), BackupEvery.WEEK) }
        assertTrue(AutoBackup.state.value.failed)
        assertEquals(0L, AutoBackup.state.value.savedAt)
    }

    private fun aBackupBeforeAnyChangeIsNotEmpty() {
        val file = java.io.File(context.cacheDir, "backup.json")
        val written = runBlocking { SettingsBackup.export(context, android.net.Uri.fromFile(file)) }
        val read = SettingsJson.decode(file.readText())
        assertEquals(written, read.values.sumOf { it.size })
        assertEquals(SettingsJson.FILES.keys - setOf("saved_replies", SettingsJson.PINS, SettingsJson.SNOOZES), read.keys)
    }

    /** a new setting has to be added to SettingsJson.SHAPES, or an import would silently leave it out */
    private fun everySettingTheAppWritesCanBeImported() {
        AppGraph.settings.update { it }
        ActionsSettingsStore.update { it }
        IssuesSettings.update { it }
        PeopleSettings.update { it }
        PullsSettings.update { it }
        ReposSettings.update { it }
        ReleaseWatch.update { it }
        SavedReplies.add("Thanks!")
        (SettingsJson.FILES - setOf(SettingsJson.PINS, SettingsJson.SNOOZES)).forEach { (file, skipped) ->
            val values = context.getSharedPreferences(file, 0).all
            assertTrue(file, values.isNotEmpty())
            values.filterKeys { it !in skipped }.forEach { (key, value) ->
                assertTrue("$file/$key = $value", SettingsJson.fits(file, key, value!!))
            }
        }
    }

    /** the stores keep their values in memory and write all of them with every change */
    private fun anImportSurvivesALaterChange() {
        IssuesSettings.update { it.copy(triageLabel = "old") }
        PullsSettings.update { it.copy(tabWidth = 4) }
        ActionsSettingsStore.update { it.copy(logFontSize = 12) }
        ReposSettings.update { it.copy(fontSize = 13) }
        PeopleSettings.update { it.copy(math = true) }
        ReleaseWatch.update { it.copy(repos = setOf("octo/old")) }
        val file = """{"format": "tentako-settings", "version": 1, "files": {
            "issues": {"triageLabel": {"string": "new"}}, "pulls_settings": {"tabWidth": {"int": 2}}, "actions_settings": {"logFontSize": {"int": 16}},
            "repos_settings": {"fontSize": {"int": 20}}, "people_settings": {"math": {"bool": false}}, "release_watch": {"repos": {"strings": ["octo/ink"]}, "hours": {"int": 6}}}}"""
        SettingsBackup.apply(context, SettingsJson.decode(file), AppGraph.settings)
        IssuesSettings.update { it.copy(hideBots = true) }
        PullsSettings.update { it.copy(wrap = true) }
        ActionsSettingsStore.update { it.copy(wrapLines = true) }
        ReposSettings.update { it.copy(wrap = true) }
        PeopleSettings.update { it.copy(wrapCode = true) }
        ReleaseWatch.update { it.copy(preReleases = true) }
        fun saved(file: String, key: String) = context.getSharedPreferences(file, 0).all[key]
        assertEquals("new", saved("issues", "triageLabel"))
        assertEquals(2, saved("pulls_settings", "tabWidth"))
        assertEquals(16, saved("actions_settings", "logFontSize"))
        assertEquals(20, saved("repos_settings", "fontSize"))
        assertEquals(false, saved("people_settings", "math"))
        assertEquals(setOf("octo/ink"), saved("release_watch", "repos"))
        assertEquals(6, saved("release_watch", "hours"))
    }

    private fun savedRepliesComeAlongAndNoneIsLost() {
        SavedReplies.add("Thanks!")
        SavedReplies.add("Mine")
        val text = SettingsJson.encode(mapOf("saved_replies" to context.getSharedPreferences("saved_replies", 0).all))
        SavedReplies.remove(SavedReply("Thanks!", "Thanks!"))
        SavedReplies.add("Later")
        SettingsBackup.apply(context, SettingsJson.decode(text), AppGraph.settings)
        assertEquals(setOf("Mine", "Later", "Thanks!"), context.getSharedPreferences("saved_replies", 0).getString("own", null)!!.let { Json.decodeFromString<List<SavedReply>>(it) }.map { it.body }.toSet())
        // from before the replies had a place of their own
        val old = """{"format": "tentako-settings", "version": 1, "files": {"issues": {"snippets": {"string": "[{\"title\": \"a\", \"body\": \"Older\"}]"}}}}"""
        SettingsBackup.apply(context, SettingsJson.decode(old), AppGraph.settings)
        assertTrue(SavedReplies.mine.value.any { it.body == "Older" })
    }
}
