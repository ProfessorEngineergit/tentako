package io.github.professorengineergit.tentako.data

import android.content.Context
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.SubjectKind
import io.github.professorengineergit.tentako.screenshots.TestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = TestApplication::class)
class SnoozesTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("snoozes", Context.MODE_PRIVATE)
    private var now = 1_000L
    private val server = "ann@ghe.example.com:8443"

    private fun snoozes(active: String = "ann") = Snoozes(context) { now }.apply { owner = { active } }

    private fun thread(id: String, account: String? = null, at: Long = 10) =
        Notification(id, "o/r", "Title $id", SubjectKind.ISSUE, Reason.MENTION, true, at, 7, "https://github.com/o/r/issues/7", account = account)

    @Before fun empty() = prefs.edit().clear().commit().let { }

    private fun three() = snoozes().apply {
        snooze(thread("mine"), 5_000)
        snooze(thread("bobs", "bob"), 5_000)
        snooze(thread("work", server), 5_000)
    }

    @Test fun anAccountThatDidNotLoadKeepsItsSnoozes() {
        val s = three()
        s.prune(emptyList(), complete = setOf("ann"))
        assertEquals(setOf("bobs", "work"), s.state.value.keys)
        s.prune(listOf(thread("bobs", "bob")), complete = setOf("ann", "bob", server))
        assertEquals(setOf("bobs"), s.state.value.keys)
    }

    @Test fun aSettingsFileBringsSnoozesBack() {
        three()
        val saved = prefs.all.mapValues { it.value as Any }
        val file = SettingsJson.encode(mapOf(SettingsJson.SNOOZES to saved))
        prefs.edit().clear().commit()
        val fresh = snoozes()
        fresh.snooze(thread("new"), 9_000)
        fresh.bring(SettingsJson.decode(file).getValue(SettingsJson.SNOOZES) + ("over" to "900:10"))
        assertEquals(setOf("mine", "bobs", "work", "new"), fresh.state.value.keys)
        assertTrue(snoozes().isSnoozed(thread("work", server)))
    }

    @Test fun nothingIsDroppedWhenNobodySaysWhatLoaded() {
        val s = three()
        s.prune(emptyList())
        assertEquals(3, s.state.value.size)
        now = 5_001
        s.prune(emptyList())
        assertTrue(s.state.value.isEmpty())
    }

    @Test fun theAccountSurvivesARestartAndASwitch() {
        three()
        val later = snoozes(active = "bob")
        later.prune(emptyList(), complete = setOf("bob"))
        assertEquals(setOf("mine", "work"), later.state.value.keys)
        later.prune(emptyList(), complete = setOf(server))
        assertEquals(setOf("mine"), later.state.value.keys)
    }

    @Test fun oldEntriesWithoutAnAccountStayUntilTheirTime() {
        prefs.edit().putString("old", "5000:10").commit()
        val s = snoozes()
        s.prune(emptyList(), complete = setOf("ann"))
        assertTrue(s.isSnoozed(thread("old")))
        assertFalse(s.isSnoozed(thread("old", at = 11)))
        now = 5_001
        assertFalse(s.isSnoozed(thread("old")))
    }

    @Test fun withoutATimeOnlyNewActivityBringsItBack() {
        snoozes().snooze(thread("quiet"), Snoozes.UNTIL_NEWS)
        now = 1_000L * 60 * 60 * 24 * 3650
        val s = snoozes()
        s.prune(listOf(thread("quiet")), complete = setOf("ann"))
        assertTrue(s.isSnoozed(thread("quiet")))
        assertFalse(s.isSnoozed(thread("quiet", at = 11)))
    }
}
