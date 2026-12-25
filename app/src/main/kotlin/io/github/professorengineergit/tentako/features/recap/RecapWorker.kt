package io.github.professorengineergit.tentako.features.recap

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.professorengineergit.tentako.MainActivity
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.background.Notifier
import io.github.professorengineergit.tentako.data.AppGraph
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** its own class, the updater already has the plain one */
class RecapFiles : FileProvider()

/** what a video depends on. All of it is in the name of its folder, so finished ones can be listed */
internal data class RecapOrder(
    val login: String, val year: Int, val total: Int, val look: RecapLook, val track: RecapTrack, val tongue: RecapTongue,
    val names: Boolean = true, val own: Boolean = true,
) {
    val key: String get() = "$login-$year-$total-${look.name}-${track.name}-${tongue.name}-${if (names) "names" else "quiet"}-${if (own) "own" else "other"}"
    fun file(context: Context) = File(File(folder(context), key), "github-$year.mp4")

    /** the same video with older numbers */
    fun replaces(other: RecapOrder) = other != this && other.copy(total = total) == this

    companion object {
        /** videos are large, the oldest go */
        const val KEEP = 8
        private val KEY = Regex("(.+)-(\\d{4})-(\\d+)-([A-Za-z]+)-([A-Za-z_]+)(?:-([A-Z]+)-(names|quiet)-(own|other))?")

        fun folder(context: Context) = File(context.cacheDir, "recap")

        /** [spoken]: for names from 1.8.0, which did not say it */
        fun parse(key: String, spoken: RecapTongue): RecapOrder? {
            val (login, year, total, look, track, tongue, names, own) = KEY.matchEntire(key)?.destructured ?: return null
            return RecapOrder(
                login, year.toInt(), total.toIntOrNull() ?: return null,
                RecapLook.entries.find { it.name.equals(look, true) } ?: return null, RecapTrack.entries.find { it.name.equals(track, true) } ?: return null,
                if (tongue.isEmpty()) spoken else RecapTongue.entries.find { it.name == tongue } ?: return null, names != "quiet", own != "other",
            )
        }

        fun of(recap: Recap, look: RecapLook, track: RecapTrack, tongue: RecapTongue, names: Boolean) =
            RecapOrder(recap.login, recap.year, recap.total, look, track, tongue, names, recap.own)
    }
}

/** a finished one */
internal class RecapVideo(val order: RecapOrder, val file: File) {
    val bytes = file.length()
    val made = file.lastModified()

    fun delete() = file.parentFile?.deleteRecursively()

    companion object {
        /** newest first */
        fun all(context: Context): List<RecapVideo> = RecapOrder.folder(context).listFiles().orEmpty().mapNotNull { folder ->
            val file = folder.listFiles()?.firstOrNull { it.extension == "mp4" } ?: return@mapNotNull null
            RecapOrder.parse(folder.name, RecapTongue.of(context))?.let { RecapVideo(it, file) }
        }.sortedByDescending { it.made }

        fun makeRoom(context: Context, order: RecapOrder) {
            val (old, others) = all(context).filter { it.order.key != order.key }.partition { order.replaces(it.order) }
            (old + others.drop(RecapOrder.KEEP - 1)).forEach { it.delete() }
            // half-made ones
            RecapOrder.folder(context).listFiles()?.filter { f -> f.listFiles().orEmpty().none { it.extension == "mp4" } }?.forEach { it.deleteRecursively() }
        }
    }
}

/** makes the video while the app may be closed */
class RecapWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val order = order() ?: return Result.failure()
        val context = applicationContext
        ensureChannel(context)
        try {
            setForeground(foreground(0))
        } catch (e: CancellationException) {
            throw e
        } catch (_: IllegalStateException) {
            // not allowed from the background, then without a notification
        }
        val file = order.file(context)
        val made = try {
            val recap = RecapApi.load(order.year, order.login.takeUnless { order.own }, inputData.getString(ACCOUNT)).value.shown(order.names)
            val avatar = RecapApi.avatar(context, recap)
            withContext(Dispatchers.Default) {
                RecapVideo.makeRoom(context, order)
                file.parentFile?.mkdirs()
                var shown = 0
                RecapFile.render(order.tongue.context(context), recap, order.look, order.track, avatar, file) { part ->
                    val percent = (part * 100).toInt()
                    if (percent > shown) {
                        shown = percent
                        setProgressAsync(workDataOf(PROGRESS to percent))
                        if (percent % 2 == 0) post(ID, progress(percent))
                    }
                    !isStopped
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (isStopped || !made) return Result.failure()
        if (!watched) post(ID + 1, ready())
        return Result.success()
    }

    @SuppressLint("MissingPermission") // checked by canPost
    private fun post(id: Int, n: Notification) {
        if (Notifier(applicationContext).canPost()) NotificationManagerCompat.from(applicationContext).notify(id, n)
    }

    private fun order(): RecapOrder? = inputData.getString(ORDER)?.let { RecapOrder.parse(it, RecapTongue.EN) }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        ensureChannel(applicationContext)
        return foreground(0)
    }

    private fun foreground(percent: Int) = ForegroundInfo(ID, progress(percent), if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)

    private fun progress(percent: Int): Notification = NotificationCompat.Builder(applicationContext, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat_tentako)
        .setContentTitle(applicationContext.getString(R.string.recap_making, percent))
        .setProgress(100, percent, false)
        .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
        .setContentIntent(open())
        .build()

    private fun ready(): Notification = NotificationCompat.Builder(applicationContext, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat_tentako)
        .setContentTitle(applicationContext.getString(R.string.recap_ready))
        .setContentText(applicationContext.getString(R.string.recap_ready_text))
        .setContentIntent(open())
        .setAutoCancel(true)
        .build()

    private fun open(): PendingIntent {
        val intent = Intent(applicationContext, MainActivity::class.java).setAction(Intent.ACTION_MAIN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("io.github.professorengineergit.tentako.extra.SECTION", "recap")
        return PendingIntent.getActivity(applicationContext, ID, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        private const val ORDER = "order"
        private const val ACCOUNT = "account"
        private const val PROGRESS = "progress"
        private const val WORK = "recap"
        private const val CHANNEL = "recap"
        private const val ID = 0x4B000000

        /** the screen is open and shows it itself */
        @Volatile internal var watched = false

        internal fun make(context: Context, order: RecapOrder) {
            val request = OneTimeWorkRequestBuilder<RecapWorker>()
                .setInputData(workDataOf(ORDER to order.key, ACCOUNT to AppGraph.session.active.value))
                .addTag(order.key)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
        }

        internal fun seen(context: Context) {
            watched = true
            NotificationManagerCompat.from(context).cancel(ID + 1)
        }

        internal fun stop(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(WORK)

        /** state and percent of the video in the making, whatever it looks like */
        internal fun state(context: Context): Flow<RecapWork?> = WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(WORK).map { all ->
            all.lastOrNull()?.let { RecapWork(it.id.toString(), it.tags, it.state, it.progress.getInt(PROGRESS, 0)) }
        }

        private fun ensureChannel(context: Context) = NotificationManagerCompat.from(context).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT).setName(context.getString(R.string.recap_channel)).build(),
        )
    }
}

internal data class RecapWork(val id: String, val tags: Set<String>, val state: WorkInfo.State, val percent: Int)

internal object RecapSharing {
    fun share(context: Context, order: RecapOrder) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.recap", order.file(context))
        val send = Intent(Intent.ACTION_SEND).setType("video/mp4")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, words(context, order))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** in the language of the video */
    private fun words(context: Context, order: RecapOrder): String = order.tongue.context(context).run {
        if (order.own) getString(R.string.recap_shared_text, order.year, order.track.credit) else getString(R.string.recap_shared_other, "@" + order.login, order.year, order.track.credit)
    }

    /** into Movies/Tentako, no permission needed */
    @RequiresApi(Build.VERSION_CODES.Q)
    suspend fun save(context: Context, order: RecapOrder): Boolean = withContext(Dispatchers.IO) {
        val files = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "${order.login}-${order.year}-${order.look.name.lowercase()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Tentako")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = files.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: return@withContext false
        if (!copy(context, order, uri)) {
            files.delete(uri, null, null)
            return@withContext false
        }
        files.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        true
    }

    suspend fun copy(context: Context, order: RecapOrder, to: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openOutputStream(to)?.use { out -> order.file(context).inputStream().use { it.copyTo(out) } } != null
        } catch (_: IOException) {
            false
        }
    }
}
