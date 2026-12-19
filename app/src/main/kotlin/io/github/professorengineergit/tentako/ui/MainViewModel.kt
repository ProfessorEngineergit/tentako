package io.github.professorengineergit.tentako.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.BuildConfig
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Destination
import io.github.professorengineergit.tentako.core.DeviceFlow
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.LayoutMode
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.TabId
import io.github.professorengineergit.tentako.data.Tabs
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
    @Serializable data class Thread(val repository: String, val number: Int, val title: String? = null) : Route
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

        fun of(tab: TabId): Route = when (tab) {
            TabId.INBOX -> Inbox
            TabId.WORK -> Work
            TabId.EXPLORE -> Explore
            TabId.YOU -> You
            TabId.PULLS -> Pulls
            TabId.ACTIONS -> ActionsHub
            TabId.FEED -> Feed
            TabId.DASHBOARD -> Dashboard
        }
    }
}

/** Two panes: a thread opened next to another thread replaces it instead of stacking up. */
fun pushRoute(stack: List<Route>, route: Route, twoPane: Boolean): List<Route> {
    val top = stack.last()
    val below = stack.getOrNull(stack.size - 2)
    return if (twoPane && route is Route.Thread && top is Route.Thread && below?.isListPane == true) stack.dropLast(1) + route
    else stack + route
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
class MainViewModel(private val handle: SavedStateHandle) : ViewModel() {
    private val graph = AppGraph
    val session = graph.session.state
    private val json = Json { ignoreUnknownKeys = true }

    var stack by mutableStateOf(restoreStack())
        private set
    var signingIn by mutableStateOf(false)
        private set
    var signInError by mutableStateOf<Problem?>(null)

    var addingAccount by mutableStateOf(false)

    var accountSheet by mutableStateOf(false)
    var deviceCode by mutableStateOf<DeviceFlow.Code?>(null)
        private set
    /** the UI opens it, it knows the toolbar colours */
    var webLink by mutableStateOf<String?>(null)
    var layoutSheet by mutableStateOf(false)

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

    private fun startRoute(): Route = graph.settings.value.let { Route.of(Tabs.start(it.layout, it.tabs, it.startTab)) }

    private fun replaceStack(next: List<Route>) {
        stack = next
        handle[STACK] = json.encodeToString(next)
    }

    fun navigate(route: Route) = replaceStack(pushRoute(stack, route, twoPane))

    fun selectTab(route: Route) {
        drawerOpen = false
        replaceStack(listOf(route))
    }

    /** lands on a tab that exists in the new layout */
    fun setLayout(mode: LayoutMode) {
        val before = graph.settings.value.layout
        graph.settings.update { it.copy(layout = mode) }
        val tabs = graph.settings.value.let { Tabs.visible(it.layout, it.tabs) }
        val rootTab = stack.first().tabId
        when {
            mode == LayoutMode.MAINTAINER && before != mode && stack.size == 1 -> selectTab(Route.Dashboard)
            rootTab != null && rootTab !in tabs -> selectTab(startRoute())
        }
    }

    /** leaves the current tab if it's gone */
    fun setTabs(tabs: List<TabId>) {
        graph.settings.update { it.copy(tabs = tabs) }
        val visible = graph.settings.value.let { Tabs.visible(it.layout, it.tabs) }
        val rootTab = stack.first().tabId
        if (rootTab != null && rootTab !in visible) selectTab(startRoute())
    }

    fun back(): Boolean {
        if (stack.size <= 1) return false
        replaceStack(stack.dropLast(1))
        return true
    }

    /** native screen if some feature has one, otherwise web */
    fun openLink(url: String) {
        if (url.trimEnd('/').let { it == "https://github.com/notifications" || it == "https://www.github.com/notifications" }) {
            selectTab(Route.Inbox)
            return
        }
        val target = if (graph.settings.value.linksInApp) GitHubLinks.route(url) else Destination.Web(url)
        when (target) {
            is Destination.Thread -> navigate(Route.Thread(target.repository, target.number))
            is Destination.Web -> featureRoute(url)?.let(::navigate) ?: run { webLink = target.url }
        }
    }

    /** widget taps that name a section instead of a link */
    fun openSection(section: String) {
        when (section) {
            "inbox" -> selectTab(Route.Inbox)
            "work" -> selectTab(Route.Work)
            "explore", "search" -> selectTab(Route.Explore)
            "you" -> selectTab(Route.You)
        }
    }

    private fun featureRoute(url: String): Route? {
        if (!graph.settings.value.linksInApp) return null
        val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()
        if (uri.scheme != "https" || host !in setOf("github.com", "www.github.com", "gist.github.com")) return null
        // gists have their own host, features get ["gist", user, id]
        val parts = (if (host == "gist.github.com") listOf("gist") else emptyList()) +
            uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        if (parts.any { it == "." || it == ".." }) return null
        val query = uri.query.orEmpty().split('&').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
            .let { q -> uri.fragment?.takeIf { it.isNotEmpty() }?.let { q + ("#" to it) } ?: q }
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
        finishSignIn(flow.await(code))
    }

    private fun resumeDeviceFlow(code: DeviceFlow.Code) = authenticate {
        deviceCode = code
        finishSignIn(DeviceFlow(BuildConfig.GITHUB_CLIENT_ID).await(code))
    }

    fun useToken(value: String) = authenticate { finishSignIn(value.trim()) }

    private suspend fun finishSignIn(token: String) {
        val previous = graph.session.token
        val adding = graph.session.state.value == Session.Kind.ACCOUNT
        graph.session.tryToken(token)
        val login = try {
            graph.api.viewer()
        } catch (e: Exception) {
            graph.session.tryToken(previous)
            throw e
        }
        if (adding && graph.outbox.state.value.isNotEmpty()) {
            // queued changes must not go out under the new account
            graph.session.tryToken(previous)
            throw IllegalStateException(graph.context.getString(R.string.accounts_wait_for_outbox))
        }
        graph.session.signIn(token, login)
        addingAccount = false
        if (adding) {
            graph.clearForSwitch()
        }
    }

    private fun authenticate(block: suspend () -> Unit) {
        auth?.cancel()
        signingIn = true
        signInError = null
        auth = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                signInError = e.problem(graph.context)
            } finally {
                deviceCode = null
                handle.remove<String>(DEVICE)
                signingIn = false
            }
        }
    }

    fun cancelSignIn() {
        auth?.cancel()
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
