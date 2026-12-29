package io.github.professorengineergit.tentako.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FadingEdgesTest {
    @Test fun fadesOnlyWhereMoreFollows() {
        assertEquals(0f to 0f, fades(0, 0, 80f))
        assertEquals(0f to 0f, fades(0, Int.MAX_VALUE, 80f))
        assertEquals(0f to 1f, fades(0, 400, 80f))
        assertEquals(1f to 1f, fades(200, 400, 80f))
        assertEquals(1f to 0f, fades(400, 400, 80f))
        assertEquals(0.5f to 1f, fades(40, 400, 80f))
    }
}
