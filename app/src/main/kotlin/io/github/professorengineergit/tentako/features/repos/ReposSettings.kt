package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.background.ReleaseWatch
import io.github.professorengineergit.tentako.widget.WidgetStore
import kotlinx.coroutines.launch
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.R
import android.content.Context
import androidx.core.content.edit
import io.github.professorengineergit.tentako.data.AppGraph
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class SyntaxTheme { APP, GITHUB_LIGHT, GITHUB_DARK }

data class CodeSettings(
    val fontSize: Int = 13,
    val tabWidth: Int = 4,
    val wrap: Boolean = false,
    val lineNumbers: Boolean = true,
    val highlight: Boolean = true,
    val theme: SyntaxTheme = SyntaxTheme.APP,
    val defaultScope: SearchScope = SearchScope.REPOSITORIES,
    /** recent searches and visited repos, local only */
    val keepHistory: Boolean = true,
    /** repo sections as a swipeable bar like github.com instead of a list */
    val sectionBar: Boolean = false,
    /** double tap on empty space in a folder goes up one level */
    val doubleTapUp: Boolean = false,
) {
    companion object {
        const val MIN_FONT = 8
        const val MAX_FONT = 28
    }
}

object ReposSettings {
    private val prefs by lazy { AppGraph.context.getSharedPreferences("repos_settings", Context.MODE_PRIVATE) }
    private val current by lazy { MutableStateFlow(read()) }
    val state: StateFlow<CodeSettings> get() = current.asStateFlow()
    val value: CodeSettings get() = current.value

    fun update(change: (CodeSettings) -> CodeSettings) {
        val next = change(current.value).let {
            it.copy(fontSize = it.fontSize.coerceIn(CodeSettings.MIN_FONT, CodeSettings.MAX_FONT), tabWidth = it.tabWidth.coerceIn(1, 8))
        }
        current.value = next
        prefs.edit {
            putInt("fontSize", next.fontSize)
            putInt("tabWidth", next.tabWidth)
            putBoolean("wrap", next.wrap)
            putBoolean("lineNumbers", next.lineNumbers)
            putBoolean("highlight", next.highlight)
            putString("theme", next.theme.name)
            putString("defaultScope", next.defaultScope.name)
            putBoolean("keepHistory", next.keepHistory)
            putBoolean("sectionBar", next.sectionBar)
            putBoolean("doubleTapUp", next.doubleTapUp)
        }
        if (!next.keepHistory) ReposHistory.clearAllHistory()
    }

    private fun read(): CodeSettings {
        val d = CodeSettings()
        return CodeSettings(
            fontSize = prefs.getInt("fontSize", d.fontSize),
            tabWidth = prefs.getInt("tabWidth", d.tabWidth),
            wrap = prefs.getBoolean("wrap", d.wrap),
            lineNumbers = prefs.getBoolean("lineNumbers", d.lineNumbers),
            highlight = prefs.getBoolean("highlight", d.highlight),
            theme = prefs.getString("theme", null)?.let { n -> SyntaxTheme.entries.firstOrNull { it.name == n } } ?: d.theme,
            defaultScope = prefs.getString("defaultScope", null)?.let { n -> SearchScope.entries.firstOrNull { it.name == n } } ?: d.defaultScope,
            keepHistory = prefs.getBoolean("keepHistory", d.keepHistory),
            sectionBar = prefs.getBoolean("sectionBar", d.sectionBar),
            doubleTapUp = prefs.getBoolean("doubleTapUp", d.doubleTapUp),
        )
    }
}

@Serializable
data class RecentSearch(val scope: SearchScope, val query: String)

@Serializable
data class VisitedRepo(val fullName: String, val description: String? = null, val language: String? = null, val at: Long = 0)

// last seen numbers, stars = -1 when unknown
@Serializable
data class RepoStats(
    val description: String? = null,
    val language: String? = null,
    val stars: Int = -1,
    val forks: Int = 0,
    val updatedAt: Long = 0,
    val isPrivate: Boolean = false,
    val archived: Boolean = false,
    val ownerAvatar: String? = null,
    val seenAt: Long = 0,
) {
    fun summary(fullName: String) = RepoSummary(fullName, description, language, stars, forks, updatedAt, isPrivate, false, archived, ownerAvatar)
}

// local only, GitHub has nowhere to keep these
object ReposHistory {
    private const val MAX_SEARCHES = 12
    private const val MAX_VISITED = 20

    data class State(
        val searches: List<RecentSearch> = emptyList(),
        val visited: List<VisitedRepo> = emptyList(),
        val pinned: List<String> = emptyList(),
        val stats: Map<String, RepoStats> = emptyMap(),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val store = PerAccount("repos_history", setOf("searches", "visited", "stats", "pinned"), ::read) {
        mapOf(
            "searches" to json.encodeToString(it.searches),
            "visited" to json.encodeToString(it.visited),
            "stats" to json.encodeToString(it.stats),
            "pinned" to json.encodeToString(it.pinned),
        )
    }
    val state: StateFlow<State> get() = store.state

    fun addSearch(scope: SearchScope, query: String) {
        if (!ReposSettings.value.keepHistory || query.isBlank()) return
        val item = RecentSearch(scope, query.trim())
        change { it.copy(searches = (listOf(item) + it.searches.filterNot { s -> s.query == item.query }).take(MAX_SEARCHES)) }
    }

    fun removeSearch(item: RecentSearch) = change { it.copy(searches = it.searches - item) }

    fun visited(repo: Repo) {
        if (!ReposSettings.value.keepHistory) return
        val item = VisitedRepo(repo.fullName, repo.description, repo.language, System.currentTimeMillis())
        change { it.copy(visited = (listOf(item) + it.visited.filterNot { v -> v.fullName == repo.fullName }).take(MAX_VISITED)) }
        seen(listOf(RepoSummary(repo.fullName, repo.description, repo.language, repo.stars, repo.forks, repo.pushedAt ?: 0, repo.isPrivate, repo.isFork, repo.archived, repo.ownerAvatar)))
    }

    fun seen(repos: List<RepoSummary>) = change { state ->
        val wanted = (state.pinned + state.visited.map { it.fullName }).toSet()
        val now = System.currentTimeMillis()
        val updates = repos.filter { it.fullName in wanted && it.stars >= 0 }.associate {
            it.fullName to RepoStats(it.description, it.language, it.stars, it.forks, it.updatedAt, it.isPrivate, it.archived, it.ownerAvatar, now)
        }
        if (updates.isEmpty() || updates.all { (k, v) -> state.stats[k]?.copy(seenAt = 0) == v.copy(seenAt = 0) }) state else state.copy(stats = state.stats + updates)
    }

    fun togglePin(fullName: String) = change { if (fullName in it.pinned) it.copy(pinned = it.pinned - fullName) else it.copy(pinned = it.pinned + fullName) }

    /** renamed or moved. GitHub leads on from the old name only until someone else takes it */
    fun renamed(old: String, new: String) = store.updateAll { renamed(it, old, new) }

    internal fun renamed(state: State, old: String, new: String): State = if (old == new) state else state.copy(
        pinned = state.pinned.map { if (it == old) new else it }.distinct(),
        visited = state.visited.map { if (it.fullName == old) it.copy(fullName = new) else it }.distinctBy { it.fullName },
        stats = state.stats[old]?.let { state.stats - old + (new to (state.stats[new] ?: it)) } ?: state.stats,
    )

    fun clearHistory() = change(::withoutHistory)

    /** the switch counts for every account */
    fun clearAllHistory() = store.updateAll(::withoutHistory)

    private fun withoutHistory(state: State) = kept(state.copy(searches = emptyList(), visited = emptyList()))

    fun clearPins() = change { it.copy(pinned = emptyList()) }

    fun clearSearches() = change { it.copy(searches = emptyList()) }

    private fun change(next: (State) -> State) = store.update { kept(next(it)) }

    private fun kept(state: State): State {
        val keep = (state.pinned + state.visited.map { it.fullName }).toSet()
        return state.copy(stats = state.stats.filterKeys { it in keep })
    }

    private fun read(get: (String) -> String?): State = State(
        searches = get("searches")?.let { runCatching { json.decodeFromString<List<RecentSearch>>(it) }.getOrNull() }.orEmpty(),
        visited = get("visited")?.let { runCatching { json.decodeFromString<List<VisitedRepo>>(it) }.getOrNull() }.orEmpty(),
        pinned = get("pinned")?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() }.orEmpty(),
        stats = get("stats")?.let { runCatching { json.decodeFromString<Map<String, RepoStats>>(it) }.getOrNull() }.orEmpty(),
    )
}

/** pins or unpins, says so and offers the way back */
fun togglePin(name: String) {
    val pinned = name in ReposHistory.state.value.pinned
    ReposHistory.togglePin(name)
    Snacks.show(Snack(if (pinned) R.string.repos_unpinned else R.string.repos_pinned_snack, listOf(name), action = R.string.undo) {
        if ((name in ReposHistory.state.value.pinned) != pinned) ReposHistory.togglePin(name)
    })
}

/** every list on this device that knows repositories by name */
object ReposNames {
    fun renamed(old: String, new: String) {
        ReposHistory.renamed(old, new)
        CodeBookmarks.renamed(old, new)
        ReleaseWatch.renamed(old, new)
        AppGraph.scope.launch { WidgetStore.renamed(old, new) }
    }
}
