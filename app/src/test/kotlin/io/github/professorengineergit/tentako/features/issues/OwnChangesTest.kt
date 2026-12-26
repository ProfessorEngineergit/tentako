package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.Comment
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Label
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.Staleness
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.core.WorkItem
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.ThreadSeed
import io.github.professorengineergit.tentako.ui.filledFrom
import io.github.professorengineergit.tentako.ui.newer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class OwnChangesTest {
    private val repo = "octo/app"
    private val thread = Thread(
        repo, 7, "Old", ItemState.OPEN, false, "ann", "body", 0, listOf(Label("bug", "ff0000")),
        listOf(Comment("ann", "hi", 10, id = 1), Comment("bob", "spam", 20, id = 2)), "",
    )

    private var next = 0L
    private fun item(kind: Outbox.Kind, body: String? = null, error: String? = null, change: Change? = null) =
        Outbox.Pending("i${++next}", kind, repository = repo, number = 7, body = body, createdAt = next, notBefore = 0, error = error, tag = change?.let(Change::tag))

    private fun request(change: Change, error: String? = null) = item(Outbox.Kind.REQUEST, error = error, change = change)

    @Test fun showsWhatWaits() {
        val own = OwnChanges(listOf(
            request(Change.EditThread(repo, 7, "New", null)), request(Change.EditComment(repo, 7, 1, "hello")),
            request(Change.DeleteComment(repo, 7, 2)), request(Change.AddLabels(repo, 7, listOf("ui"), listOf("00ff00"))),
            item(Outbox.Kind.CLOSE),
        ))
        val shown = own.applyTo(thread, fetchedAt = 100, me = "me")
        assertEquals("New", shown.title)
        assertEquals("body", shown.body)
        assertEquals(listOf("hello"), shown.comments.map { it.body })
        assertEquals(listOf(Label("bug", "ff0000"), Label("ui", "00ff00")), shown.labels)
        assertEquals(ItemState.CLOSED, shown.state)
    }

    @Test fun refusedOnesDoNotCount() {
        val own = OwnChanges(listOf(item(Outbox.Kind.CLOSE, error = "Forbidden"), request(Change.Close(repo, 7, "completed"), error = "Forbidden")))
        assertSame(thread, own.applyTo(thread, 100, "me"))
    }

    @Test fun deliveredStaysUntilNewerDataIsIn() {
        val own = OwnChanges(delivered = listOf(Freshness.Delivered(item(Outbox.Kind.CLOSE), at = 200, scopes = emptySet())))
        assertEquals(ItemState.CLOSED, own.applyTo(thread, fetchedAt = 100, me = "me").state)
        assertEquals(ItemState.OPEN, own.applyTo(thread, fetchedAt = 300, me = "me").state)
    }

    @Test fun deliveredCommentIsThereOnce() {
        val own = OwnChanges(delivered = listOf(Freshness.Delivered(item(Outbox.Kind.COMMENT, "done"), at = 200, scopes = emptySet())))
        val shown = own.applyTo(thread, 100, "me")
        assertEquals(listOf("hi", "spam", "done"), shown.comments.map { it.body })
        assertEquals(3, own.applyTo(shown, 100, "me").comments.size)
    }

    private fun row(number: Int) = IssueRow(repo, number, "t$number", ItemState.OPEN, "ann", emptyList(), emptyList(), null, 0, 0, 0, "")

    @Test fun closedRowsLeaveTheList() {
        val rows = listOf(row(7), row(8))
        val keep = { _: IssueRow, now: IssueRow -> now.state == ItemState.OPEN }
        val close = request(Change.Close(repo, 7, "completed"))
        assertEquals(listOf(8), OwnChanges(listOf(close)).over(rows, 100, keep).map { it.number })
        // refused, it is back
        assertEquals(rows, OwnChanges(listOf(close.copy(error = "Forbidden"))).over(rows, 100, keep))
        // the search is slow to notice, a minute later its word counts
        val sent = OwnChanges(delivered = listOf(Freshness.Delivered(close, at = 200, scopes = emptySet())))
        assertEquals(listOf(8), sent.over(rows, 5_000, keep).map { it.number })
        assertEquals(rows, sent.over(rows, 100_000, keep))
    }

    @Test fun rowsShowOwnLabelsAndLocks() {
        val own = OwnChanges(listOf(request(Change.AddLabels(repo, 7, listOf("ui"), listOf("00ff00"))), request(Change.Lock(repo, 7, null))))
        val shown = own.over(listOf(row(7), row(8)), 100) { _, _ -> true }
        assertEquals(listOf(LabelInfo("ui", "00ff00")), shown[0].labels)
        assertEquals(listOf(true, false), shown.map { it.locked })
    }

    @Test fun pinsAreMarkedAtOnce() {
        val own = OwnChanges(listOf(request(Change.Pin(repo, 7, "I_7", true)), request(Change.Pin(repo, 3, "I_3", false))))
        assertEquals(setOf(5, 7), own.pins(repo, setOf(3, 5)))
        assertEquals(setOf(3), own.pins("octo/other", setOf(3)))
    }

    @Test fun workDropsWhatWasClosed() {
        val items = listOf(7, 8).map { WorkItem(repo, it, "t", ItemState.OPEN, false, "ann", 0, 0, "") }
        val closed = OwnChanges(listOf(item(Outbox.Kind.CLOSE)))
        assertEquals(listOf(8), closed.over(items, 100).map { it.number })
        assertEquals(items.map { it.number }, closed.over(items, 100, openOnly = false).map { it.number })
    }

    @Test fun oldDataNeverReplacesNew() {
        val fresh = Loaded("new", 200, null)
        val saved = Loaded("old", 100, Staleness.OFFLINE)
        assertEquals(Loaded("new", 200, Staleness.OFFLINE), newer(fresh, saved))
        assertEquals(saved, newer(null, saved))
        assertEquals(Loaded("newest", 300, null), newer(fresh, Loaded("newest", 300, null)))
    }

    @Test fun seedsAddUp() {
        val full = ThreadSeed("T", ItemState.OPEN, false, "ann", 5)
        assertEquals(full.copy(title = "T2"), ThreadSeed("T2").filledFrom(full))
    }

    @Test fun onlyDifferencesAreSent() {
        val bug = LabelInfo("bug", "f00")
        val ui = LabelInfo("ui", "0f0")
        assertEquals(emptyList<Change>(), Change.labels(repo, 7, listOf(bug), listOf(bug)))
        assertEquals(
            listOf(Change.AddLabels(repo, 7, listOf("ui"), listOf("0f0")), Change.RemoveLabel(repo, 7, "bug")),
            Change.labels(repo, 7, listOf(bug), listOf(ui)),
        )
        assertEquals("/repos/octo/app/issues/7/labels/good%20first%2Fissue", Change.RemoveLabel(repo, 7, "good first/issue").request().path)
        assertEquals(listOf(Change.RemoveAssignees(repo, 7, listOf("ann"))), Change.assignees(repo, 7, listOf(Person("ann")), emptyList()))
    }

    @Test fun untouchedPartsOfAnEditAreNotSent() {
        assertEquals("""{"title":"New"}""", Change.EditThread(repo, 7, "New", null).request().body)
    }
}
