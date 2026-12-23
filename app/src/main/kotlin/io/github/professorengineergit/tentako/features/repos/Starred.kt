package io.github.professorengineergit.tentako.features.repos

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.ui.Background
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** what GitHub said about our stars, from whichever screen asked, so every list shows the same */
object Starred {
    data class Known(val starred: Boolean, val at: Long)
    data class State(val account: String = "", val repos: Map<String, Known> = emptyMap()) {
        operator fun get(repo: String): Known? = repos[repo.lowercase(Locale.ROOT)]

        /** newer answers win. [complete]: everything not named has no star */
        fun with(account: String, names: Collection<String>, starred: Boolean, at: Long, complete: Boolean = false): State {
            val before = if (account == this.account) repos else emptyMap()
            val keys = names.map { it.lowercase(Locale.ROOT) }.toSet()
            val news = keys.filter { (before[it]?.at ?: 0) <= at }.associateWith { Known(starred, at) }
            val gone = if (!complete) emptyMap() else before.filter { (key, known) -> known.starred && key !in keys && known.at <= at }.mapValues { Known(false, at) }
            return State(account, before + gone + news)
        }
    }

    private const val PAGES = 20
    private const val AGAIN_MS = 30 * 60_000L

    private val current = MutableStateFlow(State())
    val state: StateFlow<State> = current.asStateFlow()
    @Volatile private var asked = "" to 0L

    fun account(): String = AppGraph.session.run { "${state.value}:${active.value}" }

    fun learn(account: String, names: Collection<String>, starred: Boolean, at: Long, complete: Boolean = false) =
        current.update { it.with(account, names, starred, at, complete) }

    /** the stars a list needs, once in a while and only when requests are cheap */
    fun ensure() {
        val me = account()
        val now = System.currentTimeMillis()
        if (asked.first == me && now - asked.second < AGAIN_MS) return
        when (AppGraph.session.state.value) {
            Session.Kind.DEMO -> { asked = me to now; learn(me, ReposDemo.starredNames(), true, now, complete = true) }
            Session.Kind.ACCOUNT -> {
                if (!Background.allowed()) return
                asked = me to now
                AppGraph.scope.launch {
                    try {
                        StarsSource.allStarred(refresh = false, pages = PAGES)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // the next list asks again
                        asked = "" to 0L
                    }
                }
            }
            else -> Unit
        }
    }
}

/** our star as shown everywhere, waiting changes included. null = not known */
@Composable
fun rememberStarred(repo: String, load: Boolean = true): Boolean? {
    if (load) LaunchedEffect(Unit) { Starred.ensure() }
    val known by Starred.state.collectAsStateWithLifecycle()
    val pending by AppGraph.outbox.state.collectAsStateWithLifecycle()
    val sent by Freshness.recent.collectAsStateWithLifecycle()
    val mine = if (known.account == Starred.account()) known[repo] else null
    return ReposActions.shownStar(pending, sent, repo, mine?.at) ?: mine?.starred
}
