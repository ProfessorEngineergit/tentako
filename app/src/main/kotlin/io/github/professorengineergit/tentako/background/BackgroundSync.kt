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
import io.github.professorengineergit.tentako.data.Settings
import java.util.concurrent.TimeUnit

object BackgroundSync {
    private const val WORK = "background-check"
    private const val KEY_SCHEDULE = "schedule"
    private const val OFF = "off"

    /** [login] null = all accounts */
    fun forgetAccount(context: Context, login: String? = null) {
        Notifier(context).cancelAll()
        BackgroundState(context).clear()
        if (login != null) BackgroundState(context, login).clear()
    }

    // only touches WorkManager when the schedule key changed, so unrelated settings don't push the next check back
    fun schedule(context: Context, settings: Settings, signedIn: Boolean) {
        val minutes = settings.backgroundMinutes
        val key = if (!signedIn || minutes <= 0) OFF else "${minutes.coerceAtLeast(15)}:${settings.onlyUnmetered}"
        val state = BackgroundState(context)
        if (!signedIn) {
            // a previous account's threads must not stay in the shade or count as notified
            Notifier(context).cancelAll()
            state.clear()
        }
        if (state.scheduleKey == key) return
        val work = WorkManager.getInstance(context)
        if (key == OFF) {
            work.cancelUniqueWork(WORK)
        } else {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (settings.onlyUnmetered) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<CheckWorker>(minutes.coerceAtLeast(15).toLong(), TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
        state.scheduleKey = key
    }
}

// "check now" from settings
private const val CHECK_NOW = "background-check-now"

/** as soon as there's a connection, ignoring GitHub's poll interval */
fun BackgroundSync.checkNow(context: Context) {
    val request = OneTimeWorkRequestBuilder<CheckWorker>()
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setInputData(workDataOf(CheckWorker.FORCE to true))
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork(CHECK_NOW, ExistingWorkPolicy.REPLACE, request)
}

/** kept apart from user-visible settings */
internal class BackgroundState(context: Context, account: String? = null) {
    private val prefs = context.getSharedPreferences("background", Context.MODE_PRIVATE)
    // per account: notified threads and check times. schedule is shared
    private val suffix = account?.let { "-" + it.filter { c -> c.isLetterOrDigit() || c == '-' } }.orEmpty()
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
        }
    }
}
