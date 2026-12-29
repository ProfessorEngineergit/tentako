package io.github.professorengineergit.tentako.background

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.SettingsBackup
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class BackupEvery(val days: Long) { OFF(0), DAY(1), WEEK(7), MONTH(30) }

/** Saves the settings file by itself. The file is outside the app, so it is still there after a reinstall. */
object AutoBackup {
    /** [failed]: the last try, the file may be gone or moved. [account]: signed in when it was saved */
    data class State(
        val every: BackupEvery = BackupEvery.OFF, val file: String? = null, val name: String? = null, val savedAt: Long = 0,
        val failed: Boolean = false, val account: Boolean = false,
    )

    private const val WORK = "auto-backup"
    private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    private val prefs by lazy { AppGraph.context.getSharedPreferences("auto_backup", Context.MODE_PRIVATE) }
    private val current by lazy {
        MutableStateFlow(
            State(
                BackupEvery.entries.firstOrNull { it.name == prefs.getString("every", null) } ?: BackupEvery.OFF,
                prefs.getString("file", null), prefs.getString("name", null), prefs.getLong("savedAt", 0), prefs.getBoolean("failed", false),
                prefs.getBoolean("account", false),
            ),
        )
    }
    val state: StateFlow<State> get() = current

    @Synchronized
    private fun change(block: (State) -> State) {
        val next = block(current.value)
        current.value = next
        prefs.edit {
            putString("every", next.every.name)
            putString("file", next.file)
            putString("name", next.name)
            putLong("savedAt", next.savedAt)
            putBoolean("failed", next.failed)
            putBoolean("account", next.account)
        }
    }

    fun setEvery(context: Context, every: BackupEvery) {
        change { it.copy(every = every) }
        schedule(context)
    }

    /** [uri] from the system's file picker. Saves at once, so a file that can't be written shows right away */
    suspend fun use(context: Context, uri: Uri, every: BackupEvery) {
        val resolver = context.contentResolver
        val before = current.value.file
        val kept = runCatching { resolver.takePersistableUriPermission(uri, ACCESS) }.isSuccess
        if (before != null && before != uri.toString()) runCatching { resolver.releasePersistableUriPermission(before.toUri(), ACCESS) }
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        change { State(every, uri.toString(), name) }
        save(context)
        // without lasting access only this first time worked
        if (!kept) change { it.copy(failed = true) }
        schedule(context)
    }

    private fun signedIn() = AppGraph.session.state.value == Session.Kind.ACCOUNT

    /** signing out takes the pins along, so the copy from before stays until someone signs in again */
    suspend fun saveIfDue(context: Context) {
        val now = current.value
        if (now.every != BackupEvery.OFF && (signedIn() || !now.account)) save(context)
    }

    private suspend fun save(context: Context) {
        val file = current.value.file ?: return
        val ok = try {
            SettingsBackup.export(context, file.toUri())
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        change { if (it.file != file) it else if (ok) it.copy(savedAt = System.currentTimeMillis(), failed = false, account = signedIn()) else it.copy(failed = true) }
    }

    private fun schedule(context: Context) {
        val work = WorkManager.getInstance(context)
        val days = current.value.every.days
        if (days == 0L) {
            work.cancelUniqueWork(WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(days, TimeUnit.DAYS).setInitialDelay(days, TimeUnit.DAYS).build()
        work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
    }
}

class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        AutoBackup.saveIfDue(applicationContext)
        return Result.success()
    }
}
