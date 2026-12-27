package io.github.professorengineergit.tentako.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class OneLineTest {
    @Test fun breaksBecomeSpaces() {
        assertEquals("first second", "first\nsecond".oneLine())
        assertEquals("first second", "first  \r\n\r\n  second".oneLine())
        assertEquals("first", "first\n".oneLine())
        assertEquals("  typed  ", "  typed  ".oneLine())
    }
}
