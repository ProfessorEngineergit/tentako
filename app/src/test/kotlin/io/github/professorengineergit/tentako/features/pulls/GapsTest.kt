package io.github.professorengineergit.tentako.features.pulls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GapsTest {
    private val patch = """
        @@ -10,3 +12,4 @@ fun a()
         ten
        +new
         eleven
         twelve
        @@ -40,2 +43,2 @@
        -old
        +new
         forty-one
    """.trimIndent()
    private val hunks = Diff.parse(patch)
    private val file = (1..60).map { "line $it" }

    @Test
    fun gapAboveFirstHunkGrowsUpwardsFromIt() {
        val gap = Gaps.of(hunks, 0, file.size)!!
        assertEquals(1, gap.first)
        assertEquals(11, gap.last)
        val (lines, remaining) = Gaps.revealed(gap, 0, hunks.size, 5, file, 0)
        assertEquals((7..11).toList(), lines.map { it.newNumber })
        assertEquals((5..9).toList(), lines.map { it.oldNumber })
        assertEquals(6, remaining)
        assertTrue(lines.all { it.index < 0 && !it.text.isEmpty() })
    }

    @Test
    fun gapBetweenHunksAndAfterTheLast() {
        val between = Gaps.of(hunks, 1, file.size)!!
        assertEquals(16, between.first)
        assertEquals(42, between.last)
        assertEquals(13, 16 + between.oldOffset)
        val after = Gaps.of(hunks, 2, file.size)!!
        assertEquals(45, after.first)
        val (lines, remaining) = Gaps.revealed(after, 2, hunks.size, 20, file, 0)
        assertEquals(45, lines.first().newNumber)
        assertEquals(42, lines.first().oldNumber)
        assertEquals(0, remaining)
    }

    @Test
    fun beforeLoadingOnlyTheButtonShows() {
        val view = FileView(FileChange("a.kt", null, FileStatus.MODIFIED, 2, 1, patch, "s", null))
        val rows = DiffRows.build(listOf(view), emptySet(), emptySet(), split = false, showWhitespace = true, anchored = { emptySet() }, hasOutdated = { false },
            expansion = { Expansion(null, emptyMap()) })
        val expands = rows.filterIsInstance<DiffRow.Expand>()
        assertEquals(listOf(0, 1, 2), expands.map { it.hunk })
        assertNull(expands.first().remaining)
        val loaded = DiffRows.build(listOf(view), emptySet(), emptySet(), split = false, showWhitespace = true, anchored = { emptySet() }, hasOutdated = { false },
            expansion = { Expansion(file, mapOf(0 to 100)) })
        assertEquals(11, loaded.filterIsInstance<DiffRow.Extra>().size)
        assertEquals(listOf(1, 2), loaded.filterIsInstance<DiffRow.Expand>().map { it.hunk })
    }
}

class FileTypeTest {
    @org.junit.Test fun types() {
        org.junit.Assert.assertEquals(".kt", fileType("app/src/Main.KT"))
        org.junit.Assert.assertEquals("Dockerfile", fileType("ops/Dockerfile"))
        org.junit.Assert.assertEquals(".gitignore", fileType(".gitignore"))
        org.junit.Assert.assertEquals(".lock", fileType("yarn.lock"))
    }
}
