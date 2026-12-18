package io.github.professorengineergit.tentako.data

import android.content.Context
import io.github.professorengineergit.tentako.background.BackgroundSync
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.Http
import io.github.professorengineergit.tentako.core.RateLimits
import io.github.professorengineergit.tentako.core.ResponseStore
import io.github.professorengineergit.tentako.widget.Widgets
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The app's shared objects, made once per process. Screens, widgets and background work all use
 * the same HTTP cache and rate limit bookkeeping, so they never compete for GitHub's limits.
 */
object AppGraph {
    lateinit var context: Context
        private set
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var settings: SettingsStore
        private set
    lateinit var session: Session
        private set
    lateinit var connectivity: Connectivity
        private set
    lateinit var snoozes: Snoozes
        private set
    lateinit var drafts: Drafts
        private set
    lateinit var outbox: Outbox
        private set
    val limits = RateLimits()
    lateinit var api: GitHubApi
        private set
    private lateinit var store: ResponseStore
    private lateinit var http: okhttp3.OkHttpClient

    fun init(app: Context) {
        context = app.applicationContext
        settings = SettingsStore(context)
        session = Session(context)
        connectivity = Connectivity(context)
        snoozes = Snoozes(context)
        drafts = Drafts(context)
        store = ResponseStore(File(context.filesDir, "responses"))
        http = Http.client(File(context.cacheDir, "http"), limits)
        api = GitHubApi({ session.token }, http, store)
        outbox = Outbox(context, api, scope, accountApi = { apiFor(it) })

        // Back online: send what waited.
        scope.launch {
            connectivity.state.map { it.online }.distinctUntilChanged().drop(1).filter { it }.collect { outbox.flush() }
        }
        scope.launch {
            kotlinx.coroutines.flow.combine(settings.state, session.state, ::Pair).collect { (s, kind) -> BackgroundSync.schedule(context, s, kind == Session.Kind.ACCOUNT) }
        }
        scope.launch { outbox.flush() }
        // An old single token: find out whose it is, so it can sit in the account list by name.
        scope.launch {
            if (session.active.value == Session.UNKNOWN && session.token != null) {
                runCatching { api.viewer() }.onSuccess { session.rename(Session.UNKNOWN, it) }
            }
        }
    }

    private val others = HashMap<String, GitHubApi>()

    /**
     * The API as another signed-in account, for the combined inbox. Its offline answers are kept
     * apart from the active account's.
     */
    fun apiFor(login: String): GitHubApi = synchronized(others) {
        if (login == session.active.value) return api
        others.getOrPut(login) {
            GitHubApi({ session.tokenFor(login) }, http, ResponseStore(File(context.filesDir, "responses-" + login.filter { it.isLetterOrDigit() || it == '-' })))
        }
    }

    private val switched = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** Emits the new login after a switch; the activity then starts over with fresh screens. */
    val accountSwitched: kotlinx.coroutines.flow.SharedFlow<String> = switched

    /**
     * Switches to another signed-in account. Refused (false) while changes of the current one
     * still wait to be sent: they would otherwise go out under the new account.
     */
    /** A link to open once the app has started over for the account switched to. */
    @Volatile var linkAfterSwitch: String? = null

    fun switchAccount(login: String, open: String? = null): Boolean {
        if (outbox.state.value.isNotEmpty()) return false
        if (!session.switchTo(login)) return false
        linkAfterSwitch = open
        clearForSwitch()
        return true
    }

    /** After the active account changed: drop what was loaded for the previous one, start over. */
    fun clearForSwitch() {
        val login = session.active.value ?: return
        store.clear()
        io.github.professorengineergit.tentako.features.pulls.PullsStore.clear()
        io.github.professorengineergit.tentako.features.issues.IssuesStore.clear()
        runCatching { http.cache?.evictAll() }
        // Notifications of every account stay: each one opens as its own account.
        BackgroundSync.schedule(context, settings.value, signedIn = true)
        scope.launch { Widgets.refreshAll(context) }
        switched.tryEmit(login)
    }

    /**
     * Everything of the account that just signed out goes, including cached answers. With
     * [othersLeft] another account took over, and the app starts over for it.
     */
    fun clearAccountData(othersLeft: Boolean = false, gone: String? = null) {
        outbox.clear()
        drafts.clearAll()
        store.clear()
        io.github.professorengineergit.tentako.features.pulls.PullsStore.clear()
        io.github.professorengineergit.tentako.features.issues.IssuesStore.clear()
        runCatching { http.cache?.evictAll() }
        if (othersLeft) BackgroundSync.forgetAccount(context, gone)
        BackgroundSync.schedule(context, settings.value, signedIn = othersLeft)
        scope.launch { Widgets.refreshAll(context) }
        session.active.value?.takeIf { othersLeft }?.let { switched.tryEmit(it) }
    }

    /**
     * Text from a GitHub-owned host outside the API (raw.githubusercontent.com), with the token
     * when [signedIn]. Null for 404, so callers can tell "no such page" from trouble.
     */
    suspend fun fetchText(url: String, signedIn: Boolean = true): String? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        require(url.startsWith("https://raw.githubusercontent.com/")) { "Only GitHub's raw host" }
        val request = okhttp3.Request.Builder().url(url).apply {
            session.token?.takeIf { signedIn }?.let { header("Authorization", "token $it") }
        }.build()
        http.newCall(request).execute().use { r ->
            when {
                r.code == 404 -> null
                !r.isSuccessful -> throw java.io.IOException("HTTP ${r.code}")
                else -> r.body.string()
            }
        }
    }

    fun cacheBytes(): Long = runCatching { http.cache?.size() ?: 0L }.getOrDefault(0L)

    fun clearCache() {
        runCatching { http.cache?.evictAll() }
        store.clear()
    }
}
