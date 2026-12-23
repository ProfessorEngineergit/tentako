package io.github.professorengineergit.tentako.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.screenshots.TestApplication
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import io.github.professorengineergit.tentako.core.OfflineException
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApplication::class)
class OutboxTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val seen = CopyOnWriteArrayList<Request>()
    private val woken = CopyOnWriteArrayList<Long>()
    @Volatile private var now = 1_000_000L
    @Volatile private var answer: (Request) -> Response = { reply(it, 200, "{}") }

    private val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
        seen += chain.request()
        answer(chain.request())
    }).build()

    private fun reply(request: Request, code: Int, body: String) =
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("x").body(body.toResponseBody()).build()

    private fun api(token: String) = GitHubApi({ token }, client, null, "https://api.github.com")

    private fun outbox(active: String = "ann") =
        Outbox(context, api("main"), scope, { now }, accountApi = { api(it) }, active = { active }, wakeLater = { woken += it })

    @Before fun setUp() {
        context.getSharedPreferences("outbox", 0).edit().clear().commit()
    }

    @After fun tearDown() = scope.cancel()

    private fun Outbox.merge() =
        add(Outbox.Kind.REQUEST, HOUR, method = "PUT", path = "/repos/o/r/pulls/1/merge", body = "{}", idempotent = false, tag = "merge")

    private fun due() { now += 2 * HOUR }

    @Test fun sendsAsTheAccountItWasWrittenWith() = runBlocking {
        val box = outbox()
        box.add(Outbox.Kind.READ, HOUR, threadId = "1")
        box.add(Outbox.Kind.READ, HOUR, threadId = "2", account = "bob")
        due(); box.flush()
        assertEquals(setOf("Bearer ann", "Bearer bob"), seen.mapNotNull { it.header("Authorization") }.toSet())
        assertTrue(box.state.value.isEmpty())
    }

    @Test fun waitsForTheUndoTime() = runBlocking {
        val box = outbox()
        val item = box.add(Outbox.Kind.READ, HOUR, threadId = "1")
        box.flush()
        assertTrue(seen.isEmpty())
        assertNotNull(box.cancel(item.id))
        due(); box.flush()
        assertTrue(seen.isEmpty())
    }

    @Test fun aChangeOnItsWayCannotBeUndoneAndSurvivesItsCaller() = runBlocking {
        val box = outbox()
        val arrived = CompletableDeferred<Unit>()
        val go = java.util.concurrent.CountDownLatch(1)
        answer = { arrived.complete(Unit); go.await(); reply(it, 200, "{}") }
        val item = box.merge(); due()
        val caller = launch(Dispatchers.IO) { box.flush() }
        withTimeout(10_000) { arrived.await() }
        // on disk already, the process could die now
        assertTrue(context.getSharedPreferences("outbox", 0).getString("items", "")!!.contains("\"uncertain\":true"))
        assertFalse(box.canSwitch())
        caller.cancel()
        assertNull(box.cancel(item.id))
        box.add(Outbox.Kind.READ, HOUR, threadId = "1")
        go.countDown()
        withTimeout(10_000) { box.state.first { items -> items.none { it.id == item.id } } }
        assertEquals(1, seen.size)
    }

    @Test fun afterADeathMidSendTheUserDecides() = runBlocking {
        answer = { throw OfflineException(IOException("reset"), sent = true) }
        outbox().merge(); due(); outbox().flush()
        assertEquals(1, seen.size)
        answer = { reply(it, 200, "{}") }
        due()
        val next = outbox()
        next.flush()
        assertEquals("not sent again on its own", 1, seen.size)
        val item = next.state.value.single()
        assertNotNull(item.error)
        next.retry(item.id); next.flush()
        assertEquals(2, seen.size)
        assertTrue(next.state.value.isEmpty())
    }

    @Test fun withoutAConnectionNothingIsUnclear() = runBlocking {
        answer = { throw OfflineException(UnknownHostException(), sent = false) }
        val box = outbox()
        box.merge(); due(); box.flush()
        val item = box.state.value.single()
        assertFalse(item.uncertain)
        assertNull(item.error)
        val tries = seen.size
        box.flush()
        assertEquals("no hammering", tries, seen.size)
        answer = { reply(it, 200, "{}") }
        box.reconnected()
        assertTrue(box.state.value.isEmpty())
    }

    @Test fun oneSignedOutAccountDoesNotHoldUpTheOther() = runBlocking {
        answer = { if (it.header("Authorization") == "Bearer ann") reply(it, 401, """{"message":"Bad credentials"}""") else reply(it, 200, "{}") }
        val box = outbox()
        box.add(Outbox.Kind.READ, HOUR, threadId = "1")
        box.add(Outbox.Kind.READ, HOUR, threadId = "2", account = "bob")
        due(); box.flush()
        assertEquals("1", box.state.value.single().threadId)
        assertTrue(box.state.value.single().signIn)
        answer = { reply(it, 200, "{}") }
        box.resume("ann"); box.flush()
        assertTrue(box.state.value.isEmpty())
    }

    @Test fun aSecondTapIsTheSameChange() {
        val box = outbox()
        assertEquals(box.merge().id, box.merge().id)
        assertEquals(1, box.state.value.size)
    }

    @Test fun signingOutLeavesTheOtherAccountsChanges() {
        val box = outbox()
        box.add(Outbox.Kind.READ, HOUR, threadId = "1")
        box.add(Outbox.Kind.READ, HOUR, threadId = "2", account = "bob")
        box.clear("ann")
        assertEquals(listOf("bob"), box.state.value.map { it.account })
    }

    @Test fun aCommentThatDidArriveIsNotPostedAgain() = runBlocking {
        answer = { throw OfflineException(IOException("reset"), sent = true) }
        val box = outbox()
        box.add(Outbox.Kind.COMMENT, HOUR, repository = "o/r", number = 1, body = "line\nline"); due(); box.flush()
        assertTrue(box.state.value.single().uncertain)
        seen.clear()
        answer = {
            if (it.url.encodedPath == "/user") reply(it, 200, """{"login":"ann"}""")
            else reply(it, 200, """[{"id":1,"body":"line\r\nline","user":{"login":"ann"},"created_at":"2026-01-01T00:00:00Z"}]""")
        }
        box.reconnected()
        assertTrue(box.state.value.isEmpty())
        assertTrue(seen.none { it.method == "POST" })
    }

    @Test fun aClockSetBackDoesNotStopSending() = runBlocking {
        val box = outbox()
        box.add(Outbox.Kind.READ, 0, threadId = "1")
        now = 0
        withTimeout(10_000) { box.flush(); box.state.first { it.isEmpty() } }
        Unit
    }

    @Test fun waitsLongerEachTime() {
        assertEquals(listOf(5_000L, 10_000L, 20_000L), (0..2).map(Outbox::backoff))
        assertEquals(600_000L, Outbox.backoff(50))
    }

    private companion object {
        const val HOUR = 3_600_000L
    }

    @Test fun holdingBackGivesTheWholeTimeAgain() = runBlocking {
        val box = outbox()
        val first = box.add(Outbox.Kind.READ, HOUR, threadId = "1")
        now += HOUR / 2
        val second = box.add(Outbox.Kind.READ, HOUR, threadId = "2")
        assertEquals(setOf(first.id, second.id), box.hold(setOf(first.id, second.id, "gone"), HOUR))
        // the first one would have left by now
        now += HOUR / 2 + 1; box.flush()
        assertTrue(seen.isEmpty())
        now += HOUR; box.flush()
        assertEquals(2, seen.size)
        assertEquals(emptySet<String>(), box.hold(setOf(first.id), HOUR))
    }
}
