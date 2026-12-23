package io.github.professorengineergit.tentako.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedRepliesTest {
    private fun hub(title: String, body: String) = SavedReply(title, body, fromGitHub = true)

    // two rows with one key end the app
    @Test fun sameTextUnderTwoTitlesHasTwoKeys() {
        val rows = savedReplyRows(emptyList(), listOf(hub("Thanks", "Thank you!"), hub("Merci", "Thank you!"), hub("Thanks", "Thank you!")))
        assertEquals(listOf("Thanks", "Merci"), rows.map { it.title })
        assertEquals(rows.size, rows.map { it.rowKey }.toSet().size)
    }

    @Test fun whatIsKeptHereIsNotRepeatedFromGitHub() {
        val rows = savedReplyRows(listOf(SavedReply("a", "text")), listOf(hub("b", "text"), hub("c", "other")))
        assertEquals(listOf("a", "c"), rows.map { it.title })
    }

    @Test fun readsTheAnswer() {
        val answer = """{"data":{"viewer":{"savedReplies":{"nodes":[{"title":"T","body":"B"},{"title":null,"body":"only text"},{"title":"x","body":null}]}}}}"""
        assertEquals(listOf(hub("T", "B"), hub("only text", "only text")), parseSavedReplies(answer))
    }

    @Test fun oldSnippetsComeAlong() {
        val mine = listOf(SavedReply("Thanks", "Thank you!"))
        val old = """[{"title":"Logs","body":"Please add a log.","id":"a1"},{"title":"Thx","body":"Thank you!","id":"b2"}]"""
        assertEquals(mine + SavedReply("Logs", "Please add a log."), SavedReplies.withSnippets(mine, old))
        assertEquals(mine, SavedReplies.withSnippets(mine, "[]"))
    }

    @Test fun unreadableOnesStayWhereTheyAre() = assertNull(SavedReplies.withSnippets(emptyList(), "{broken"))
}
