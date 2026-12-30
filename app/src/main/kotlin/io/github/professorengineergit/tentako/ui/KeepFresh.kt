package io.github.professorengineergit.tentako.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.professorengineergit.tentako.core.RateLimit
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Freshness
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

// account, online, quota left
object Background {
    fun allowed(): Boolean {
        val session = AppGraph.session
        if (session.demo) return false
        if (!AppGraph.connectivity.state.value.online) return false
        val limits = AppGraph.limits
        if (limits.blockedUntil(session.token, "core") != null || limits.blockedUntil(session.token, "graphql") != null) return false
        val core = limits.state.value["core"]
        if (core != null && core.remaining < if (session.guest) 15 else 300) return false
        return true
    }

    /** new notifications matter more than the rest and unchanged ones cost nothing, so this goes on until almost nothing is left */
    fun inbox(): Boolean {
        val session = AppGraph.session
        if (session.demo || !AppGraph.connectivity.state.value.online) return false
        if (AppGraph.limits.blockedUntil(session.token, "core") != null) return false
        return enough(AppGraph.limits.state.value["core"], System.currentTimeMillis())
    }

    internal fun enough(core: RateLimit?, now: Long): Boolean = core == null || core.remaining >= 20 || core.resetAt <= now

    // also unmetered only, and not when loading ahead is switched off
    fun prefetch(): Boolean = allowed() && AppGraph.settings.value.preload != io.github.professorengineergit.tentako.data.PreloadMode.OFF && !AppGraph.session.guest && AppGraph.connectivity.state.value.unmetered

    fun staleMs(): Long = if (AppGraph.session.guest) Freshness.GUEST_STALE_MS else Freshness.STALE_MS
}

// reloads when the screen comes back and the data is old or failed, or when one of our
// writes touched [scopes]. twice then, search lags a few seconds
@Composable
fun KeepFresh(
    loadedAt: Long?,
    failed: Boolean = false,
    busy: Boolean = false,
    scopes: Set<String> = setOf(Freshness.ANY),
    reload: (refresh: Boolean) -> Unit,
) {
    val at by rememberUpdatedState(loadedAt)
    val hasFailed by rememberUpdatedState(failed)
    val isBusy by rememberUpdatedState(busy)
    val wanted by rememberUpdatedState(scopes)
    val action by rememberUpdatedState(reload)
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    fun check() {
        if (isBusy || !Background.allowed()) return
        val t = at
        when {
            t == null -> if (hasFailed) action(false)
            Freshness.changedAfter(wanted, t) != null -> action(true)
            System.currentTimeMillis() - t > Background.staleMs() -> action(false)
        }
    }

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            check()
            Freshness.recent.collectLatest { list ->
                val t = at ?: return@collectLatest
                val change = list.lastOrNull { it.at > t && (Freshness.ANY in wanted || it.scopes.any { s -> s in wanted }) } ?: return@collectLatest
                delay((change.at + 1_500 - System.currentTimeMillis()).coerceAtLeast(0))
                if (Background.allowed()) action(true)
                delay(10_000)
                if (Background.allowed()) action(true)
            }
        }
    }
}
