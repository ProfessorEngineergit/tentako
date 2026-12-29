package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.GitHubLinks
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
    /** the arrow in files and folders leads straight out to the repository, not one folder up */
    val arrowLeavesCode: Boolean = true,
    /** sections of Explore that are folded away */
    val folded: Set<String> = emptySet(),
    /** how the own stars and the own repositories were last looked at. the names belong to the list of repositories, empty = its first choice */
    val starSort: StarSort = StarSort.STARRED,
    val starHideForks: Boolean = false,
    val starHideArchived: Boolean = false,
    val ownSort: String = "",
    val ownAffiliation: String = "",
    val ownHideForks: Boolean = false,
    val ownHideArchived: Boolean = false,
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
            putBoolean("arrowLeavesCode", next.arrowLeavesCode)
            putStringSet("folded", next.folded)
            putString("starSort", next.starSort.name)
            putBoolean("starHideForks", next.starHideForks)
            putBoolean("starHideArchived", next.starHideArchived)
            putString("ownSort", next.ownSort)
            putString("ownAffiliation", next.ownAffiliation)
            putBoolean("ownHideForks", next.ownHideForks)
            putBoolean("ownHideArchived", next.ownHideArchived)
        }
        if (!next.keepHistory) ReposHistory.clearAllHistory()
    }

    /** after an import replaced them */
    fun reload() {
        current.value = read()
        if (!value.keepHistory) ReposHistory.clearAllHistory()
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
            arrowLeavesCode = prefs.getBoolean("arrowLeavesCode", d.arrowLeavesCode),
            folded = prefs.getStringSet("folded", null)?.toSet() ?: d.folded,
            starSort = prefs.getString("starSort", null)?.let { n -> StarSort.entries.firstOrNull { it.name == n } } ?: d.starSort,
            starHideForks = prefs.getBoolean("starHideForks", d.starHideForks),
            starHideArchived = prefs.getBoolean("starHideArchived", d.starHideArchived),
            ownSort = prefs.getString("ownSort", null) ?: d.ownSort,
            ownAffiliation = prefs.getString("ownAffiliation", null) ?: d.ownAffiliation,
            ownHideForks = prefs.getBoolean("ownHideForks", d.ownHideForks),
            ownHideArchived = prefs.getBoolean("ownHideArchived", d.ownHideArchived),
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
    const val KEEP_CLEARED_DAYS = 30
    private const val KEEP_CLEARED_MS = KEEP_CLEARED_DAYS * 24 * 3_600_000L

    data class State(
        val searches: List<RecentSearch> = emptyList(),
        val visited: List<VisitedRepo> = emptyList(),
        val pinned: List<String> = emptyList(),
        val stats: Map<String, RepoStats> = emptyMap(),
        /** taken off the list of recent repositories, but not gone before [KEEP_CLEARED_MS] */
        val cleared: List<VisitedRepo> = emptyList(),
        val clearedAt: Long = 0,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val store = PerAccount("repos_history", setOf("searches", "visited", "stats", "pinned", "cleared", "clearedAt"), { read(it) }) {
        mapOf(
            "searches" to json.encodeToString(it.searches),
            "visited" to json.encodeToString(it.visited),
            "stats" to json.encodeToString(it.stats),
            "pinned" to json.encodeToString(it.pinned),
            "cleared" to json.encodeToString(it.cleared),
            "clearedAt" to it.clearedAt.toString(),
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

    /** account -> its pins, for the settings file */
    fun pins(): Map<String, String> = store.stored("pinned").filterValues { it != "[]" }

    fun addPins(saved: Map<String, Any>) = saved.forEach { (slot, text) ->
        val names = runCatching { json.decodeFromString<List<String>>(text as String) }.getOrNull().orEmpty().filter(GitHubLinks::isRepository)
        if (names.isNotEmpty()) store.updateSlot(slot) { it.copy(pinned = (it.pinned + names).distinct()) }
    }

    fun movePin(fullName: String, by: Int) = change { it.copy(pinned = moved(it.pinned, fullName, by)) }

    internal fun moved(names: List<String>, name: String, by: Int): List<String> {
        val at = names.indexOf(name)
        if (at < 0 || at + by !in names.indices) return names
        return names.toMutableList().apply { add(at + by, removeAt(at)) }
    }

    /** renamed or moved. GitHub leads on from the old name only until someone else takes it */
    fun renamed(old: String, new: String) = store.updateAll { renamed(it, old, new) }

    internal fun renamed(state: State, old: String, new: String): State = if (old == new) state else state.copy(
        pinned = state.pinned.map { if (it == old) new else it }.distinct(),
        visited = state.visited.map { if (it.fullName == old) it.copy(fullName = new) else it }.distinctBy { it.fullName },
        cleared = state.cleared.map { if (it.fullName == old) it.copy(fullName = new) else it }.distinctBy { it.fullName },
        stats = state.stats[old]?.let { state.stats - old + (new to (state.stats[new] ?: it)) } ?: state.stats,
    )

    /** off the screen at once, for good only after a while: a slip can be taken back */
    fun clearVisited() = change { clearVisited(it, System.currentTimeMillis()) }

    fun restoreVisited() = change(::restoreVisited)

    fun removeVisited(name: String) = change { it.copy(visited = it.visited.filterNot { v -> v.fullName == name }) }

    fun addVisited(item: VisitedRepo) = change { it.copy(visited = (it.visited.filterNot { v -> v.fullName == item.fullName } + item).sortedByDescending { v -> v.at }.take(MAX_VISITED)) }

    internal fun clearVisited(state: State, now: Long): State =
        if (state.visited.isEmpty()) state else state.copy(visited = emptyList(), cleared = joined(state.visited, state.cleared), clearedAt = now)

    /** what was opened since stays on top */
    internal fun restoreVisited(state: State): State =
        state.copy(visited = joined(state.visited, state.cleared), cleared = emptyList(), clearedAt = 0)

    private fun joined(a: List<VisitedRepo>, b: List<VisitedRepo>) = (a + b).sortedByDescending { it.at }.distinctBy { it.fullName }.take(MAX_VISITED)

    /** the time is over */
    internal fun expired(state: State, now: Long): State =
        if (state.cleared.isEmpty() || now - state.clearedAt < KEEP_CLEARED_MS) state else state.copy(cleared = emptyList(), clearedAt = 0)

    fun clearHistory() = change(::withoutHistory)

    /** the switch counts for every account */
    fun clearAllHistory() = store.updateAll(::withoutHistory)

    private fun withoutHistory(state: State) = kept(state.copy(searches = emptyList(), visited = emptyList(), cleared = emptyList(), clearedAt = 0))

    fun clearPins() = change { it.copy(pinned = emptyList()) }

    fun clearSearches() = change { it.copy(searches = emptyList()) }

    fun restoreSearches(before: List<RecentSearch>) = change { it.copy(searches = restored(it.searches, before)) }

    /** what was searched since stays on top */
    internal fun restored(now: List<RecentSearch>, before: List<RecentSearch>) = (now + before).distinctBy { it.query }.take(MAX_SEARCHES)

    private fun change(next: (State) -> State) = store.update { kept(expired(next(it), System.currentTimeMillis())) }

    private fun kept(state: State): State {
        val keep = (state.pinned + state.visited.map { it.fullName }).toSet()
        return state.copy(stats = state.stats.filterKeys { it in keep })
    }

    /** also at every look, so that nothing outlives its time only because nobody changes anything */
    fun tidy() = change { it }

    private fun read(get: (String) -> String?): State = State(
        searches = get("searches")?.let { runCatching { json.decodeFromString<List<RecentSearch>>(it) }.getOrNull() }.orEmpty(),
        visited = get("visited")?.let { runCatching { json.decodeFromString<List<VisitedRepo>>(it) }.getOrNull() }.orEmpty(),
        pinned = get("pinned")?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() }.orEmpty(),
        stats = get("stats")?.let { runCatching { json.decodeFromString<Map<String, RepoStats>>(it) }.getOrNull() }.orEmpty(),
        cleared = get("cleared")?.let { runCatching { json.decodeFromString<List<VisitedRepo>>(it) }.getOrNull() }.orEmpty(),
        clearedAt = get("clearedAt")?.toLongOrNull() ?: 0,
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

/** empties the recent searches and offers the way back */
fun clearSearches() {
    val before = ReposHistory.state.value.searches
    ReposHistory.clearSearches()
    Snacks.show(Snack(R.string.repos_searches_cleared, action = R.string.undo) { ReposHistory.restoreSearches(before) })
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
