package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfirmTest {
    private var ran = 0

    private fun confirm(bulk: Boolean = false, send: Boolean = false) = Confirm { Settings(confirmBulk = bulk, confirmSend = send) }

    @Test fun switchedOffNothingAsks() {
        confirm().run { bulk(5, 1) { ran++ }; send { ran++ }; assertNull(question) }
        assertEquals(2, ran)
    }

    @Test fun severalAskOneDoesNot() {
        val c = confirm(bulk = true)
        c.bulk(1, 1) { ran++ }
        assertEquals(1, ran)
        c.bulk(2, 1) { ran++ }
        assertEquals(1, ran)
        assertEquals(2, c.question?.count)
        // a double tap on yes
        c.yes(); c.yes()
        assertEquals(2, ran)
    }

    @Test fun noMeansNo() {
        val c = confirm(send = true)
        c.send { ran++ }
        assertNotNull(c.question)
        c.no(); c.yes()
        assertEquals(0, ran)
    }

    @Test fun setupAsksOnlyWhoGetsNotifications() {
        assertTrue(asksForNotifications(30, demo = false, guest = false, granted = false))
        assertFalse(asksForNotifications(0, demo = false, guest = false, granted = false))
        assertFalse(asksForNotifications(30, demo = true, guest = false, granted = false))
        assertFalse(asksForNotifications(30, demo = false, guest = true, granted = false))
        assertFalse(asksForNotifications(30, demo = false, guest = false, granted = true))
    }

    @Test fun emptyRepositoryIsNotAMissingOne() {
        assertTrue(saysEmptyRepository(404, "This repository is empty."))
        assertTrue(saysEmptyRepository(409, "Git Repository is empty."))
        assertFalse(saysEmptyRepository(404, "Not Found"))
        assertFalse(saysEmptyRepository(403, "This repository is empty."))
    }

    @Test fun segmentsGiveWayWhenTheLongestDoesNotFit() {
        assertTrue(segmentsFit(80f, 4, 320f))
        assertFalse(segmentsFit(81f, 4, 320f))
    }
}
