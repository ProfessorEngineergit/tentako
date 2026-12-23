package io.github.professorengineergit.tentako.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CheckStateTest {
    @Test
    fun readsStatusAndConclusion() {
        val table = mapOf(
            ("completed" to "success") to CheckState.SUCCESS,
            ("completed" to "failure") to CheckState.FAILURE,
            ("completed" to "timed_out") to CheckState.FAILURE,
            ("completed" to "startup_failure") to CheckState.FAILURE,
            ("completed" to "action_required") to CheckState.ACTION_REQUIRED,
            ("completed" to "stale") to CheckState.NEUTRAL,
            ("completed" to "neutral") to CheckState.NEUTRAL,
            ("completed" to "skipped") to CheckState.SKIPPED,
            ("completed" to "cancelled") to CheckState.CANCELLED,
            ("completed" to null) to CheckState.NEUTRAL,
            ("completed" to "something_new") to CheckState.NEUTRAL,
            ("in_progress" to null) to CheckState.PENDING,
            ("queued" to null) to CheckState.QUEUED,
            ("requested" to null) to CheckState.QUEUED,
            ("waiting" to null) to CheckState.QUEUED,
            ("pending" to null) to CheckState.QUEUED,
        )
        table.forEach { (answer, state) -> assertEquals("$answer", state, CheckState.of(answer.first, answer.second)) }
    }

    @Test
    fun readsCommitStatusesAndRollups() {
        assertEquals(CheckState.SUCCESS, CheckState.ofStatus("success"))
        assertEquals(CheckState.SUCCESS, CheckState.ofStatus("SUCCESS"))
        assertEquals(CheckState.FAILURE, CheckState.ofStatus("ERROR"))
        assertEquals(CheckState.PENDING, CheckState.ofStatus("EXPECTED"))
        assertEquals(CheckState.PENDING, CheckState.ofStatus(null))
    }

    @Test
    fun theWorstOneSpeaksForAll() {
        assertEquals(CheckState.FAILURE, CheckState.worst(listOf(CheckState.SUCCESS, CheckState.PENDING, CheckState.FAILURE)))
        assertEquals(CheckState.ACTION_REQUIRED, CheckState.worst(listOf(CheckState.PENDING, CheckState.ACTION_REQUIRED)))
        // skipped ones don't make a green result grey
        assertEquals(CheckState.SUCCESS, CheckState.worst(listOf(CheckState.SKIPPED, CheckState.SUCCESS)))
        assertNull(CheckState.worst(emptyList()))
    }
}
