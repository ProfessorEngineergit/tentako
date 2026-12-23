package io.github.professorengineergit.tentako.background

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.SubjectKind
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.screenshots.TestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApplication::class)
class ReplyTest {
    private val context: Context = ApplicationProvider.getApplicationContext<Context>().also {
        shadowOf(it as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    private val manager = context.getSystemService(NotificationManager::class.java)
    private fun shown() = manager.activeNotifications.toList()

    private fun pending(id: String, error: String? = null) =
        Outbox.Pending(id, Outbox.Kind.COMMENT, repository = "o/r", number = 1, body = "hi", createdAt = 1, notBefore = 1, error = error, account = "ann")

    private fun thread(id: String, account: String, at: Long = 1) =
        Notification(id, "o/r", "Title $id", SubjectKind.ISSUE, Reason.MENTION, true, at, 7, "https://github.com/o/r/issues/7", account = account)

    /** the app clears the shade when it starts signed out, on another thread */
    @Before
    fun started() {
        val end = System.currentTimeMillis() + 10_000
        while (BackgroundState(context).scheduleKey == null && System.currentTimeMillis() < end) Thread.sleep(10)
    }

    @Test
    fun aReplyIsOnlySentOnceItWasDelivered() {
        val item = pending("1")
        val delivered = listOf(Freshness.Delivered(item, 5, emptySet()))
        assertEquals(ReplyFate.WAITING, ReplyFate.of("1", listOf(item), emptyList()))
        assertEquals(ReplyFate.REFUSED, ReplyFate.of("1", listOf(pending("1", "locked")), emptyList()))
        assertEquals(ReplyFate.SENT, ReplyFate.of("1", emptyList(), delivered))
        // discarded in the app: never claim it went out
        assertEquals(ReplyFate.GONE, ReplyFate.of("1", emptyList(), emptyList()))
    }

    @Test
    fun aReplySurvivesTheWayToTheWorker() {
        val reply = Reply("1", "9", "anna@ghe.example.com", "o/r", 7, true, "x".repeat(60_000))
        assertEquals(reply.copy(body = "x".repeat(1_000)), ReplyWorker.read(ReplyWorker.write(reply)))
    }

    @Test
    fun everyActionOfANotificationCarriesItsAccount() {
        Notifier(context).post(listOf(thread("5", "bob")), silent = true)
        val n = shown().single { it.tag == "5" }.notification
        val intents = listOf(n.contentIntent) + n.actions.map { it.actionIntent }
        assertEquals(4, intents.size)
        intents.forEach { assertEquals("bob", shadowOf(it).savedIntent.getStringExtra(EXTRA_ACCOUNT)) }
    }

    @Test
    fun signingOutTakesOnlyTheAccountsOwnNotifications() {
        val notifier = Notifier(context)
        notifier.post(listOf(thread("5", "bob"), thread("6", "ann")), silent = true)
        notifier.postReleases(listOf(WatchedRelease("o/r", "v1", "One", false, 1, "https://github.com/o/r/releases/tag/v1")), "bob", more = 0, silent = true)
        notifier.cancelAll("bob")
        assertEquals(listOf("6"), shown().mapNotNull { it.tag })
        notifier.cancelAll()
        assertTrue(shown().isEmpty())
    }

    @Test
    fun readingOneInboxLeavesTheOthersNotifications() {
        val notifier = Notifier(context)
        notifier.post(listOf(thread("5", "bob"), thread("6", "ann"), thread("7", "ann")), silent = true)
        notifier.keepOnly(setOf("7"), accounts = listOf("ann"))
        assertEquals(setOf("5", "7"), shown().mapNotNull { it.tag }.toSet())
    }

    @Test
    fun followingALongRunAsksLessAndLess() {
        val minute = 60_000L
        assertEquals(8_000L, RunFollower.pause(0, 0))
        assertEquals(15_000L, RunFollower.pause(6 * minute, 0))
        assertEquals(30_000L, RunFollower.pause(60 * minute, 0))
        assertEquals(60_000L, RunFollower.pause(0, 9))
    }
}
