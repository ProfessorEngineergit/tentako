package io.github.professorengineergit.tentako.data

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.core.content.FileProvider
import androidx.core.content.edit
import io.github.professorengineergit.tentako.BuildConfig
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.OfflineException
import io.github.professorengineergit.tentako.core.RateLimitException
import io.github.professorengineergit.tentako.core.Staleness
import io.github.professorengineergit.tentako.features.repos.Release
import io.github.professorengineergit.tentako.features.repos.ReposJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.security.MessageDigest

// github builds only
object Updates {
    const val REPO = "ProfessorEngineergit/tentako"
    /** every launch asks. Turning the phone or a quick look elsewhere isn't one */
    private const val EVERY_MS = 60 * 1000L
    /** after "Later" the sheet stays away this long, unless somebody asks for it */
    private const val LATER_MS = 12 * 60 * 60 * 1000L

    // these update the app themselves
    private val stores = setOf(
        "org.fdroid.fdroid", "org.fdroid.basic", "com.looker.droidify", "com.machiav3lli.fdroid",
        "dev.imranr.obtainium", "com.aurora.store", "com.android.vending", "in.sunilpaulmathew.izzyondroid",
    )

    /** [sha256]: what GitHub says the file must hash to, null if it doesn't say */
    data class Available(val version: String, val release: Release, val apk: String, val sha256: String? = null)

    sealed interface Check {
        data object Found : Check
        data object None : Check
        data class Failed(val error: Exception) : Check
    }

    sealed interface Download {
        data object Idle : Download
        data class Running(val progress: Float?) : Download
        data object Failed : Download
    }

    private val _offer = MutableStateFlow<Available?>(null)
    val offer: StateFlow<Available?> = _offer.asStateFlow()
    private val _newest = MutableStateFlow<String?>(null)
    /** a version newer than this one, also after "Later" or "Skip" */
    val newest: StateFlow<String?> = _newest.asStateFlow()
    private val _download = MutableStateFlow<Download>(Download.Idle)
    val download: StateFlow<Download> = _download.asStateFlow()

    fun supported(context: Context): Boolean = BuildConfig.SELF_UPDATE && installer(context) !in stores

    private fun installer(context: Context): String? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(context.packageName)
        }
    }.getOrNull()

    private fun prefs(context: Context) = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    // "v1.4.0" -> [1, 4, 0]
    internal fun parts(version: String): List<Int> =
        version.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }

    internal fun newer(remote: String, local: String): Boolean {
        val a = parts(remote)
        val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** a clock set back must not stop the checks until it has caught up */
    internal fun due(now: Long, last: Long, every: Long = EVERY_MS): Boolean = now - last !in 0 until every

    fun ownRepo(repo: String): Boolean = repo.equals(REPO, ignoreCase = true)

    internal fun wanted(version: String, skipped: String?, later: String?, laterAt: Long, now: Long): Boolean =
        version != skipped && (version != later || due(now, laterAt, LATER_MS))

    /** file name -> SHA-256 */
    internal fun digests(body: String): Map<String, String> = runCatching {
        Json.parseToJsonElement(body).jsonObject.getValue("assets").jsonArray.map { it.jsonObject }.mapNotNull { asset ->
            val name = asset["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val digest = asset["digest"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("sha256:") } ?: return@mapNotNull null
            name to digest.removePrefix("sha256:").lowercase()
        }.toMap()
    }.getOrDefault(emptyMap())

    suspend fun check(context: Context, force: Boolean = false): Boolean = look(context, force) == Check.Found

    // force: ignore interval and skipped version
    suspend fun look(context: Context, force: Boolean = false): Check {
        if (!supported(context)) return Check.None
        val prefs = prefs(context)
        val now = System.currentTimeMillis()
        // the sheet must not lose its offer while it downloads
        if (job?.isActive == true || (!force && !due(now, prefs.getLong("lastCheck", 0)))) {
            return if (_offer.value != null) Check.Found else Check.None
        }
        val (release, sums) = try {
            latest()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Check.Failed(e)
        }
        prefs.edit { putLong("lastCheck", now) }
        val apk = release.assets.firstOrNull { it.name.endsWith(".apk") }
        val version = release.tag.removePrefix("v")
        val newer = apk != null && !release.draft && !release.prerelease && newer(version, BuildConfig.VERSION_NAME)
        _newest.value = version.takeIf { newer }
        val found = newer && (force || wanted(version, prefs.getString("skipped", null), prefs.getString("later", null), prefs.getLong("laterAt", 0), now))
        if (job?.isActive != true) _offer.value = if (found) Available(version, release, apk!!.url, sums[apk.name]) else null
        return if (found) Check.Found else Check.None
    }

    /** always from github.com, whatever server the active account is on. A token only for its higher rate limit */
    private suspend fun latest(): Pair<Release, Map<String, String>> {
        val session = AppGraph.session
        val token = session.accounts.value.firstOrNull { session.serverOf(it) == null }?.let(session::tokenFor)
        suspend fun ask(token: String): Pair<Release, Map<String, String>> {
            val loaded = AppGraph.apiWith(token, null).read("/repos/$REPO/releases/latest", refresh = true) { ReposJson.release(it) to digests(it) }
            // a saved copy says nothing about today
            return when (loaded.stale) {
                null -> loaded.value
                Staleness.RATE_LIMITED -> throw RateLimitException(AppGraph.limits.blockedUntil(token, "core") ?: System.currentTimeMillis())
                else -> throw OfflineException()
            }
        }
        if (token == null) return ask("")
        return try {
            ask(token)
        } catch (e: GitHubException) {
            // expired, or used up by the rest of the app. The release is public
            if (e is RateLimitException || e.code == 401 || e.code == 403) ask("") else throw e
        }
    }

    fun auto(context: Context): Boolean = prefs(context).getBoolean("auto", true)

    fun setAuto(context: Context, on: Boolean) = prefs(context).edit { putBoolean("auto", on) }

    fun later(context: Context) {
        _offer.value?.let { prefs(context).edit { putString("later", it.version); putLong("laterAt", System.currentTimeMillis()) } }
        _offer.value = null
    }

    fun skip(context: Context) {
        _offer.value?.let { prefs(context).edit { putString("skipped", it.version) } }
        _offer.value = null
    }

    @Volatile private var job: Job? = null

    /** goes on when the screen is gone. A download that is still running or complete is taken over */
    @Synchronized
    fun install(context: Context, offer: Available) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        _download.value = Download.Running(null)
        job = AppGraph.scope.launch {
            val file = try {
                fetch(app, offer)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            ensureActive()
            _download.value = if (file == null) Download.Failed else Download.Idle
            // from the background Android doesn't let the installer open, it does on coming back
            if (file != null) if (visible()) openInstaller(app, file) else pending = file
        }
    }

    @Synchronized
    fun cancel(context: Context) {
        val running = job ?: return
        val app = context.applicationContext
        job = AppGraph.scope.launch {
            running.cancelAndJoin()
            forget(app)
            _download.value = Download.Idle
        }
    }

    private fun folder(context: Context): File? = context.getExternalFilesDir(null)?.let { File(it, "updates") }

    /** the last download, file included */
    private fun forget(context: Context) {
        val prefs = prefs(context)
        val id = prefs.getLong("download", -1)
        if (id >= 0) runCatching { context.getSystemService(DownloadManager::class.java)?.remove(id) }
        prefs.edit { remove("download"); remove("downloadVersion") }
        folder(context)?.listFiles()?.forEach { it.delete() }
    }

    private class Progress(val status: Int, val done: Long, val total: Long)

    private fun progress(manager: DownloadManager, id: Long): Progress? = manager.query(DownloadManager.Query().setFilterById(id))?.use { c ->
        if (!c.moveToFirst()) return@use null
        Progress(
            c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
            c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
            c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
        )
    }

    /** null = failed */
    private suspend fun fetch(context: Context, offer: Available): File? = withContext(Dispatchers.IO) {
        val manager = context.getSystemService(DownloadManager::class.java) ?: return@withContext null
        val name = "tentako-${offer.version}.apk"
        val file = File(folder(context)?.apply { mkdirs() } ?: return@withContext null, name)
        val prefs = prefs(context)
        val before = prefs.getLong("download", -1).takeIf { it >= 0 && prefs.getString("downloadVersion", null) == offer.version }
            ?.takeIf { usable(progress(manager, it)?.status, file.isFile) }
        val id = before ?: run {
            forget(context)
            val request = DownloadManager.Request(Uri.parse(offer.apk))
                .setTitle(name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(context, null, "updates/$name")
            manager.enqueue(request).also { prefs.edit { putLong("download", it); putString("downloadVersion", offer.version) } }
        }
        while (true) {
            val p = progress(manager, id)
            when (p?.status) {
                DownloadManager.STATUS_SUCCESSFUL -> break
                null, DownloadManager.STATUS_FAILED -> { forget(context); return@withContext null }
                else -> _download.value = Download.Running(if (p.total > 0) p.done.toFloat() / p.total else null)
            }
            delay(250)
        }
        if (offer.sha256 != null && sha256(file) != offer.sha256) { forget(context); return@withContext null }
        file
    }

    /** can an earlier download with this status be gone on with */
    internal fun usable(status: Int?, file: Boolean): Boolean = when (status) {
        null, DownloadManager.STATUS_FAILED -> false
        DownloadManager.STATUS_SUCCESSFUL -> file
        else -> true
    }

    internal fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun visible(): Boolean = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState).importance <=
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND

    /** Android shows its page for unknown apps first */
    fun mustBeAllowed(context: Context): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()

    fun openInstaller(context: Context, file: File) {
        if (mustBeAllowed(context)) {
            val ask = Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            runCatching { context.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            pending = file
            asked = file
            return
        }
        pending = null
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { _download.value = Download.Failed }
    }

    // waiting for the unknown apps switch, or for the app to be opened again
    @Volatile private var pending: File? = null

    /** the switch was shown for this one, asking on every return would be a loop */
    @Volatile private var asked: File? = null

    fun resume(context: Context) {
        val file = pending ?: return
        if (asked != file || !mustBeAllowed(context)) openInstaller(context, file)
    }
}
