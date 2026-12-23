package io.github.professorengineergit.tentako.core

import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedFirstTest {
    private val now = 1_000_000L
    private var asked = 0
    private var savedAt: Long? = now - 600_000
    private var offline = false
    private var written = 0L

    /** like a screen: one main answer and one that may be missing */
    private suspend fun load(refresh: Boolean, extra: Boolean = true): Loaded<String> {
        val only = currentCoroutineContext()[SavedOnly]
        if (only != null) {
            only.used(savedAt ?: throw only.miss())
            val star = runCatching { if (extra) "*" else throw only.miss() }.getOrDefault("")
            return Loaded("old$star", now, null)
        }
        asked++
        if (offline) throw OfflineException(IOException())
        return Loaded("new", now, null)
    }

    private suspend fun shown(refresh: Boolean = false, extra: Boolean = true): List<Loaded<String>> {
        val out = mutableListOf<Loaded<String>>()
        SavedFirst.run(refresh, { now }, { written }, { load(it, extra) }) { out += it }
        return out
    }

    @Test fun theSavedCopyComesFirstWithItsRealAge() = runTest {
        val all = shown()
        assertEquals(listOf("old*", "new"), all.map { it.value })
        assertEquals(savedAt, all.first().fetchedAt)
    }

    @Test fun aYoungCopyIsEnough() = runTest {
        savedAt = now - 10_000
        assertEquals(listOf("old*"), shown().map { it.value })
        assertEquals(0, asked)
    }

    @Test fun pullingToRefreshAlwaysAsks() = runTest {
        savedAt = now - 10_000
        assertEquals(listOf("new"), shown(refresh = true).map { it.value })
    }

    @Test fun nothingHalfIsShown() = runTest {
        assertEquals(listOf("new"), shown(extra = false).map { it.value })
    }

    @Test fun nothingOlderThanTheLastChange() = runTest {
        savedAt = now - 10_000
        written = now - 5_000
        assertEquals(listOf("new"), shown().map { it.value })
    }

    @Test fun withoutAConnectionTheCopyStaysAndSaysSo() = runTest {
        offline = true
        assertEquals(listOf(null, Staleness.OFFLINE), shown().map { it.stale })
        savedAt = null
        assertTrue(runCatching { shown() }.exceptionOrNull() is OfflineException)
    }

    @Test fun whatNeedsNoAnswerIsLoadedOnce() = runTest {
        var times = 0
        val out = mutableListOf<Loaded<Int>>()
        SavedFirst.run(false, { now }, { 0 }, { times++; Loaded(1, now, null) }) { out += it }
        assertEquals(1, times)
        assertEquals(1, out.size)
    }
}
