package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.data.firstTab
import io.github.professorengineergit.tentako.data.shownTabs
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.BuildConfig
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Destination
import io.github.professorengineergit.tentako.core.DeviceFlow
import io.github.professorengineergit.tentako.core.GitHubException
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.LayoutMode
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.TabId
import io.github.professorengineergit.tentako.features.Features
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
sealed interface Route {
    @Serializable data object Inbox : Route
    @Serializable data object Work : Route
    @Serializable data object Settings : Route
    @Serializable data class SettingsPage(val page: String) : Route
    @Serializable data class Thread(val repository: String, val number: Int, val title: String? = null, val comment: Long? = null) : Route
    @Serializable data class Screen(val feature: String, val path: List<String> = emptyList()) : Route
    /** maintainer layout start */
    @Serializable data object Dashboard : Route
    /** PRs involving the user, across repos */
    @Serializable data object Pulls : Route
    /** Actions runs across the user's repos */
    @Serializable data object ActionsHub : Route

    val isTab: Boolean get() = tabId != null

    val tabId: TabId?
        get() = when (this) {
            Inbox -> TabId.INBOX
            Work -> TabId.WORK
            Explore -> TabId.EXPLORE
            You -> TabId.YOU
            Pulls -> TabId.PULLS
            ActionsHub -> TabId.ACTIONS
            Feed -> TabId.FEED
            Starred -> TabId.STARRED
            Apps -> TabId.APPS
            Dashboard -> TabId.DASHBOARD
            else -> null
        }

    /** stays next to the open thread on wide screens */
    val isListPane: Boolean
        get() = when (this) {
            Inbox, Work, Dashboard, Pulls -> true
            is Screen -> feature == "issues" && path.size >= 2 && (path[1] == "issues" || path[1] == "triage")
            else -> false
        }

    companion object {
        val Explore = Screen("repos")
        val You = Screen("people")
        val Feed = Screen("people", listOf("feed"))
        val Starred = Screen("people", listOf("starred"))
        val Apps = Screen("repos", listOf("apps"))

        fun of(tab: TabId): Route = when (tab) {
            TabId.INBOX -> Inbox
            TabId.WORK -> Work
            TabId.EXPLORE -> Explore
            TabId.YOU -> You
            TabId.PULLS -> Pulls
            TabId.ACTIONS -> ActionsHub
            TabId.FEED -> Feed
            TabId.STARRED -> Starred
            TabId.APPS -> Apps
            TabId.DASHBOARD -> Dashboard
        }
    }
}

/** Two panes: a thread opened next to another thread replaces it instead of stacking up. */
fun pushRoute(stack: List<Route>, route: Route, twoPane: Boolean): List<Route> {
    val top = stack.last()
    // two quick taps on a row open it once
    if (top == route) return stack
    val below = stack.getOrNull(stack.size - 2)
    return if (twoPane && route is Route.Thread && top is Route.Thread && below?.isListPane == true) stack.dropLast(1) + route
    else stack + route
}

/** back to [target] if it is somewhere below, otherwise it takes the place of the current screen */
fun upRoute(stack: List<Route>, target: Route): List<Route> {
    val at = stack.dropLast(1).lastIndexOf(target)
    return if (at >= 0) stack.take(at + 1) else stack.dropLast(1) + target
}

/** list + thread next to it, or null for one pane */
fun panesOf(stack: List<Route>, twoPane: Boolean): Pair<Route, Route.Thread?>? {
    if (!twoPane) return null
    val top = stack.last()
    if (top.isListPane) return top to null
    val below = stack.getOrNull(stack.size - 2)
    return if (top is Route.Thread && below?.isListPane == true) below to top else null
}

/** Back stack and a pending browser sign-in live in saved state, so process death loses neither. */
class MainViewModel(private val handle: SavedStateHandle) : ViewModel(), ViewModelStoreOwner {
    private val graph = AppGraph
    val session = graph.session.state

    /** Models of all screens. They belong to whoever is signed in and go when that changes. */
    override var viewModelStore = ViewModelStore()
        private set
    private var screensOf: String? = null

    /** who the screens show: kind of session plus login */
    fun screensFor(identity: String): ViewModelStoreOwner {
        if (screensOf != identity) {
            val old = viewModelStore
            viewModelStore = ViewModelStore()
            if (screensOf != null) { closeOverlays(); Snacks.clear() }
            screensOf = identity
            old.clear()
        }
        return this
    }

    override fun onCleared() = viewModelStore.clear()

    private val json = Json { ignoreUnknownKeys = true }

    var stack by mutableStateOf(restoreStack())
        private set
    var signingIn by mutableStateOf(false)
        private set
    var signInError by mutableStateOf<Problem?>(null)

    /** confirmed on GitHub, the account is being loaded */
    var signInConfirmed by mutableStateOf(false)
        private set

    var addingAccount by mutableStateOf(false)

    /** survives turning the device, but never goes into saved state */
    var tokenDraft by mutableStateOf("")

    var accountSheet by mutableStateOf(false)
    var deviceCode by mutableStateOf<DeviceFlow.Code?>(null)
        private set
    /** the UI opens it, it knows the toolbar colours */
    var webLink by mutableStateOf<String?>(null)
    var layoutSheet by mutableStateOf(false)

    /** the switch between the simple view and everything */
    var viewMenu by mutableStateOf(false)

    /** the page next to the settings list, on wide screens */
    var settingsPage by mutableStateOf<String?>(null)

    /** see TabArranger */
    var arranging by mutableStateOf(false)
    /** minimal layout only */
    var drawerOpen by mutableStateOf(false)
    /** set by the UI */
    var twoPane by mutableStateOf(false)
    val canUseBrowserSignIn = BuildConfig.GITHUB_CLIENT_ID.isNotBlank()
    private var auth: Job? = null

    init {
        // resume a sign-in interrupted by process death
        handle.get<String>(DEVICE)?.let { saved ->
            val code = runCatching { json.decodeFromString<DeviceFlow.Code>(saved) }.getOrNull()
            val started = handle.get<Long>(DEVICE_AT) ?: 0
            if (code != null && System.currentTimeMillis() < started + code.expiresIn * 1000L) resumeDeviceFlow(code)
        }
    }

    private fun restoreStack(): List<Route> =
        handle.get<String>(STACK)?.let { runCatching { json.decodeFromString<List<Route>>(it) }.getOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?: listOf(startRoute())

    fun startRoute(): Route = Route.of(graph.settings.value.firstTab(graph.session.guest))

    private fun replaceStack(next: List<Route>) {
        stack = next
        handle[STACK] = json.encodeToString(next)
    }

    fun navigate(route: Route) = replaceStack(pushRoute(stack, route, twoPane))

    /** leaves the screen at this place in the stack, and whatever is open on top of it */
    fun leave(depth: Int) {
        if (depth > 1) replaceStack(stack.take(depth - 1))
    }

    /** another start tab, what is open on top stays */
    fun replaceRoot(route: Route) = replaceStack(listOf(route) + stack.drop(1))

    private fun closeOverlays() {
        accountSheet = false
        layoutSheet = false
        viewMenu = false
        arranging = false
        drawerOpen = false
    }

    fun selectTab(route: Route) {
        drawerOpen = false
        replaceStack(listOf(route))
    }

    /** lands on a tab that exists in the new layout */
    fun setLayout(mode: LayoutMode) {
        val before = graph.settings.value.layout
        graph.settings.update { it.copy(layout = mode) }
        val tabs = graph.settings.value.shownTabs(graph.session.guest)
        val rootTab = stack.first().tabId
        when {
            mode == LayoutMode.MAINTAINER && before != mode && stack.size == 1 -> selectTab(Route.Dashboard)
            rootTab != null && rootTab !in tabs -> selectTab(startRoute())
        }
    }

    /** on a tab: to the start of the other view. What is open on top of one stays */
    fun setSimple(on: Boolean) {
        if (graph.settings.value.simple == on) return
        graph.settings.update { it.copy(simple = on) }
        replaceRoot(startRoute())
    }

    /** from the first start: following apps needs no account */
    fun startWith(simple: Boolean) {
        setSimple(simple)
        if (simple && graph.session.state.value == Session.Kind.SIGNED_OUT) startGuest()
    }

    /** leaves the current tab if it's gone */
    fun setTabs(tabs: List<TabId>) {
        graph.settings.update { it.copy(tabs = tabs) }
        val visible = graph.settings.value.shownTabs(graph.session.guest)
        val rootTab = stack.first().tabId
        if (rootTab != null && rootTab !in visible) selectTab(startRoute())
    }

    fun back(): Boolean {
        if (stack.size <= 1) return false
        replaceStack(stack.dropLast(1))
        return true
    }

    /** one level up in what is shown, not back in history */
    fun up(target: Route) = replaceStack(upRoute(stack, target))

    /** the same place shown differently, another branch for example: back must not go through both */
    fun replaceTop(route: Route) = replaceStack(stack.dropLast(1).let { if (it.lastOrNull() == route) it else it + route })

    /** pictures came in from another app */
    fun report() {
        closeOverlays()
        if (!signingIn) addingAccount = false
        val route = Route.Screen("issues", listOf("report"))
        if (stack.last() != route) navigate(route)
    }

    /** native screen if some feature has one, otherwise web. [here]: our own notification or widget, not somebody's link */
    fun openLink(url: String, fromOutside: Boolean = false, here: Boolean = false) {
        val native = here || graph.settings.value.linksInApp
        if (fromOutside) {
            // would open unseen below them
            closeOverlays()
            if (!signingIn) addingAccount = false
        }
        // in-page anchor, nothing to open
        if (url.startsWith("#")) return
        tabOf(url, native)?.let { tab -> return selectTab(tab) }
        // release assets and archives: download directly
        downloadName(url)?.let { name ->
            if (fromOutside) {
                askDownload = url to name
                return
            }
            if (io.github.professorengineergit.tentako.features.repos.Downloads.enqueue(graph.context, url, name)) {
                Snacks.show(Snack(R.string.repos_snack_downloading, listOf(name)))
                return
            }
        }
        val target = if (native) GitHubLinks.route(url) else Destination.Web(url)
        when (target) {
            is Destination.Thread -> navigate(Route.Thread(target.repository, target.number, comment = target.comment))
            is Destination.Web -> featureRoute(url, native)?.let(::navigate) ?: run { webLink = target.url }
        }
    }

    /** github.com pages that are tabs here. with a search in the link it is not the plain page */
    /** false: [openLink] leaves for the browser */
    fun opensHere(url: String): Boolean {
        val native = graph.settings.value.linksInApp
        return tabOf(url, native) != null || (native && (GitHubLinks.route(url) is Destination.Thread || featureRoute(url, native) != null))
    }

    private fun tabOf(url: String, native: Boolean): Route? {
        val path = listOf(Hosts.web, "https://www.github.com", "https://github.com").firstOrNull { url.startsWith("$it/") }?.let { url.removePrefix("$it/").trimEnd('/') }
        return when {
            path == "notifications" -> Route.Inbox
            !native || graph.session.guest -> null
            path == "issues" || path == "issues/assigned" -> Route.Work
            // not everybody has that tab, the other one has pull requests too
            path == "pulls" -> if (TabId.PULLS in graph.settings.value.let { it.shownTabs(graph.session.guest) }) Route.Pulls else Route.Work
            path == "explore" -> Route.Explore
            else -> null
        }
    }

    /** a link from outside wants a file, that needs a yes first: address and file name */
    var askDownload by mutableStateOf<Pair<String, String>?>(null)

    private fun downloadName(url: String): String? {
        val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.host?.lowercase() != java.net.URI(Hosts.web).host) return null
        val parts = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val download = parts.size >= 6 && parts[2] == "releases" && parts[3] == "download"
        val archive = parts.size >= 4 && parts[2] == "archive" && (parts.last().endsWith(".zip") || parts.last().endsWith(".tar.gz"))
        return if (download || archive) parts.last() else null
    }

    /** widget taps that name a section instead of a link */
    fun openSection(section: String) {
        when (section) {
            "inbox" -> selectTab(Route.Inbox)
            "work" -> selectTab(Route.Work)
            "explore", "search" -> selectTab(Route.Explore)
            "you" -> selectTab(Route.You)
            "update" -> viewModelScope.launch { askForUpdate(graph.context) }
            "recap" -> { selectTab(Route.You); navigate(Route.Screen("people", listOf("recap"))) }
        }
    }

    internal fun featureRoute(url: String, native: Boolean = graph.settings.value.linksInApp): Route? {
        if (!native) return null
        val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()
        // ghes host too
        val own = runCatching { java.net.URI(Hosts.web).host?.lowercase() }.getOrNull()
        if (uri.scheme != "https" || host !in setOfNotNull("github.com", "www.github.com", "gist.github.com", own)) return null
        // gists have their own host, features get ["gist", user, id]
        val parts = (if (host == "gist.github.com") listOf("gist") else emptyList()) +
            uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        if (parts.any { it == "." || it == ".." }) return null
        val query = uri.query.orEmpty().split('&').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
            .let { q -> uri.fragment?.takeIf { it.isNotEmpty() }?.let { q + ("#" to it) } ?: q }
            // as written, a decoded one can't tell a plus from a space
            .let { q -> uri.rawQuery?.let { q + ("?" to it) } ?: q }
        for (feature in Features.all) {
            val path = runCatching { feature.route(parts, query) }.getOrNull() ?: continue
            return Route.Screen(feature.id, path)
        }
        return null
    }

    fun signInWithBrowser() = authenticate {
        val flow = DeviceFlow(BuildConfig.GITHUB_CLIENT_ID)
        val code = flow.start()
        handle[DEVICE] = json.encodeToString(code)
        handle[DEVICE_AT] = System.currentTimeMillis()
        deviceCode = code
        confirmed(flow, code)
    }

    private fun resumeDeviceFlow(code: DeviceFlow.Code) = authenticate {
        deviceCode = code
        confirmed(DeviceFlow(BuildConfig.GITHUB_CLIENT_ID), code)
    }

    /** set by the activity */
    val inFront = MutableStateFlow(true)

    private suspend fun confirmed(flow: DeviceFlow, code: DeviceFlow.Code) {
        val token = flow.await(code) { inFront.first { it } }
        signInConfirmed = true
        // the code is used up now, a short gap in the network must not cost the whole sign-in
        repeat(4) { attempt ->
            try {
                return finishSignIn(token)
            } catch (e: GitHubException) {
                throw e
            } catch (e: IOException) {
                delay(1_000L shl attempt)
                inFront.first { it }
            }
        }
        finishSignIn(token)
    }

    /** [server]: a GitHub Enterprise Server address, null for github.com */
    fun useToken(value: String, server: String? = null) {
        // a mistyped server would count as github.com, a company's token must not end up there
        if (server != null && Hosts.normalize(server) == null) {
            signInError = Problem(R.string.signin_enterprise_invalid)
            return
        }
        authenticate { finishSignIn(value.trim(), server) }
    }

    private suspend fun finishSignIn(token: String, server: String? = null) {
        require(server == null || Hosts.normalize(server) != null) { "no server address" }
        val adding = graph.session.state.value == Session.Kind.ACCOUNT
        val fromDemo = graph.session.demo
        // on its own, nothing else may use the new token before it is known to work
        val login = graph.apiWith(token, server).viewer()
        if (adding && !graph.outbox.canSwitch()) throw IllegalStateException(graph.context.getString(R.string.accounts_wait_for_outbox))
        graph.outbox.resume(graph.session.signIn(token, login, server))
        addingAccount = false
        tokenDraft = ""
        if (fromDemo) {
            // nothing made up may stay behind
            Onboarding.resetSetup()
            replaceStack(listOf(startRoute()))
        } else if (!adding) replaceRoot(startRoute()) // something may be open on top already, a link or what a guest was looking at
        if (adding || fromDemo) graph.clearForSwitch()
    }

    private fun authenticate(block: suspend () -> Unit) {
        auth?.cancel()
        signingIn = true
        signInConfirmed = false
        signInError = null
        auth = viewModelScope.launch {
            val self = coroutineContext[Job]
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                signInError = e.problem(graph.context)
            } finally {
                // a newer attempt may have taken over
                if (auth == null || auth === self) {
                    deviceCode = null
                    handle.remove<String>(DEVICE)
                    signingIn = false
                    signInConfirmed = false
                }
            }
        }
    }

    fun cancelSignIn() {
        auth?.cancel()
        tokenDraft = ""
        signInError = null
    }

    fun startGuest() {
        graph.session.startGuest()
        replaceRoot(startRoute())
    }

    fun leaveGuest() {
        graph.session.leaveGuest()
        replaceRoot(startRoute())
    }

    fun startDemo() {
        graph.session.startDemo()
        replaceStack(listOf(startRoute()))
    }

    fun signOut() {
        val gone = graph.session.active.value
        val othersLeft = graph.session.signOut()
        graph.clearAccountData(othersLeft, gone)
        if (othersLeft) return
        Onboarding.resetSetup()
        replaceStack(listOf(startRoute()))
    }

    private companion object {
        const val STACK = "stack"
        const val DEVICE = "deviceCode"
        const val DEVICE_AT = "deviceCodeAt"
    }
}
