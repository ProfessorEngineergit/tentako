package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Drafts
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.screenshots.TestApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** nothing that was typed may get lost on its way back from the outbox */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = TestApplication::class)
class DraftTextTest {
    private val repo = "octo/app"
    private val drafts get() = AppGraph.drafts
    private val outbox get() = AppGraph.outbox

    // far in the future, so nothing is ever sent
    private fun comment(text: String) = outbox.add(Outbox.Kind.COMMENT, 3_600_000, repository = repo, number = 7, body = text)

    private fun change(change: Change) = change.request().let {
        outbox.add(Outbox.Kind.REQUEST, 3_600_000, repository = repo, number = change.number, method = it.method, path = it.path, body = it.body, tag = Change.tag(change))
    }

    @Before fun clean() {
        outbox.state.value.forEach { outbox.cancel(it.id) }
        listOf(Drafts.comment(repo, 7), EditDrafts.comment(5), EditDrafts.title(repo, 7), EditDrafts.body(repo, 7), "issues:new:$repo:").forEach { drafts.put(it, "") }
    }

    @After fun empty() = clean()

    @Test fun mergeKeepsBothOnce() {
        assertEquals("sent", mergeDraft("", "sent"))
        assertEquals("typed", mergeDraft("typed", " "))
        assertEquals("sent\n\ntyped", mergeDraft("typed", "sent"))
        assertEquals("sent\n\ntyped", mergeDraft("sent\n\ntyped", "sent"))
        assertEquals("same", mergeDraft("same", "same\n"))
        // a word that only happens to be inside is not the same text
        assertEquals("no\n\nnot yet", mergeDraft("not yet", "no"))
    }

    @Test fun refusedCommentJoinsANewerDraft() {
        val item = comment("first answer")
        drafts.put(Drafts.comment(repo, 7), "second answer")
        assertTrue(IssuesStore.cancel(item.id))
        assertEquals("first answer\n\nsecond answer", drafts.get(Drafts.comment(repo, 7)))
        assertTrue(outbox.state.value.isEmpty())
    }

    @Test fun tooLateLeavesTheDraftAlone() {
        drafts.put(Drafts.comment(repo, 7), "second answer")
        assertFalse(takeBack(Drafts.comment(repo, 7), "first answer") { false })
        assertEquals("second answer", drafts.get(Drafts.comment(repo, 7)))
        assertFalse(IssuesStore.cancel("not there"))
    }

    @Test fun editsComeBack() {
        val body = "a long rewritten text"
        assertTrue(IssuesStore.cancel(change(Change.EditComment(repo, 7, 5, body)).id))
        assertEquals(body, drafts.get(EditDrafts.comment(5)))

        assertTrue(IssuesStore.cancel(change(Change.EditThread(repo, 7, "New title", body)).id))
        assertEquals("New title", drafts.get(EditDrafts.title(repo, 7)))
        assertEquals(body, drafts.get(EditDrafts.body(repo, 7)))
    }

    @Test fun newIssueComesBackWithAllFields() {
        val key = "issues:new:$repo:"
        val draft = """{"title":"Crash","body":"steps","labels":["bug"],"milestone":3,"milestoneTitle":"2.0"}"""
        val item = change(Change.Create(repo, "Crash", "steps", draftKey = key, draft = draft))
        // as after a restart: only what is stored counts
        assertTrue(IssuesStore.cancel(item.id))
        val back = kotlinx.serialization.json.Json.decodeFromString<NewDraft>(drafts.get(key))
        assertEquals(NewDraft("Crash", "steps", labels = listOf("bug"), milestone = 3, milestoneTitle = "2.0"), back)
    }

    @Test fun newIssueJoinsAStartedOne() {
        val merged = mergeNewDraft(
            NewDraft(title = "Other", body = "b", text = mapOf("os" to "", "log" to "new"), labels = listOf("x")),
            NewDraft(title = "Crash", body = "a", text = mapOf("os" to "Android", "log" to "old"), labels = listOf("bug"), type = "Bug"),
        )
        assertEquals("Other", merged.title)
        assertEquals("a\n\nb", merged.body)
        assertEquals(mapOf("os" to "Android", "log" to "old\n\nnew"), merged.text)
        assertEquals(listOf("bug", "x"), merged.labels)
        assertEquals("Bug", merged.type)
    }

    @Test fun bothWaysToCloseCount() {
        val items = listOf(comment("x"), change(Change.Close(repo, 7, "duplicate")))
        assertEquals(ItemState.NOT_PLANNED, items.stateOf(repo, 7))
        assertEquals(null, items.stateOf(repo, 8))
        val reopened = items + outbox.add(Outbox.Kind.REOPEN, 3_600_000, repository = repo, number = 7)
        assertEquals(ItemState.OPEN, reopened.stateOf(repo, 7))
    }
}
