package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.WorkItem
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.linkIn
import io.github.professorengineergit.tentako.screenshots.TestApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApplication::class)
class ShellStateTest {
    private val main = MainViewModel(SavedStateHandle())

    class Screen : ViewModel()

    private fun screen(identity: String) =
        ViewModelProvider(main.screensFor(identity), viewModelFactory { initializer { Screen() } })[Screen::class.java]

    @After fun clean() { Snacks.clear(); AppGraph.settings.update { it.copy(undoSeconds = 5) } }

    @Test fun nothingLoadedOutlivesThePersonItWasLoadedFor() {
        val first = screen("ACCOUNT:ann")
        assertSame(first, screen("ACCOUNT:ann"))
        main.accountSheet = true
        Snacks.show(Snack(R.string.snack_done, action = R.string.undo))
        assertNotSame(first, screen("ACCOUNT:bob"))
        assertFalse(main.accountSheet)
        assertNull(Snacks.current.value)
    }

    @Test fun aCompanyTokenNeverGoesToGitHubByMistake() {
        for (server in listOf("", "http://ghe.example.com", "github.com")) {
            main.signInError = null
            main.useToken("secret", server)
            assertEquals(server, R.string.signin_enterprise_invalid, main.signInError?.text)
            assertFalse(main.signingIn)
        }
    }

    @Test fun aFileFromOutsideIsAskedForFirst() {
        main.openLink("https://github.com/x/y/releases/download/v1/a.apk", fromOutside = true)
        assertEquals("a.apk", main.askDownload?.second)
    }

    @Test fun pagesThatAreTabsOpenAsTabs() {
        main.openLink("https://github.com/notifications/")
        assertEquals(listOf<Route>(Route.Inbox), main.stack)
        // a project of that name, not the tab
        main.openLink("https://github.com/explore/more/issues/1")
        assertTrue(main.stack.size > 1)
    }

    @Test fun aLinkFromOutsideIsNotHiddenBelowASheet() {
        main.accountSheet = true; main.layoutSheet = true; main.arranging = true
        main.openLink("https://github.com/x/y/issues/1", fromOutside = true)
        assertFalse(main.accountSheet || main.layoutSheet || main.arranging)
        assertTrue(main.stack.last() is Route.Thread)
    }

    @Test fun twoQuickTapsOpenAScreenOnce() {
        val before = main.stack.size
        repeat(2) { main.navigate(Route.Settings) }
        assertEquals(before + 1, main.stack.size)
    }

    @Test fun anotherStartTabKeepsWhatIsOpen() {
        main.navigate(Route.Thread("x/y", 1))
        main.replaceRoot(Route.Explore)
        assertEquals(listOf(Route.Explore, Route.Thread("x/y", 1)), main.stack)
    }

    @Test fun undoIsOfferedAsLongAsTheChangeWaits() {
        AppGraph.settings.update { it.copy(undoSeconds = 20) }
        Snacks.show(Snack(R.string.snack_done, action = R.string.undo))
        val shown = Snacks.current.value
        assertNotNull(shown?.until)
        assertTrue(Snacks.remaining(shown!!, AppGraph.context) in 19_000..20_000)
    }

    @Test fun theLockAsksAfterBeingAwayNotAfterTurning() {
        assertTrue(AppLock.asks(unlocked = false, leftAt = null, now = 5))
        // in front the whole time, however long
        assertFalse(AppLock.asks(unlocked = true, leftAt = null, now = 9_999_999))
        assertFalse(AppLock.asks(unlocked = true, leftAt = 0, now = AppLock.GRACE_MILLIS - 1))
        assertTrue(AppLock.asks(unlocked = true, leftAt = 0, now = AppLock.GRACE_MILLIS))
    }

    @Test fun findsTheLinkInSharedText() {
        assertEquals("https://github.com/x/y/issues/3", linkIn("look: https://github.com/x/y/issues/3."))
        assertNull(linkIn("nothing here"))
    }

    // the same words, so the second one comes from the cache and not out of the search allowance
    @Test fun bothHubsAskForReviewsAndOwnPullRequestsAlike() {
        assertEquals(WorkTab.REVIEWS.query, PullsTab.REVIEW.query)
        assertEquals(WorkTab.MINE.query, PullsTab.CREATED.query)
    }

    // an own pull request asks nobody for a review, and one by somebody else in an own repository may not name us
    @Test fun hubsOpenWithEverythingThatConcernsMe() {
        assertEquals(PullsTab.ALL, PullsTab.entries.first())
        assertEquals(WorkTab.ALL, WorkTab.entries.first())
        assertEquals("is:open is:pr archived:false (involves:@me OR user:ann)", withOwnRepos(PullsTab.ALL.query, "ann", null))
        assertEquals(PullsTab.ALL.query, withOwnRepos(PullsTab.ALL.query, "ann", "git.example.com"))
        assertEquals(PullsTab.CREATED.query, withOwnRepos(PullsTab.CREATED.query, "ann", null))
    }

    @Test fun botsAreKnownByNameOrKind() {
        fun by(author: String, bot: Boolean) = WorkItem("o/r", 1, "t", ItemState.OPEN, true, author, 0, 0, "", bot).byBot
        assertTrue(by("dependabot[bot]", false))
        assertTrue(by("Copilot", true))
        assertFalse(by("ann", false))
    }
}
