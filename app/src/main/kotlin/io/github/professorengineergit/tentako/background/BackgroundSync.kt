package io.github.professorengineergit.tentako.background

import android.content.Context
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.Settings
import java.util.concurrent.TimeUnit

object BackgroundSync {
    private const val WORK = "background-check"
    private const val KEY_SCHEDULE = "schedule"
    private const val OFF = "off"
    private const val SOON = "background-check-soon"
    private const val SHORTEST = 15
    /** goes up when [constraints] change, so checks that are already planned get the new ones */
    private const val RULES = 2

    /** signed out: nothing of [account] stays in the shade, and signing in again starts afresh. null = all accounts */
    fun forgetAccount(context: Context, account: String? = null) {
        RunFollower.stopAll(context, account)
        Notifier(context).cancelAll(account)
        if (account == null) BackgroundState.clearAll(context) else BackgroundState(context, account).clear()
    }

    // only touches WorkManager when the schedule key changed, so unrelated settings don't push the next check back
    fun schedule(context: Context, settings: Settings, signedIn: Boolean) {
        val minutes = settings.backgroundMinutes
        val key = if (!signedIn || minutes <= 0) OFF else "$minutes:${settings.onlyUnmetered}:$RULES"
        val state = BackgroundState(context)
        if (!signedIn) {
            // a previous account's threads must not stay in the shade or count as notified
            if (AppGraph.session.accounts.value.isEmpty()) forgetAccount(context) else Notifier(context).cancelAll()
        }
        val work = WorkManager.getInstance(context)
        if (state.scheduleKey == key) {
            // KEEP: same next run, but back if the system dropped it
            if (key != OFF) {
                work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request(settings, minutes))
                soon(context, settings)
                CheckAlarm.keep(context, minutes)
            }
            return
        }
        // the old one has the old pace and network
        work.cancelUniqueWork(SOON)
        if (key == OFF) {
            work.cancelUniqueWork(WORK)
            CheckAlarm.cancel(context)
        } else {
            work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request(settings, minutes))
            soon(context, settings)
            CheckAlarm.keep(context, minutes, again = true)
        }
        state.scheduleKey = key
    }

    /**
     * Android repeats nothing more often than every [SHORTEST] minutes, so below that each check asks for the next one.
     * The repeating one stays and picks it up again should the chain ever break. [chained]: called by such a check
     */
    fun soon(context: Context, settings: Settings, chained: Boolean = false) {
        val minutes = settings.backgroundMinutes
        if (minutes !in 1 until SHORTEST) return
        val request = OneTimeWorkRequestBuilder<CheckWorker>()
            .setInitialDelay(minutes.toLong(), TimeUnit.MINUTES)
            .setConstraints(constraints(settings))
            .setInputData(workDataOf(CheckWorker.CHAINED to true))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(SOON, if (chained) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP, request)
    }

    private fun constraints(settings: Settings) = Constraints.Builder()
        .setRequiredNetworkType(if (settings.onlyUnmetered) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .build()

    private fun request(settings: Settings, minutes: Int) =
        PeriodicWorkRequestBuilder<CheckWorker>(minutes.coerceAtLeast(SHORTEST).toLong(), TimeUnit.MINUTES).setConstraints(constraints(settings)).build()
}

// "check now" from settings
private const val CHECK_NOW = "background-check-now"

/** as soon as there's a connection, ignoring GitHub's poll interval. [releases]: those too */
fun BackgroundSync.checkNow(context: Context, releases: Boolean = true) {
    val request = OneTimeWorkRequestBuilder<CheckWorker>()
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setInputData(workDataOf(CheckWorker.FORCE to true))
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork(CHECK_NOW, ExistingWorkPolicy.REPLACE, request)
    if (releases) ReleaseWatch.checkNow(context)
}

/** kept apart from user-visible settings */
internal class BackgroundState(
    context: Context,
    account: String? = null,
    // per account: notified threads and check times. schedule is shared
    private val suffix: String = account?.let { "-" + Session.fileName(it) }.orEmpty(),
) {
    private val prefs = context.getSharedPreferences("background", Context.MODE_PRIVATE)
    private val threads = context.getSharedPreferences("background_notified$suffix", Context.MODE_PRIVATE)

    var scheduleKey: String?
        get() = prefs.getString("schedule", null)
        set(value) = prefs.edit { putString("schedule", value) }

    /** epoch ms, 0 = never */
    var lastCheck: Long
        get() = prefs.getLong("lastCheck$suffix", 0)
        set(value) = prefs.edit { putLong("lastCheck$suffix", value) }

    /** persisted, the process may be new */
    var pollIntervalSeconds: Int
        get() = prefs.getInt("pollInterval$suffix", 60)
        set(value) = prefs.edit { putInt("pollInterval$suffix", value) }

    val firstCheck: Boolean get() = !prefs.getBoolean("seeded$suffix", false)

    /** thread id -> last notified updatedAt */
    fun notified(): Map<String, Long> = threads.all.mapNotNull { (id, value) -> (value as? Long)?.let { id to it } }.toMap()

    fun saveNotified(map: Map<String, Long>) {
        threads.edit {
            clear()
            map.forEach { (id, updatedAt) -> putLong(id, updatedAt) }
        }
        prefs.edit { putBoolean("seeded$suffix", true) }
    }

    /** schedule stays */
    fun clear() {
        threads.edit { clear() }
        prefs.edit {
            remove("seeded$suffix")
            remove("lastCheck$suffix")
            remove("pollInterval$suffix")
        }
    }

    companion object {
        /** every account that was ever checked */
        fun clearAll(context: Context) {
            context.getSharedPreferences("background", Context.MODE_PRIVATE).all.keys
                .mapNotNull { key -> listOf("seeded", "lastCheck").firstOrNull(key::startsWith)?.let(key::removePrefix) }
                .distinct().forEach { BackgroundState(context, suffix = it).clear() }
        }
    }
}
