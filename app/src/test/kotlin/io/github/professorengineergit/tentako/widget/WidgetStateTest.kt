package io.github.professorengineergit.tentako.widget

import androidx.compose.ui.graphics.Color
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.RateLimitException
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.SubjectKind
import io.github.professorengineergit.tentako.data.Palette
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.ui.stateColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetStateTest {
    private fun thread(id: String, reason: Reason = Reason.MENTION, unread: Boolean = true, at: Long = 10) =
        Notification(id, "o/r", "Title $id", SubjectKind.ISSUE, reason, unread, at, 7, "https://github.com/o/r/issues/7")

    private fun entry(items: List<Notification>, more: Boolean = false) = InboxEntry.of(items, more, fetchedAt = 10, stale = false, login = "ann")

    private fun state(session: Session.Kind, owner: String?, snapshot: Snapshot) =
        WidgetState(1, WidgetConfig(), GraphConfig(), snapshot, session, owner = owner)

    @Test fun neverShowsAnotherAccountsData() {
        val list = WidgetApi.key(SearchType.ISSUES, "is:open")
        val annes = Snapshot(
            kind = Session.Kind.ACCOUNT, owner = "ann ", inbox = entry(listOf(thread("1"))), readBefore = 5, viewer = "ann",
            lists = mapOf(list to ListEntry(total = 1)), runs = mapOf("o/r" to RunsEntry()),
        )
        assertNotNull(state(Session.Kind.ACCOUNT, "ann ", annes).inbox())
        // another account, the same name on another server, and nobody
        listOf(
            state(Session.Kind.ACCOUNT, "bob ", annes), state(Session.Kind.ACCOUNT, "ann https://ghe.example.com", annes),
            state(Session.Kind.SIGNED_OUT, null, annes), state(Session.Kind.GUEST, null, annes),
        ).forEach {
            assertNull(it.inbox())
            assertNull(it.list(list))
            assertNull(it.run("o/r"))
            assertNull(it.viewer)
            assertEquals(0, it.readBefore)
            assertFalse(it.account)
        }
        // saved before accounts were told apart
        assertNull(state(Session.Kind.ACCOUNT, "ann ", annes.copy(owner = null)).inbox())
    }

    @Test fun aGuestIsAskedToSignInInsteadOfWaitingForever() {
        assertTrue(state(Session.Kind.GUEST, null, Snapshot()).signedOut)
        assertTrue(state(Session.Kind.SIGNED_OUT, null, Snapshot()).signedOut)
        assertFalse(state(Session.Kind.DEMO, null, Snapshot()).signedOut)
    }

    @Test fun countsLikeTheAppsInbox() {
        val all = listOf(thread("done"), thread("waiting"), thread("read"), thread("newer", at = 20), thread("old", unread = false), thread("left"))
        val visible = InboxEntry.visible(all, hidden = { it.id == "done" }, done = setOf("waiting"), read = mapOf("read" to 10L, "newer" to 10L))
        assertEquals(listOf("read", "newer", "old", "left"), visible.map { it.id })
        assertEquals(listOf("newer", "left"), visible.filter { it.unread }.map { it.id })
    }

    @Test fun countsBeyondTheRowsItKeeps() {
        val inbox = entry((1..45).map { thread("$it", if (it % 3 == 0) Reason.REVIEW_REQUESTED else Reason.SUBSCRIBED) })
        assertEquals(InboxEntry.MAX_ITEMS, inbox.items.size)
        assertEquals("45", WidgetLayout.unreadText(inbox, 0, WidgetConfig()))
        assertEquals("15", WidgetLayout.unreadText(inbox, 0, WidgetConfig(filters = setOf(InboxFilter.REVIEW))))
        assertEquals("45+", WidgetLayout.unreadText(inbox.copy(more = true), 0, WidgetConfig()))
        assertEquals("0", WidgetLayout.unreadText(inbox, 10, WidgetConfig()))
    }

    @Test fun aFailedLoadIsNotAZero() {
        assertNull(WidgetLayout.unreadText(null, 0, WidgetConfig()))
        assertNull(WidgetLayout.unreadText(entry(emptyList()).copy(problem = LoadProblem.SIGN_IN), 0, WidgetConfig()))
    }

    @Test fun aRunWaitingForApprovalHasNotFailed() {
        assertEquals(CiState.APPROVAL, WidgetApi.ciState("completed", "action_required"))
        assertEquals(CiState.APPROVAL, worstState(listOf(CiState.SUCCESS, CiState.APPROVAL, CiState.RUNNING)))
        assertEquals(CiState.FAILURE, worstState(listOf(CiState.APPROVAL, CiState.FAILURE)))
    }

    @Test fun everyStateOfAPullRequestHasItsOwnShape() {
        val icons = listOf(ItemState.OPEN, ItemState.DRAFT, ItemState.MERGED, ItemState.CLOSED).map { stateIcon(it, pull = true) }
        assertEquals(icons.size, icons.toSet().size)
        val issues = listOf(ItemState.OPEN, ItemState.CLOSED, ItemState.NOT_PLANNED).map { stateIcon(it, pull = false) }
        assertEquals(issues.size, issues.toSet().size)
    }

    @Test fun statesUseThePaletteOfTheApp() {
        for (dark in listOf(true, false)) for (palette in Palette.entries) {
            val app = stateColors(palette, dark)
            assertEquals(app.open, stateTint(ItemState.OPEN, true, palette, dark))
            assertEquals(app.closed, stateTint(ItemState.CLOSED, true, palette, dark))
            assertEquals(app.merged, stateTint(ItemState.CLOSED, false, palette, dark))
            assertEquals(app.neutral, stateTint(null, false, palette, dark))
        }
        val normal = stateTint(ItemState.OPEN, true, Palette.WALLPAPER, true)
        assertNotEquals(normal, stateTint(ItemState.OPEN, true, Palette.GITHUB_COLORBLIND, true))
        assertNotEquals(normal, stateTint(ItemState.OPEN, true, Palette.GITHUB_TRITANOPIA, true))
    }

    @Test fun textOnAColourIsTheReadableOne() {
        assertEquals(Color.Black, readableOn(Color(0xFF3FB950), Color.Black))
        assertEquals(Color.White, readableOn(Color(0xFF0969DA), Color.Black))
    }

    @Test fun aWrongRepositoryForNewIssuesCannotBeSaved() {
        assertTrue(WidgetConfig(issueRepo = "foo").issueRepoWrong)
        assertFalse(WidgetConfig(issueRepo = "o/r ").issueRepoWrong)
        assertFalse(WidgetConfig(issueRepo = "").issueRepoWrong)
        assertFalse(WidgetConfig(issueRepo = "foo", actions = listOf(QuickAction.INBOX)).issueRepoWrong)
    }
}
