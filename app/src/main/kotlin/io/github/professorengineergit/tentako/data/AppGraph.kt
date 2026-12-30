package io.github.professorengineergit.tentako.data

import io.github.professorengineergit.tentako.features.actions.ActionsData
import io.github.professorengineergit.tentako.core.Hosts
import android.content.Context
import io.github.professorengineergit.tentako.background.BackgroundSync
import io.github.professorengineergit.tentako.background.Notifier
import io.github.professorengineergit.tentako.background.ReleaseWatch
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.Http
import io.github.professorengineergit.tentako.core.RateLimits
import io.github.professorengineergit.tentako.core.ResponseStore
import io.github.professorengineergit.tentako.ui.describe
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
 * One per process. Screens, widgets and workers share the HTTP cache and rate limit
 * bookkeeping so they don't fight over GitHub's limits.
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
    lateinit var doneThreads: DoneThreads
        private set
    lateinit var drafts: Drafts
        private set
    lateinit var outbox: Outbox
        private set
    lateinit var offline: io.github.professorengineergit.tentako.features.repos.OfflineRepos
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
        snoozes = Snoozes(context).also { it.owner = { account } }
        doneThreads = DoneThreads(context)
        drafts = Drafts(context)
        store = ResponseStore(File(context.filesDir, "responses"))
        http = Http.client(File(context.cacheDir, "http"), limits)
        api = GitHubApi({ session.token }, http, store)
        drafts.owner = { account }
        offline = io.github.professorengineergit.tentako.features.repos.OfflineRepos(File(context.filesDir, "offline"), { account })
        outbox = Outbox(context, api, scope, accountApi = { apiFor(it) }, active = { account }, serverAhead = { limits.ahead })
        account?.let { outbox.adopt(it) }

        scope.launch {
            outbox.refused.collect { item ->
                if (item.kind == Outbox.Kind.COMMENT && !visible()) Notifier(context).replyFailed(item.describe(context), item.error.orEmpty(), item)
            }
        }
        // back online: flush the outbox
        scope.launch {
            connectivity.state.map { it.online }.distinctUntilChanged().drop(1).filter { it }.collect { outbox.reconnected() }
        }
        scope.launch {
            kotlinx.coroutines.flow.combine(settings.state, session.state, ::Pair).collect { (s, kind) -> BackgroundSync.schedule(context, s, kind == Session.Kind.ACCOUNT) }
        }
        scope.launch {
            kotlinx.coroutines.flow.combine(ReleaseWatch.state, settings.state, session.state, ::Triple).collect { (releases, s, kind) ->
                ReleaseWatch.schedule(context, releases, s.onlyUnmetered, kind == Session.Kind.ACCOUNT || kind == Session.Kind.GUEST)
            }
        }
        scope.launch { outbox.flush() }
        // reviewers and labels of pull requests that went out while the app was closed
        io.github.professorengineergit.tentako.features.pulls.PullCreated.watch()
        // another account, another set of saved repositories
        scope.launch { session.active.drop(1).collect { offline.reload() } }
        // legacy single token: look up the login so it shows by name in the account list
        scope.launch {
            if (session.active.value == Session.UNKNOWN && session.token != null) {
                runCatching { api.viewer() }.onSuccess { session.rename(Session.UNKNOWN, it)?.let(outbox::adopt) }
            }
        }
    }

    /** key of the active account, what belongs to it is filed under this. Null while unknown */
    val account: String? get() = session.account

    /** what GitHub calls that account */
    val login: String? get() = session.login

    /** to check a new token before anything else sees it */
    fun apiWith(token: String, server: String?): GitHubApi = GitHubApi({ token }, http, null, Hosts.apiFor(server))

    /** the app is on screen */
    private fun visible(): Boolean = android.app.ActivityManager.RunningAppProcessInfo()
        .also(android.app.ActivityManager::getMyMemoryState).importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND

    private val others = HashMap<String, GitHubApi>()

    /** For the combined inbox. Offline answers kept apart from the active account's. */
    fun apiFor(account: String): GitHubApi = synchronized(others) {
        if (account == session.active.value) return api
        val server = session.serverOf(account)
        others.getOrPut("$account ${server.orEmpty()}") {
            GitHubApi({ session.tokenFor(account) }, http, ResponseStore(answersOf(account)), Hosts.apiFor(server))
        }
    }

    private fun answersOf(account: String) = File(context.filesDir, "responses-" + Session.fileName(account))

    private val switched = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** activity restarts with fresh screens on this */
    val accountSwitched: kotlinx.coroutines.flow.SharedFlow<String> = switched

    /** opened once the app has restarted for the new account */
    @Volatile var linkAfterSwitch: String? = null

    // false only while something is on its way
    fun switchAccount(login: String, open: String? = null): Boolean {
        if (!outbox.canSwitch()) return false
        if (!session.switchTo(login)) return false
        linkAfterSwitch = open
        clearForSwitch()
        return true
    }

    /** drop what was loaded for the previous account */
    fun clearForSwitch() {
        val login = session.active.value ?: return
        store.clear()
        ActionsData.clearLogs()
        io.github.professorengineergit.tentako.ui.Preloader.clear()
        io.github.professorengineergit.tentako.features.pulls.PullsStore.clear()
        io.github.professorengineergit.tentako.features.issues.IssuesStore.clear()
        runCatching { http.cache?.evictAll() }
        // keep notifications of all accounts, each opens as its own account
        BackgroundSync.schedule(context, settings.value, signedIn = true)
        scope.launch { Widgets.refreshAll(context) }
        switched.tryEmit(login)
    }

    /** Wipes the signed-out account, cache included. [othersLeft]: another account takes over. */
    fun clearAccountData(othersLeft: Boolean = false, gone: String? = null) {
        outbox.clear(gone.takeIf { othersLeft })
        drafts.clear(gone.takeIf { othersLeft })
        io.github.professorengineergit.tentako.features.people.FeedTaste.forget(gone.takeIf { othersLeft })
        if (!othersLeft) {
            doneThreads.clear()
            ReleaseWatch.clear()
            io.github.professorengineergit.tentako.features.repos.Apps.clear()
            io.github.professorengineergit.tentako.features.repos.CodeBookmarks.clear()
        }
        store.clear()
        ActionsData.clearLogs()
        io.github.professorengineergit.tentako.ui.Preloader.clear()
        io.github.professorengineergit.tentako.features.pulls.PullsStore.forget(gone)
        io.github.professorengineergit.tentako.features.issues.IssuesStore.clear()
        scope.launch(Dispatchers.IO) {
            offline.clear(gone.takeIf { othersLeft })
            gone?.let { answersOf(it).deleteRecursively() }
        }
        runCatching { http.cache?.evictAll() }
        BackgroundSync.forgetAccount(context, gone)
        BackgroundSync.schedule(context, settings.value, signedIn = othersLeft)
        scope.launch { Widgets.refreshAll(context) }
        session.active.value?.takeIf { othersLeft }?.let { switched.tryEmit(it) }
    }

    /** images in private repos live on raw.githubusercontent.com and need the token, nothing else gets it */
    val imageHttp: okhttp3.OkHttpClient by lazy {
        okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val token = session.token
            // that host belongs to github.com, a company server's token has no business there
            if (token != null && !Hosts.enterprise && request.url.host == "raw.githubusercontent.com" && request.url.isHttps) {
                chain.proceed(request.newBuilder().header("Authorization", "token $token").build())
            } else chain.proceed(request)
        }.build()
    }

    /** For raw.githubusercontent.com and such. Null on 404 so callers can tell missing from broken. */
    suspend fun fetchText(url: String, signedIn: Boolean = true): String? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        require(url.startsWith("https://raw.githubusercontent.com/")) { "Only GitHub's raw host" }
        // not kept by address like the API's answers, so a look at the saved copy ends here
        kotlinx.coroutines.currentCoroutineContext()[io.github.professorengineergit.tentako.core.SavedOnly]?.let { throw it.miss() }
        val request = okhttp3.Request.Builder().url(url).apply {
            session.token?.takeIf { signedIn && !Hosts.enterprise }?.let { header("Authorization", "token $it") }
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
        io.github.professorengineergit.tentako.ui.Preloader.clear()
        runCatching { http.cache?.evictAll() }
        ActionsData.clearLogs()
        store.clear()
    }
}
