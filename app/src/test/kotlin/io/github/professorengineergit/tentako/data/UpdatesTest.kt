package io.github.professorengineergit.tentako.data

import io.github.professorengineergit.tentako.features.repos.Release
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    @Test
    fun comparesVersionsByNumberNotText() {
        assertTrue(Updates.newer("v1.10.0", "1.9.3"))
        assertTrue(Updates.newer("1.4", "1.3.9"))
        assertFalse(Updates.newer("v1.3.0", "1.3.0"))
        assertFalse(Updates.newer("1.3", "1.3.0"))
        assertFalse(Updates.newer("1.2.9", "1.3.0"))
        assertTrue(Updates.newer("2.0.0-beta", "1.9.0"))
    }

    @Test
    fun aClockSetBackDoesNotStopTheChecks() {
        val hour = 3_600_000L
        assertFalse(Updates.due(now = 100 * hour, last = 100 * hour - 5_000))
        assertTrue(Updates.due(now = 100 * hour, last = 99 * hour))
        assertTrue(Updates.due(now = 100 * hour, last = 200 * hour))
    }

    @Test
    fun laterKeepsTheSheetAwayForAWhileOnlyForThatVersion() {
        val hour = 3_600_000L
        fun wanted(version: String, now: Long) = Updates.wanted(version, skipped = "1.8.0", later = "1.8.1", laterAt = 100 * hour, now = now)
        assertFalse(wanted("1.8.1", 101 * hour))
        assertTrue(wanted("1.8.1", 113 * hour))
        assertTrue(wanted("1.8.2", 101 * hour))
        assertFalse(wanted("1.8.0", 500 * hour))
    }

    @Test
    fun aLateCheckLeavesTheOpenSheetAlone() {
        val release = Release("v1", null, "", draft = false, prerelease = false, publishedAt = 1, author = null, assets = emptyList(), webUrl = "")
        fun version(name: String) = Updates.Available(name, release, "")
        val open = version("1.8.1")
        assertSame(open, Updates.shown(open, version("1.8.1"), wanted = false))
        assertEquals("1.8.2", Updates.shown(open, version("1.8.2"), wanted = true)?.version)
        assertNull(Updates.shown(null, version("1.8.1"), wanted = false))
        assertSame(open, Updates.shown(open, null, wanted = false))
        assertNull(Updates.shown(null, null, wanted = false))
    }

    @Test
    fun readsTheChecksumsGitHubGives() {
        val body = """{"assets":[{"name":"a.apk","digest":"sha256:AB12"},{"name":"b.apk","digest":null},{"name":"c.apk"}]}"""
        assertEquals(mapOf("a.apk" to "ab12"), Updates.digests(body))
        assertEquals(emptyMap<String, String>(), Updates.digests("[]"))
        val file = File.createTempFile("update", ".apk").apply { writeText("abc"); deleteOnExit() }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Updates.sha256(file))
    }
}
