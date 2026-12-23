package io.github.professorengineergit.tentako.features.pulls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiffTest {
    private val files = PullParse.files(Fixtures.read("files.json"))
    private val http = Diff.parse(files[0].patch)

    @Test
    fun numbersLinesOnBothSides() {
        assertEquals(2, http.size)
        val first = http[0]
        assertEquals(12, first.oldStart)
        assertEquals(9, first.oldCount)
        assertEquals(12, first.newStart)
        assertEquals(11, first.newCount)
        assertEquals("import okhttp3.OkHttpClient", first.section)
        // header counts match the lines
        assertEquals(first.oldCount, first.lines.count { it.oldNumber != null })
        assertEquals(first.newCount, first.lines.count { it.newNumber != null })

        val removed = first.lines[3]
        assertEquals(LineKind.DELETED, removed.kind)
        assertEquals(15, removed.oldNumber)
        assertNull(removed.newNumber)
        assertEquals("    private const val CACHE_SIZE = 20L * 1024 * 1024", removed.text)

        val added = first.lines[4]
        assertEquals(LineKind.ADDED, added.kind)
        assertEquals(15, added.newNumber)

        val emptyContext = first.lines[6]
        assertEquals(LineKind.CONTEXT, emptyContext.kind)
        assertEquals("", emptyContext.text)
        assertEquals(16, emptyContext.oldNumber)
        assertEquals(17, emptyContext.newNumber)

        val second = http[1]
        assertEquals(42, second.newStart)
        assertEquals(second.newCount, second.lines.count { it.newNumber != null })
        assertEquals(12, second.lines.first().index) // indexes run on across hunks
        assertEquals(1, second.lines.first().hunk)
        assertEquals(49, second.lines.last().newNumber)
    }

    @Test
    fun handlesNoNewlineNoteAndTrailingBreak() {
        val hunks = Diff.parse(files[1].patch)
        val lines = hunks.single().lines
        assertEquals(listOf(LineKind.CONTEXT, LineKind.CONTEXT, LineKind.DELETED, LineKind.NOTE, LineKind.ADDED), lines.map { it.kind })
        assertEquals("No newline at end of file", lines[3].text)
        assertFalse(lines[3].commentable)
        assertEquals(3, lines[4].newNumber)
    }

    @Test
    fun noPatchMeansNoHunks() {
        assertNull(files[2].patch)
        assertTrue(Diff.parse(files[2].patch).isEmpty())
    }

    @Test
    fun skipsGitHeadersOfAFullDiff() {
        val full = "diff --git a/x.txt b/x.txt\nindex 83db48f..bf269f4 100644\n--- a/x.txt\n+++ b/x.txt\n@@ -1 +1 @@\n-old\n+new\n"
        val hunk = Diff.parse(full).single()
        assertEquals(1, hunk.oldCount)
        assertEquals(listOf("old", "new"), hunk.lines.map { it.text })
    }

    @Test
    fun findsWhitespaceOnlyHunks() {
        assertTrue(Diff.parse(files[3].patch).single().whitespaceOnly)
        assertFalse(http[0].whitespaceOnly)
        assertFalse(http[1].whitespaceOnly)
    }

    @Test
    fun pairsLinesSideBySide() {
        val rows = Diff.split(http[1])
        // two context, two removed against three added, three context
        assertEquals(8, rows.size)
        assertEquals(rows[0].left, rows[0].right)
        assertEquals(42, rows[2].left?.oldNumber)
        assertEquals(44, rows[2].right?.newNumber)
        assertEquals(43, rows[3].left?.oldNumber)
        assertEquals(45, rows[3].right?.newNumber)
        assertNull(rows[4].left)
        assertEquals(46, rows[4].right?.newNumber)
    }

    @Test
    fun anchorsSingleAndMultiLineComments() {
        val lines = http.flatMap { it.lines }
        assertEquals(CommentAnchor(15, Side.LEFT), Diff.anchor(lines[3], lines[3]))
        assertEquals(CommentAnchor(16, Side.RIGHT), Diff.anchor(lines[5], lines[5]))
        // context lines go on the right side
        assertEquals(CommentAnchor(14, Side.RIGHT), Diff.anchor(lines[2], lines[2]))
        // removed -> added range, either pick order
        val range = CommentAnchor(16, Side.RIGHT, 15, Side.LEFT)
        assertEquals(range, Diff.anchor(lines[3], lines[5]))
        assertEquals(range, Diff.anchor(lines[5], lines[3]))
        // not across hunks
        assertNull(Diff.anchor(lines[2], lines[14]))
    }

    @Test
    fun placesCommentsBackOnTheirLines() {
        val comments = PullParse.comments(Fixtures.read("comments.json"))
        val single = comments[0]
        assertEquals(4, Diff.place(http, single.side, single.line!!)?.index)

        val range = comments[2]
        val anchor = CommentAnchor(range.line!!, range.side, range.startLine, range.startSide)
        val covered = Diff.covered(http, anchor)
        assertEquals(listOf(14, 15, 16, 17, 18), covered.map { it.index })
        assertEquals("+ return try {", "+ " + covered[2].text.trim())

        // left numbers: removed lines first, then context
        assertEquals(LineKind.DELETED, Diff.place(http, Side.LEFT, 43)?.kind)
        assertEquals(LineKind.CONTEXT, Diff.place(http, Side.LEFT, 44)?.kind)
        assertNull(Diff.place(http, Side.RIGHT, 500))
    }

    @Test
    fun anchorRoundTripsForEveryCommentableLine() {
        for (line in http.flatMap { it.lines }.filter { it.commentable }) {
            val anchor = Diff.anchor(line, line)
            assertNotNull(anchor)
            assertEquals(line, Diff.place(http, anchor!!.side, anchor.line))
        }
    }

    @Test
    fun suggestionUsesTheNewText() {
        val lines = http[0].lines.subList(4, 6)
        assertEquals(
            "```suggestion\n    private const val CACHE_SIZE = 50L * 1024 * 1024\n    private const val TIMEOUT_SECONDS = 30L\n```",
            Diff.suggestion(lines),
        )
        // GitHub can't apply one that covers a removed line
        assertNull(Diff.suggestion(http[0].lines.subList(3, 6)))
        assertNull(Diff.suggestion(listOf(http[0].lines[3])))
    }

    @Test
    fun suggestionSurvivesAFenceInTheText() {
        val lines = Diff.parse("@@ -1,2 +1,2 @@\n ```kotlin\n+````").single().lines
        assertEquals("`````suggestion\n```kotlin\n````\n`````", Diff.suggestion(lines))
    }

    @Test
    fun expandsTabsToTheNextStop() {
        assertEquals("    x", Diff.expandTabs("\tx", 4))
        assertEquals("ab  x", Diff.expandTabs("ab\tx", 4))
        assertEquals("ab      x", Diff.expandTabs("ab\tx", 8))
        assertEquals("no tabs", Diff.expandTabs("no tabs", 4))
    }

    @Test
    fun aVeryLongLineIsCutAndSaysSo() {
        val shown = Diff.shown("x".repeat(Diff.LONGEST + 500), 4)
        assertTrue(shown.length < Diff.LONGEST + 20)
        assertTrue(shown.endsWith("+500"))
        val view = FileView(FileChange("a.min.js", null, FileStatus.MODIFIED, 1, 0, "@@ -0,0 +1 @@\n+" + "x".repeat(300_000), "s", null))
        assertTrue(view.columns < Diff.LONGEST + 20)
    }

    @Test
    fun wideCharactersTakeTwoColumns() {
        assertEquals(3, Diff.columns("abc"))
        assertEquals(6, Diff.columns("日本語"))
        assertEquals(4, Diff.columns("한글"))
    }

    @Test
    fun anEmptyFileHasNoLines() {
        assertEquals(emptyList<String>(), Diff.fileLines(""))
        assertEquals(listOf("a", "b"), Diff.fileLines("a\r\nb\n"))
        assertEquals(listOf("a", ""), Diff.fileLines("a\n\n"))
    }

    @Test
    fun theMissingNewlineShowsSideBySide() {
        val hunk = Diff.parse("@@ -1 +1 @@\n-end\n\\ No newline at end of file\n+end").single()
        val rows = Diff.split(hunk)
        assertEquals(LineKind.NOTE, rows[1].left?.kind)
        assertNull(rows[1].right)
    }
}
