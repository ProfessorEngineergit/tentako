package io.github.professorengineergit.tentako.features.pulls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiffChangesTest {
    @Test
    fun marksOnlyTheChangedPartOfPairedLines() {
        val hunks = Diff.parse("@@ -1,2 +1,2 @@\n-    private const val CACHE_SIZE = 20L\n+    private const val CACHE_SIZE = 50L\n context\n")
        val changes = Diff.changes(hunks)
        val old = hunks[0].lines[0]
        val new = hunks[0].lines[1]
        assertEquals("2", old.text.substring(changes[old.index]!!))
        assertEquals("5", new.text.substring(changes[new.index]!!))
        assertFalse(2 in changes)
    }

    @Test
    fun insertionsMarkOnlyTheNewSide() {
        val hunks = Diff.parse("@@ -1 +1 @@\n-call(a)\n+call(a, b)\n")
        val changes = Diff.changes(hunks)
        assertFalse(0 in changes)
        assertEquals(", b", hunks[0].lines[1].text.substring(changes[1]!!))
    }

    @Test
    fun unrelatedLinesAreNotMarked() {
        val changes = Diff.changes(Diff.parse("@@ -1 +1 @@\n-alpha\n+omega\n"))
        assertTrue(changes.isEmpty())
    }

    @Test
    fun tapsPickExtendAndLetGo() {
        val hunks = Diff.parse("@@ -1,3 +1,3 @@\n a\n b\n c\n@@ -9 +9 @@\n z\n")
        val (a, b, c) = hunks[0].lines
        val one = null.tapped("f", a)
        assertEquals(LineSelection("f", a, a), one)
        assertEquals(LineSelection("f", a, c), one.tapped("f", c))
        assertEquals(null, one.tapped("f", a))
        assertEquals(LineSelection("g", b, b), one.tapped("g", b))
        val far = hunks[1].lines[0]
        assertEquals(LineSelection("f", far, far), one.tapped("f", far))
    }

    @Test
    fun nextFileWithoutAMark() {
        assertEquals(2, nextUnviewed(listOf(false, true, false), 0))
        assertEquals(0, nextUnviewed(listOf(false, true, true), 1))
        assertEquals(null, nextUnviewed(listOf(true, false, true), 1))
        assertEquals(null, nextUnviewed(emptyList(), 0))
    }
}
