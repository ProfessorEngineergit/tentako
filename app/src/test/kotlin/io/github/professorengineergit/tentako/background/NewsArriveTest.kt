package io.github.professorengineergit.tentako.background

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.Http
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.Tokens
import io.github.professorengineergit.tentako.screenshots.TestApplication
import io.github.professorengineergit.tentako.ui.InboxViewModel
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** the whole way from GitHub's answer to the notification, with a stand-in for GitHub */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = TestApplication::class)
class NewsArriveTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val before = mapOf("session" to AppGraph.session, "api" to AppGraph.api)
    @Volatile private var inbox: String? = "[]"
    @Volatile private var code = 200

    private fun put(name: String, value: Any) = AppGraph::class.java.getDeclaredField(name).apply { isAccessible = true }.set(AppGraph, value)

    private fun thread(id: Int, at: Long) = """{"id":"$id","unread":true,"reason":"comment","updated_at":"${Instant.ofEpochMilli(at)}","last_read_at":null,
        "subject":{"title":"Talk $id","url":null,"latest_comment_url":null,"type":"Discussion"},"repository":{"full_name":"o/r","html_url":"https://github.com/o/r"}}"""

    @Before fun signedIn() {
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        runBlocking {
            val left = AppGraph.scope.coroutineContext.job.children.toList()
            left.forEach { it.cancel() }
            withTimeout(10_000) { left.joinAll() }
        }
        val session = Session(context, object : Tokens {
            private val kept = HashMap<String, String>()
            override fun has(name: String) = name in kept
            override fun load(name: String) = kept[name]
            override fun save(name: String, token: String) { kept[name] = token }
            override fun clear(name: String) { kept.remove(name) }
        })
        session.signIn("test", "ann")
        put("session", session)
        val http = Http.client(null, AppGraph.limits).newBuilder().addInterceptor { chain ->
            val body = inbox ?: throw IOException("no way out")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("OK")
                .body((if (chain.request().url.encodedPath == "/notifications") body else "{}").toResponseBody("application/json".toMediaType())).build()
        }.build()
        put("api", GitHubApi({ "test" }, http, null))
    }

    @After fun back() = before.forEach(::put)

    private fun check(attempt: Int = 0) = runBlocking {
        TestListenableWorkerBuilder<CheckWorker>(context).setInputData(workDataOf(CheckWorker.FORCE to true)).setRunAttemptCount(attempt).build().doWork()
    }

    private fun shown() = context.getSystemService(NotificationManager::class.java).activeNotifications.mapNotNull { it.tag }

    @Test fun `something new is announced once`() {
        check()
        val now = System.currentTimeMillis()
        inbox = "[${thread(1, now)}]"
        assertEquals(Result.success(), check())
        assertEquals(listOf("1"), shown())
        Notifier(context).cancel("1")
        check()
        assertEquals(emptyList<String>(), shown())
        inbox = "[${thread(1, now + 5_000)}]"
        check()
        assertEquals(listOf("1"), shown())
    }

    private fun waitFor(what: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!what() && System.currentTimeMillis() < end) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertTrue(what())
    }

    @Test fun `the alarm announces it as well`() {
        check()
        BackgroundState(context, "ann").lastCheck = 0
        inbox = "[${thread(1, System.currentTimeMillis())}]"
        context.sendBroadcast(android.content.Intent(context, CheckAlarm::class.java))
        waitFor { shown() == listOf("1") }
    }

    @Test fun `done that never reached GitHub is sent once more, then GitHub is right`() {
        var now = 1_000_000L
        val done = io.github.professorengineergit.tentako.data.DoneThreads(context) { now }
        val item = GitHubApi.parseNotifications("[${thread(1, 5_000)}]").single()
        done.add(mapOf("1" to item.updatedAt))
        // its list lags behind
        assertEquals(emptyList<Any>(), done.unsettled(listOf(item), emptySet()))
        now += 600_000
        assertEquals(emptyList<Any>(), done.unsettled(listOf(item), setOf("1")))
        assertEquals(listOf(item), done.unsettled(listOf(item), emptySet()))
        assertTrue(done.hides(item))
        now += 600_000
        // a server that lists done ones too: read there, so it stays away
        assertEquals(emptyList<Any>(), done.unsettled(listOf(item.copy(unread = false)), emptySet()))
        assertTrue(done.hides(item))
        assertEquals(emptyList<Any>(), done.unsettled(listOf(item), emptySet()))
        assertEquals(false, done.hides(item))
    }

    @Test fun `an update of the app checks right away`() {
        check()
        BackgroundState(context, "ann").lastCheck = 0
        inbox = "[${thread(1, System.currentTimeMillis())}]"
        context.sendBroadcast(android.content.Intent(android.content.Intent.ACTION_MY_PACKAGE_REPLACED).setPackage(context.packageName))
        waitFor { shown() == listOf("1") }
    }

    @Test fun `trouble at GitHub is worth another try, a refusal is not`() {
        code = 502
        assertEquals(Result.retry(), check())
        code = 403
        assertEquals(Result.success(), check())
    }

    @Test fun `without an answer it tries again, but not forever`() {
        inbox = null
        assertEquals(Result.retry(), check())
        assertEquals(Result.success(), check(attempt = 3))
    }

    @Test fun `what the app finds when it opens is announced too`() {
        WorkManager.getInstance(context).cancelAllWork().result.get()
        inbox = "[${thread(1, System.currentTimeMillis())}]"
        val model = InboxViewModel()
        fun planned() = WorkManager.getInstance(context).getWorkInfosForUniqueWork("background-check-now").get().any { it.state != WorkInfo.State.CANCELLED }
        waitFor(::planned)
        assertEquals(1, model.state.value.unread)
    }
}
