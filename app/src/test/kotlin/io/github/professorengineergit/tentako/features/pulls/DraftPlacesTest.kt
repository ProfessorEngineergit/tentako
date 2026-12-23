package io.github.professorengineergit.tentako.features.pulls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftPlacesTest {
    private fun view(path: String, patch: String, previous: String? = null) =
        FileView(FileChange(path, previous, FileStatus.MODIFIED, 1, 1, patch, "s", null))

    private val old = view("a.kt", "@@ -10,3 +10,4 @@\n val a = 1\n+val total = 2\n val c = 3\n }")
    private val comment = DraftComment("1", "a.kt", 11, Side.RIGHT, body = "Why?")
    private val written = DraftPlaces.remember(comment, old.hunks, "aaa")
    private val draft = ReviewDraft("o/r", 1, "aaa", listOf(written))

    @Test
    fun remembersTheLineAndItsNeighbours() {
        assertEquals("aaa", written.commitId)
        assertEquals(listOf("val total = 2"), written.lines)
        assertEquals("val a = 1", written.before)
        assertEquals("val c = 3", written.after)
    }

    @Test
    fun followsItsLineAfterAPush() {
        val moved = DraftPlaces.move(draft, listOf(view("a.kt", "@@ -10,3 +30,4 @@\n val a = 1\n+val total = 2\n val c = 3\n }")), "bbb").comments.single()
        assertEquals(31, moved.line)
        assertEquals("bbb", moved.commitId)
        assertEquals("Why?", moved.body)
    }

    @Test
    fun aChangedLineKeepsTheCommentOnItsOldCommit() {
        val after = DraftPlaces.move(draft, listOf(view("a.kt", "@@ -10,3 +10,4 @@\n val a = 1\n+val total = 5\n val c = 3\n }")), "bbb")
        assertEquals(11, after.comments.single().line)
        assertEquals(listOf(written), after.stray("bbb"))
        // the file is gone altogether
        assertEquals(1, DraftPlaces.move(draft, emptyList(), "bbb").stray("bbb").size)
    }

    @Test
    fun doesNotGuessBetweenTwoPlaces() {
        val twice = view("a.kt", "@@ -1,2 +1,4 @@\n x\n+val total = 2\n y\n+val total = 2").hunks
        assertNull(DraftPlaces.find(written, twice))
        // a brace says nothing, unless its neighbours are the same too
        val brace = written.copy(lines = listOf("}"), before = "a", after = "b")
        assertNull(DraftPlaces.find(brace, Diff.parse("@@ -1 +1,2 @@\n x\n+}")))
        assertEquals(2, DraftPlaces.find(brace, Diff.parse("@@ -1,2 +1,3 @@\n a\n+}\n b"))?.line)
    }

    @Test
    fun followsARenameAndARange() {
        val range = DraftPlaces.remember(comment.copy(line = 12, startLine = 11, startSide = Side.RIGHT), old.hunks, "aaa")
        val renamed = view("b.kt", "@@ -10,3 +20,4 @@\n val a = 1\n+val total = 2\n val c = 3\n }", previous = "a.kt")
        val moved = DraftPlaces.move(draft.copy(comments = listOf(range)), listOf(renamed), "bbb").comments.single()
        assertEquals("b.kt", moved.path)
        assertEquals(CommentAnchor(22, Side.RIGHT, 21, Side.RIGHT), moved.anchor)
    }

    @Test
    fun nothingChangesOnTheSameCommit() {
        assertSame(draft, DraftPlaces.move(draft, listOf(old), "aaa"))
        // back from the outbox without its text: looked up again
        val bare = draft.copy(comments = listOf(comment.copy(commitId = "aaa")))
        assertEquals(listOf("val total = 2"), DraftPlaces.move(bare, listOf(old), "aaa").comments.single().lines)
    }

    @Test
    fun aLostCommentCanMoveIntoTheSummary() {
        val next = DraftPlaces.intoSummary(draft.copy(summary = "Nice"), setOf("1"))
        assertTrue(next.comments.isEmpty())
        assertEquals("Nice\n\n`a.kt` (11)\n```\nval total = 2\n```\n\nWhy?", next.summary)
    }
}
