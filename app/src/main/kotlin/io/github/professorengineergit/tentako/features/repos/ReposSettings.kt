package io.github.professorengineergit.tentako.features.repos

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
        }
        if (!next.keepHistory) ReposHistory.clearHistory()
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
        )
    }
}

@Serializable
data class RecentSearch(val scope: SearchScope, val query: String)

@Serializable
data class VisitedRepo(val fullName: String, val description: String? = null, val language: String? = null, val at: Long = 0)

// local only, GitHub has nowhere to keep these
object ReposHistory {
    private const val MAX_SEARCHES = 12
    private const val MAX_VISITED = 20

    data class State(
        val searches: List<RecentSearch> = emptyList(),
        val visited: List<VisitedRepo> = emptyList(),
        val pinned: List<String> = emptyList(),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val prefs by lazy { AppGraph.context.getSharedPreferences("repos_history", Context.MODE_PRIVATE) }
    private val current by lazy { MutableStateFlow(read()) }
    val state: StateFlow<State> get() = current.asStateFlow()

    fun addSearch(scope: SearchScope, query: String) {
        if (!ReposSettings.value.keepHistory || query.isBlank()) return
        val item = RecentSearch(scope, query.trim())
        save(current.value.let { it.copy(searches = (listOf(item) + it.searches.filterNot { s -> s.query == item.query }).take(MAX_SEARCHES)) })
    }

    fun removeSearch(item: RecentSearch) = save(current.value.let { it.copy(searches = it.searches - item) })

    fun visited(repo: Repo) {
        if (!ReposSettings.value.keepHistory) return
        val item = VisitedRepo(repo.fullName, repo.description, repo.language, System.currentTimeMillis())
        save(current.value.let { it.copy(visited = (listOf(item) + it.visited.filterNot { v -> v.fullName == repo.fullName }).take(MAX_VISITED)) })
    }

    fun togglePin(fullName: String) = save(
        current.value.let { if (fullName in it.pinned) it.copy(pinned = it.pinned - fullName) else it.copy(pinned = it.pinned + fullName) },
    )

    fun clearHistory() = save(current.value.copy(searches = emptyList(), visited = emptyList()))

    fun clearPins() = save(current.value.copy(pinned = emptyList()))

    fun clearSearches() = save(current.value.copy(searches = emptyList()))

    private fun save(next: State) {
        current.value = next
        prefs.edit {
            putString("searches", json.encodeToString(next.searches))
            putString("visited", json.encodeToString(next.visited))
            putString("pinned", json.encodeToString(next.pinned))
        }
    }

    private fun read(): State = State(
        searches = prefs.getString("searches", null)?.let { runCatching { json.decodeFromString<List<RecentSearch>>(it) }.getOrNull() }.orEmpty(),
        visited = prefs.getString("visited", null)?.let { runCatching { json.decodeFromString<List<VisitedRepo>>(it) }.getOrNull() }.orEmpty(),
        pinned = prefs.getString("pinned", null)?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() }.orEmpty(),
    )
}
