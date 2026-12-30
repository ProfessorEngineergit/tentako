package io.github.professorengineergit.tentako.background

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Settings
import io.github.professorengineergit.tentako.screenshots.TestApplication
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = TestApplication::class)
class BackgroundSyncTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun waiting(name: String) =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(name).get().filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }

    // the app plans for itself at the start, signed out, and would undo what the tests plan
    @Before fun appIsDone() = runBlocking {
        val left = AppGraph.scope.coroutineContext.job.children.toList()
        left.forEach { it.cancel() }
        withTimeout(10_000) { left.joinAll() }
    }

    private fun every(minutes: Int, signedIn: Boolean = true) = BackgroundSync.schedule(context, Settings(backgroundMinutes = minutes), signedIn)

    @Test fun `five minutes are one check after the other`() {
        every(5)
        assertEquals(listOf(TimeUnit.MINUTES.toMillis(5)), waiting("background-check-soon").map { it.initialDelayMillis })
        // the app opens again, the next check stays where it is
        val before = waiting("background-check-soon").map { it.id }
        every(5)
        assertEquals(before, waiting("background-check-soon").map { it.id })
        // the check itself asks for the next one
        BackgroundSync.soon(context, Settings(backgroundMinutes = 5), chained = true)
        assertEquals(2, waiting("background-check-soon").size)
    }

    @Test fun `an alarm backs the checks up`() {
        val alarms = org.robolectric.Shadows.shadowOf(context.getSystemService(android.app.AlarmManager::class.java))
        every(30)
        val planned = alarms.scheduledAlarms.single().triggerAtMs
        // the app opens again, it stays where it is
        android.os.SystemClock.sleep(60_000)
        every(30)
        assertEquals(planned, alarms.scheduledAlarms.single().triggerAtMs)
        every(15)
        assertEquals(android.os.SystemClock.elapsedRealtime() + TimeUnit.MINUTES.toMillis(15), alarms.scheduledAlarms.single().triggerAtMs)
        every(0)
        assertEquals(0, alarms.scheduledAlarms.size)
    }

    @Test fun `slower or off ends it`() {
        every(5)
        every(30)
        assertEquals(0, waiting("background-check-soon").size)
        every(5)
        every(0)
        assertEquals(0, waiting("background-check-soon").size)
        every(5)
        every(5, signedIn = false)
        assertEquals(0, waiting("background-check-soon").size)
    }
}
