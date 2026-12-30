package io.github.professorengineergit.tentako.background

import android.content.Context
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.OfflineException
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Session
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class StarredReleases { OFF, ALL, LISTS }

data class ReleaseSettings(
    val starred: StarredReleases = StarredReleases.OFF,
    /** star list ids, for [StarredReleases.LISTS] */
    val lists: Set<String> = emptySet(),
    /** picked one by one, starred or not */
    val repos: Set<String> = emptySet(),
    val preReleases: Boolean = false,
    val hours: Int = 12,
) {
    val active: Boolean get() = starred == StarredReleases.ALL || (starred == StarredReleases.LISTS && lists.isNotEmpty()) || repos.isNotEmpty()

    companion object {
        val HOURS = listOf(3, 6, 12, 24)
    }
}

/** new releases as notifications, without watching every repository on GitHub */
object ReleaseWatch {
    private const val WORK = "release-check"
    private const val NOW = "release-check-now"
    private val prefs by lazy { AppGraph.context.getSharedPreferences("release_watch", Context.MODE_PRIVATE) }
    private val current by lazy { MutableStateFlow(read()) }
    val state: StateFlow<ReleaseSettings> get() = current.asStateFlow()
    val value: ReleaseSettings get() = current.value

    fun update(change: (ReleaseSettings) -> ReleaseSettings) {
        val before = current.value
        val next = change(before)
        if (!before.active && next.active) ReleaseState(AppGraph.context).start(System.currentTimeMillis())
        current.value = next
        prefs.edit {
            putString("starred", next.starred.name)
            putStringSet("lists", next.lists)
            putStringSet("repos", next.repos)
            putBoolean("preReleases", next.preReleases)
            putInt("hours", next.hours)
        }
    }

    fun toggle(repo: String): Boolean {
        val on = repo !in value.repos
        update { it.copy(repos = if (on) it.repos + repo else it.repos - repo) }
        return on
    }

    fun renamed(old: String, new: String) {
        if (value.repos.none { it.equals(old, ignoreCase = true) }) return
        update { s -> s.copy(repos = s.repos.mapTo(LinkedHashSet()) { if (it.equals(old, ignoreCase = true)) new else it }) }
    }

    fun clear() = update { ReleaseSettings() }

    /** after an import replaced them. Newly on, only releases from now on count */
    fun reload() {
        val before = current.value
        val next = read()
        if (!before.active && next.active) ReleaseState(AppGraph.context).start(System.currentTimeMillis())
        current.value = next
    }

    private fun read(): ReleaseSettings {
        val d = ReleaseSettings()
        return ReleaseSettings(
            starred = prefs.getString("starred", null)?.let { n -> StarredReleases.entries.firstOrNull { it.name == n } } ?: d.starred,
            lists = prefs.getStringSet("lists", null)?.toSet() ?: d.lists,
            repos = prefs.getStringSet("repos", null)?.filter(GitHubLinks::isRepository)?.toSet() ?: d.repos,
            preReleases = prefs.getBoolean("preReleases", d.preReleases),
            hours = prefs.getInt("hours", d.hours),
        )
    }

    fun schedule(context: Context, settings: ReleaseSettings, onlyUnmetered: Boolean, signedIn: Boolean) {
        val state = ReleaseState(context)
        val work = WorkManager.getInstance(context)
        val key = if (!signedIn || !settings.active) "off" else "${settings.hours}:$onlyUnmetered"
        if (key == "off") {
            if (state.scheduleKey != key) work.cancelUniqueWork(WORK)
        } else {
            val request = PeriodicWorkRequestBuilder<ReleaseWorker>(settings.hours.toLong(), TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(if (onlyUnmetered) NetworkType.UNMETERED else NetworkType.CONNECTED)
                        .setRequiresBatteryNotLow(true)
                        .build(),
                )
                .build()
            work.enqueueUniquePeriodicWork(WORK, if (state.scheduleKey == key) ExistingPeriodicWorkPolicy.KEEP else ExistingPeriodicWorkPolicy.UPDATE, request)
        }
        state.scheduleKey = key
    }

    fun checkNow(context: Context) {
        if (!value.active) return
        val request = OneTimeWorkRequestBuilder<ReleaseWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }
}

internal class ReleaseState(context: Context) {
    private val prefs = context.getSharedPreferences("release_state", Context.MODE_PRIVATE)
    private val seenPrefs = context.getSharedPreferences("release_seen", Context.MODE_PRIVATE)

    var scheduleKey: String?
        get() = prefs.getString("schedule", null)
        set(value) = prefs.edit { putString("schedule", value) }

    val startedAt: Long get() = prefs.getLong("startedAt", 0)
    val lastCheck: Long get() = prefs.getLong("lastCheck", 0)

    fun seen(): Map<String, Long> = seenPrefs.all.mapNotNull { (id, at) -> (at as? Long)?.let { id to it } }.toMap()

    fun start(now: Long) {
        prefs.edit { putLong("startedAt", now); putLong("lastCheck", now) }
        seenPrefs.edit { clear() }
    }

    fun checked(at: Long, seen: Map<String, Long>) {
        prefs.edit { putLong("lastCheck", at) }
        seenPrefs.edit {
            clear()
            seen.forEach { (id, time) -> putLong(id, time) }
        }
    }
}

class ReleaseWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val watch = ReleaseWatch.value
        val guest = AppGraph.session.guest
        if ((AppGraph.session.state.value != Session.Kind.ACCOUNT && !guest) || !watch.active) return Result.success()
        val state = ReleaseState(applicationContext)
        val now = System.currentTimeMillis()
        val account = AppGraph.session.active.value
        if (state.startedAt == 0L) state.start(now)
        val found = try {
            if (guest) watch.repos.flatMap { fromFeed(it) } else load(watch)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // nothing is marked as checked, so nothing gets lost
            return if (runAttemptCount < 2) Result.retry() else Result.success()
        }
        // switched meanwhile, half of the answers may be another account's
        if (AppGraph.session.active.value != account || AppGraph.session.guest != guest) return Result.retry()
        var decision = ReleaseRules.decide(found, state.startedAt, state.lastCheck, state.seen(), watch.preReleases, now)
        if (guest) decision = decision.copy(post = decision.post.mapNotNull { looked(it, watch.preReleases) })
        val settings = AppGraph.settings.value
        val notifier = Notifier(applicationContext)
        // no permission: only record, so granting it later doesn't flood
        if (notifier.canPost()) {
            notifier.postReleases(decision.post, AppGraph.session.account, decision.more, silent = NotificationRules.isQuiet(LocalTime.now().hour, settings.quietFrom, settings.quietUntil))
        }
        state.checked(now, decision.seen)
        return Result.success()
    }

    /** the feed doesn't say what a pre-release is, and lists plain tags too. A gone repository doesn't stop the others */
    private suspend fun fromFeed(repo: String): List<WatchedRelease> = try {
        ReleaseAtom.load(repo)
    } catch (e: GitHubException) {
        if (e.code == 404 || e.code == 451) emptyList() else throw e
    }

    /** null: not worth a notification. If GitHub gives no answer its name has to do, better one too many than none */
    private suspend fun looked(release: WatchedRelease, preReleases: Boolean): WatchedRelease? {
        val answer = try {
            io.github.professorengineergit.tentako.features.repos.ReposSource.release(release.repo, release.tag, true).value
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is GitHubException && e.code == 404) return null
            return release.copy(pre = ReleaseAtom.looksEarly(release.tag)).takeIf { preReleases || !it.pre }
        }
        return release.copy(pre = answer.prerelease).takeIf { preReleases || !it.pre }
    }

    private suspend fun load(watch: ReleaseSettings): List<WatchedRelease> {
        val out = mutableListOf<WatchedRelease>()
        when (watch.starred) {
            StarredReleases.OFF -> Unit
            StarredReleases.ALL -> out += pages(ReleaseRules.STARRED, null, watch.preReleases)
            StarredReleases.LISTS -> watch.lists.forEach { out += pages(ReleaseRules.LIST, it, watch.preReleases) }
        }
        for (repo in watch.repos) {
            try {
                val loaded = AppGraph.api.read("/repos/$repo/releases?per_page=${ReleaseRules.depth(watch.preReleases)}", refresh = true) { ReleaseRules.parseRest(repo, it) }
                if (loaded.stale != null) throw OfflineException()
                out += loaded.value
            } catch (e: GitHubException) {
                // renamed, deleted or no longer visible, the others still count
                if (e.code != 404 && e.code != 403 && e.code != 451) throw e
            }
        }
        return out
    }

    /** one request per 100 repositories */
    private suspend fun pages(query: String, list: String?, preReleases: Boolean): List<WatchedRelease> {
        val out = mutableListOf<WatchedRelease>()
        var after: String? = null
        var count = 0
        do {
            val variables = buildJsonObject {
                if (list != null) put("id", list)
                put("after", after)
                put("depth", ReleaseRules.depth(preReleases))
            }
            val page = ReleaseRules.parsePage(AppGraph.api.query(query, variables, key = null, partial = true).value)
            out += page.releases
            after = page.next
        } while (after != null && ++count < 20)
        return out
    }
}
