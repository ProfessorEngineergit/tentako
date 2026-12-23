package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.features.issues.Reaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscussionChangesTest {
    private fun comment(id: String, vararg replies: DiscussionComment) = DiscussionComment(id, "ann", "text $id", 0, viewerCanMarkAsAnswer = true, replies = replies.toList())
    private val d = PeopleDemo.discussion("octo/repo", 98).copy(id = "D", upvotes = 3, answered = false, comments = listOf(comment("A", comment("A1")), comment("B")))

    private fun up(id: String) = PeopleBodies.subject(PeopleBodies.ADD_UPVOTE, "subjectId", id)
    private fun down(id: String) = PeopleBodies.subject(PeopleBodies.REMOVE_UPVOTE, "subjectId", id)
    private fun pending(tag: String, body: String, method: String = "POST") = Outbox.Pending("1", Outbox.Kind.REQUEST, createdAt = 0, notBefore = 0, body = body, method = method, tag = tag)

    @Test fun votes() {
        assertEquals(4, d.with(listOf(up("D"))).upvotes)
        // already known by GitHub, or changed back before it was sent
        assertEquals(4, d.with(listOf(up("D"), up("D"))).upvotes)
        assertEquals(d, d.with(listOf(up("D"), down("D"))))
        assertEquals(1, d.with(listOf(up("B"))).comments[1].upvotes)
        assertEquals(d, d.with(listOf(null, "", "{}", "{\"files\":{}}")))
    }

    @Test fun reactionsReachReplies() {
        val changed = d.with(listOf(PeopleBodies.react("A1", Reaction.HEART, true)))
        assertEquals(mapOf(Reaction.HEART to 1), changed.comments[0].replies[0].reactions.counts)
        assertEquals(d, changed.with(listOf(PeopleBodies.react("A1", Reaction.HEART, false))))
    }

    @Test fun onlyOneAnswer() {
        val first = d.with(listOf(PeopleBodies.subject(PeopleBodies.MARK_ANSWER, "id", "A")))
        val second = first.with(listOf(PeopleBodies.subject(PeopleBodies.MARK_ANSWER, "id", "B")))
        assertEquals(listOf(false, true), second.comments.map { it.isAnswer })
        assertTrue(second.answered && second.comments[0].viewerCanMarkAsAnswer && second.comments[1].viewerCanUnmarkAsAnswer)
        assertFalse(second.with(listOf(PeopleBodies.subject(PeopleBodies.UNMARK_ANSWER, "id", "B"))).answered)
    }

    @Test fun editAndDelete() {
        val edited = d.with(listOf(PeopleBodies.editComment("A1", "new"))).comments[0].replies[0]
        assertTrue(edited.edited)
        assertEquals("new", edited.body)
        fun delete(id: String) = d.with(listOf(PeopleBodies.subject(PeopleBodies.DELETE_COMMENT, "id", id)))
        assertEquals(listOf("A"), delete("B").comments.map { it.id })
        assertTrue(delete("A1").comments[0].replies.isEmpty())
        // stays while it has replies
        assertEquals(2, delete("A").comments.size)
    }

    @Test fun longOnesShowBothEnds() {
        val all = (1..100).map { comment("$it") }
        val (shown, gap, missing) = joinEnds(all.take(60), all.takeLast(15), 100)
        assertEquals(75, shown.size)
        assertEquals("86", shown[gap].id)
        assertEquals(25, missing)
        assertEquals(Triple(all.take(20), 20, 0), joinEnds(all.take(20), all.take(20).takeLast(15), 20))
    }

    @Test fun refusedTextsGoBackToTheirDraft() {
        assertEquals(mapOf("discussion:o/r#1:top" to "hi"), PeopleDrafts.of(pending("discussion:o/r#1", PeopleBodies.discussionComment("D", "hi", null))))
        assertEquals(mapOf("discussion:o/r#1:C" to "hi"), PeopleDrafts.of(pending("discussion:o/r#1", PeopleBodies.discussionComment("D", "hi", "C"))))
        assertEquals(mapOf("gist-comment:9" to "hi"), PeopleDrafts.of(pending("gist-comment:9", PeopleBodies.gistComment("hi"))))
        assertEquals("t", PeopleDrafts.of(pending("discussion-create:o/r", PeopleBodies.createDiscussion("R", "C", "t", "b")))["discussion:new:o/r:title"])
        val gist = PeopleDrafts.of(pending("gist-create", PeopleBodies.newGist("d", true, listOf(GistFileEdit("a.kt", "x")))))["gist:new"]!!
        assertEquals(GistDraft("d", true, listOf(DraftFile("a.kt", "x"))), PeopleDrafts.json.decodeFromString<GistDraft>(gist))
        assertTrue(PeopleDrafts.of(pending("discussion:o/r#1", up("D"))).isEmpty())
    }
}
