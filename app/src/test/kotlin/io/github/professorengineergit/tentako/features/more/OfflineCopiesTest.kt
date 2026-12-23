package io.github.professorengineergit.tentako.features.more

import io.github.professorengineergit.tentako.features.repos.OfflineRepos
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineCopiesTest {
    private val copy = OfflineRepos.Saved("o/r", "main", "abc", files = 1, bytes = 1, savedAt = 100)

    @Test fun oldOnceSomethingWasPushed() {
        assertTrue(movedOn(copy, 101))
        assertFalse(movedOn(copy, 100))
        assertFalse(movedOn(copy, null))
    }
}
