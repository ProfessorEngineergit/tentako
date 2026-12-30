package io.github.professorengineergit.tentako.features.repos

import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import io.github.professorengineergit.tentako.background.ReleaseAtom
import io.github.professorengineergit.tentako.background.ReleaseWatch
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.OfflineException
import io.github.professorengineergit.tentako.data.AppGraph
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class AppFile(val name: String, val size: Long, val url: String)

/** the newest version of a followed app, as last seen */
@Serializable
data class FollowedApp(
    val repo: String,
    /** null: there is no release, or it was not looked for yet, see [checkedAt] */
    val tag: String? = null,
    val name: String = "",
    val notes: String = "",
    val pre: Boolean = false,
    val publishedAt: Long = 0,
    val url: String = "",
    val files: List<AppFile> = emptyList(),
    val checkedAt: Long = 0,
    /** publish time of the version somebody already has, null before the first look */
    val had: Long? = null,
    /** newest entry of the website's feed at that time, nothing new without another one */
    val stamp: String? = null,
    /** the repository answers under another owner now */
    val movedTo: String? = null,
    val gone: Boolean = false,
) {
    val isNew: Boolean get() = tag != null && publishedAt > (had ?: publishedAt)
    val title: String get() = repo.substringAfter('/')

    /** nothing gets loaded from a project that changed hands until somebody looked at it */
    fun apk(abis: List<String>): AppFile? = if (movedTo != null) null else ApkPicker.best(files, { it.name }, abis)
}

/** no Android in here, so it can be tested */
internal object AppRules {
    private const val NOTES = 4_000

    /** what is new on top, then the latest */
    fun sorted(apps: Collection<FollowedApp>): List<FollowedApp> =
        apps.sortedWith(compareByDescending<FollowedApp> { it.isNew }.thenByDescending { it.publishedAt }.thenBy { it.title.lowercase() })

    /** [release] null: the repository has none */
    fun next(before: FollowedApp, release: Release?, stamp: String?, now: Long): FollowedApp {
        if (release == null) return before.copy(tag = null, files = emptyList(), checkedAt = now, stamp = stamp, gone = false)
        val at = release.publishedAt ?: 0
        val answered = Regex("^https?://[^/]+/([^/]+/[^/]+)/").find(release.webUrl)?.groupValues?.get(1)
        return before.copy(
            tag = release.tag, name = release.name?.takeIf { it.isNotBlank() && it != release.tag }.orEmpty(), notes = release.body.take(NOTES), pre = release.prerelease,
            publishedAt = at, url = release.webUrl, files = release.assets.map { AppFile(it.name, it.size, it.url) },
            checkedAt = now, stamp = stamp, gone = false,
            // what is there when somebody starts to follow is no news
            had = before.had ?: at,
            movedTo = answered?.takeIf { !it.substringBefore('/').equals(before.repo.substringBefore('/'), ignoreCase = true) },
        )
    }

    /** the newest that isn't a draft. Without [early] a stable one, if there is any */
    fun pick(releases: List<Release>, early: Boolean): Release? {
        val out = releases.filter { !it.draft }
        return if (early) out.firstOrNull() else out.firstOrNull { !it.prerelease } ?: out.firstOrNull()
    }
}

/** The apps on the Apps tab: the repositories of [ReleaseWatch], with their newest version kept on this phone */
object Apps {
    const val FRESH_MS = 15 * 60_000L
    private const val AT_ONCE = 4
    private val json = Json { ignoreUnknownKeys = true }
    private val file get() = File(AppGraph.context.filesDir, "apps.json")
    private val current = MutableStateFlow<Map<String, FollowedApp>?>(null)
    private val writing = Mutex()
    private val checking = Mutex()

    /** by lowercase name, null until read */
    val state: StateFlow<Map<String, FollowedApp>?> = current.asStateFlow()

    suspend fun open() {
        if (current.value != null) return
        val saved = withContext(Dispatchers.IO) { runCatching { json.decodeFromString<List<FollowedApp>>(file.readText()) }.getOrDefault(emptyList()) }
        current.compareAndSet(null, saved.associateBy { it.repo.lowercase() })
    }

    fun of(apps: Map<String, FollowedApp>?, repos: Set<String>): List<FollowedApp> = AppRules.sorted(repos.map { apps?.get(it.lowercase())?.copy(repo = it) ?: FollowedApp(it) })

    private suspend fun save(app: FollowedApp) {
        current.update { it.orEmpty() + (app.repo.lowercase() to app) }
        store()
    }

    private suspend fun store() = writing.withLock {
        val all = current.value.orEmpty().values.toList()
        withContext(Dispatchers.IO) {
            val next = File(file.path + ".new")
            runCatching { next.writeText(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(FollowedApp.serializer()), all)); next.renameTo(file) }
        }
    }

    private fun change(repo: String, scope: CoroutineScope = AppGraph.scope, how: (FollowedApp) -> FollowedApp) {
        current.update { all -> all?.get(repo.lowercase())?.let { all + (repo.lowercase() to how(it)) } ?: all }
        if (!AppGraph.session.demo) scope.launch { store() }
    }

    /** loaded, or already there: no longer new */
    fun got(repo: String, tag: String? = null) = change(repo) { if (tag == null || tag == it.tag) it.copy(had = it.publishedAt) else it }

    fun notYet(repo: String, had: Long?) = change(repo) { it.copy(had = had) }

    /** somebody looked and it is still the right project */
    fun moved(app: FollowedApp) {
        val to = app.movedTo ?: return
        current.update { it.orEmpty() - app.repo.lowercase() + (to.lowercase() to app.copy(repo = to, movedTo = null)) }
        ReleaseWatch.renamed(app.repo, to)
        AppGraph.scope.launch { store() }
    }

    fun clear() {
        current.value = null
        file.delete()
    }

    /** the first thing that went wrong, or null. One broken app doesn't stop the others */
    suspend fun refresh(repos: Set<String>, force: Boolean): Exception? = checking.withLock {
        open()
        if (AppGraph.session.demo) return null
        val now = System.currentTimeMillis()
        val due = repos.filter { repo -> force || now - (current.value?.get(repo.lowercase())?.checkedAt ?: 0) > FRESH_MS }
        val gate = Semaphore(AT_ONCE)
        coroutineScope {
            due.map { repo -> async { gate.withPermit { check(repo) } } }.awaitAll().firstOrNull { it != null }
        }
    }

    private suspend fun check(repo: String): Exception? {
        val before = current.value?.get(repo.lowercase()) ?: FollowedApp(repo)
        return try {
            save(newest(before))
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: GitHubException) {
            if (e.code == 404 || e.code == 451) { save(before.copy(gone = true, checkedAt = System.currentTimeMillis())); null } else e
        } catch (e: IOException) {
            e
        } catch (e: IllegalArgumentException) {
            // an answer nobody can read
            e
        }
    }

    private suspend fun newest(before: FollowedApp): FollowedApp {
        val early = ReleaseWatch.value.preReleases
        if (!AppGraph.session.guest) return AppRules.next(before, ask(before.repo, early), null, System.currentTimeMillis())
        // the feed is free, the 60 requests of a guest are for what changed
        val entries = ReleaseAtom.load(before.repo)
        val stamp = entries.firstOrNull()?.let { "${it.id}:${it.publishedAt}:$early" }.orEmpty()
        val now = System.currentTimeMillis()
        if (stamp == before.stamp) return before.copy(checkedAt = now, gone = false)
        return try {
            AppRules.next(before, ask(before.repo, early), stamp, now)
        } catch (e: GitHubException) {
            if (e.code != 403 && e.code != 429) throw e
            val newest = entries.firstOrNull { early || !ReleaseAtom.looksEarly(it.tag) } ?: entries.firstOrNull() ?: throw e
            // at least the version. Without a stamp the rest comes the next time
            before.copy(
                tag = newest.tag, name = newest.name, notes = "", publishedAt = newest.publishedAt, url = newest.url, files = emptyList(),
                had = before.had ?: newest.publishedAt, stamp = null, gone = false,
            )
        }
    }

    private suspend fun ask(repo: String, early: Boolean): Release? {
        if (!early) try {
            return fresh(ReposSource.release(repo, null, true))
        } catch (e: GitHubException) {
            if (e.code != 404) throw e
        }
        // nothing but pre-releases, no releases at all, or no repository, then this fails too
        return AppRules.pick(fresh(AppGraph.api.read("/repos/$repo/releases?per_page=10", true, parse = ReposJson::releases)), early)
    }

    private fun <T> fresh(answer: io.github.professorengineergit.tentako.core.Loaded<T>): T = if (answer.stale != null) throw OfflineException() else answer.value

    /** made up, and never written down */
    private val samples = MutableStateFlow<Set<String>>(emptySet())

    fun followed(): StateFlow<Set<String>> {
        if (!AppGraph.session.demo) return names
        if (current.value.orEmpty().keys.none { it in SAMPLES }) {
            current.value = SAMPLES
            samples.value = SAMPLES.keys
        }
        return samples
    }

    private val names by lazy { ReleaseWatch.state.map { it.repos }.stateIn(AppGraph.scope, SharingStarted.Eagerly, ReleaseWatch.value.repos) }

    fun toggle(repo: String) {
        if (AppGraph.session.demo) samples.update { if (repo in it) it - repo else it + repo } else ReleaseWatch.toggle(repo)
    }

    private val SAMPLES: Map<String, FollowedApp> by lazy {
        val now = System.currentTimeMillis()
        fun app(name: String, tag: String, hours: Int, notes: String, new: Boolean, size: Long) = FollowedApp(
            "example/$name", tag, notes = notes, publishedAt = now - hours * 3_600_000L, url = "${Hosts.web}/example/$name/releases/tag/$tag",
            files = listOf(AppFile("$name-$tag.apk", size, "https://example.com/$name-$tag.apk")), checkedAt = now, had = if (new) 0 else now,
        )
        listOf(
            app("weather", "2.4", 2, "- Rain radar for the next 7 days\n- The widget shows data again\n- Smaller download", true, 8_400_000),
            app("notes", "1.9.1", 26, "Small fixes, starts faster.", true, 5_100_000),
            app("radio", "3.0", 90, "New player.", false, 12_700_000),
            app("reef", "1.12.0", 190, "Softer swipes.", false, 6_300_000),
        ).associateBy { it.repo }
    }
}
