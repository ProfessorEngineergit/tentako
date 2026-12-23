package io.github.professorengineergit.tentako.features.people

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnRepositoriesTest {
    private val repo = RepoSummary("ann/Paper-Boat", "Folds a boat", "Kotlin", null, 1, 0)

    @Test fun everyWordCounts() {
        assertTrue(matches(repo, "boat"))
        assertTrue(matches(repo, "PAPER  kotlin"))
        assertTrue(matches(repo, "ann folds"))
        assertFalse(matches(repo, "paper plane"))
        assertFalse(matches(repo.copy(description = null, language = null), "folds"))
    }
}
