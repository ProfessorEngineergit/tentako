package io.github.professorengineergit.tentako.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkipWordTest {
    /** ad skippers tap whatever says 跳过, that closed the update sheet (issue 94) */
    @Test fun `no Chinese text says the word ad skippers look for`() {
        val lines = File("src/main/res/values-zh-rCN").listFiles()!!.flatMap { it.readLines() }
        assertTrue(lines.size > 1000)
        assertEquals(emptyList<String>(), lines.filter { "跳过" in it })
    }
}
