package io.github.professorengineergit.tentako.background

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Session
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The second way to a check. A phone that lies around puts WorkManager's off for hours, an alarm of this kind still goes
 * off and may use the network for a moment. Whichever comes first, the other finds it is too soon.
 * Also right after a restart or an update, both can take the alarm away.
 */
class CheckAlarm : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val settings = AppGraph.settings.value
        if (settings.backgroundMinutes <= 0 || AppGraph.session.state.value != Session.Kind.ACCOUNT) return
        // first of all, the process may not live to see the end
        plan(context, settings.backgroundMinutes)
        if (settings.onlyUnmetered && !AppGraph.connectivity.state.value.unmetered) return
        val pending = goAsync()
        AppGraph.scope.launch {
            try {
                val reached = withTimeoutOrNull(ENOUGH_MS) { InboxCheck.run(context.applicationContext, force = false) } == true
                // as soon as there is a connection again
                if (!reached && !settings.onlyUnmetered) BackgroundSync.checkNow(context.applicationContext, releases = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        // Android gives a receiver ten seconds
        private const val ENOUGH_MS = 8_500L

        private fun intent(context: Context, flag: Int): PendingIntent? =
            PendingIntent.getBroadcast(context, 0, Intent(context, CheckAlarm::class.java), PendingIntent.FLAG_IMMUTABLE or flag)

        private fun plan(context: Context, minutes: Int) {
            val at = SystemClock.elapsedRealtime() + TimeUnit.MINUTES.toMillis(minutes.toLong())
            context.getSystemService(AlarmManager::class.java)
                .setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, intent(context, PendingIntent.FLAG_UPDATE_CURRENT) ?: return)
        }

        /** the one that is planned stays, unless [again] */
        fun keep(context: Context, minutes: Int, again: Boolean = false) {
            if (again || intent(context, PendingIntent.FLAG_NO_CREATE) == null) plan(context, minutes)
        }

        fun cancel(context: Context) {
            val planned = intent(context, PendingIntent.FLAG_NO_CREATE) ?: return
            context.getSystemService(AlarmManager::class.java).cancel(planned)
            planned.cancel()
        }
    }
}
