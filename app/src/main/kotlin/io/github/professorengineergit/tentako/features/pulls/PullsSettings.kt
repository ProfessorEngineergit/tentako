package io.github.professorengineergit.tentako.features.pulls

import android.content.Context
import androidx.core.content.edit
import io.github.professorengineergit.tentako.data.AppGraph
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DiffMode { AUTO, UNIFIED, SPLIT }

data class PullsPrefs(
    val diffMode: DiffMode = DiffMode.AUTO,
    val fontSize: Int = 12,
    val wrap: Boolean = false,
    val tabWidth: Int = 4,
    /** null = first the repo allows */
    val mergeMethod: MergeMethod? = null,
    val deleteBranch: Boolean = false,
    val showWhitespace: Boolean = true,
    val syncViewed: Boolean = true,
    /** in the list of changed files */
    val hideViewed: Boolean = false,
) {
    companion object {
        val FONT_SIZES = listOf(10, 11, 12, 13, 14, 16, 18)
        val TAB_WIDTHS = listOf(2, 4, 8)
    }
}

/** the feature's own SharedPreferences */
object PullsSettings {
    private val prefs by lazy { AppGraph.context.getSharedPreferences("pulls_settings", Context.MODE_PRIVATE) }
    private val current by lazy { MutableStateFlow(read()) }
    val state: StateFlow<PullsPrefs> get() = current.asStateFlow()
    val value: PullsPrefs get() = current.value

    fun update(change: (PullsPrefs) -> PullsPrefs) {
        val next = change(current.value)
        current.value = next
        prefs.edit {
            putString("diffMode", next.diffMode.name)
            putInt("fontSize", next.fontSize)
            putBoolean("wrap", next.wrap)
            putInt("tabWidth", next.tabWidth)
            putString("mergeMethod", next.mergeMethod?.name)
            putBoolean("deleteBranch", next.deleteBranch)
            putBoolean("showWhitespace", next.showWhitespace)
            putBoolean("syncViewed", next.syncViewed)
            putBoolean("hideViewed", next.hideViewed)
        }
    }

    /** after an import replaced them */
    fun reload() {
        current.value = read()
    }

    private fun read(): PullsPrefs {
        val d = PullsPrefs()
        return PullsPrefs(
            diffMode = prefs.getString("diffMode", null)?.let { n -> DiffMode.entries.firstOrNull { it.name == n } } ?: d.diffMode,
            fontSize = prefs.getInt("fontSize", d.fontSize),
            wrap = prefs.getBoolean("wrap", d.wrap),
            tabWidth = prefs.getInt("tabWidth", d.tabWidth),
            mergeMethod = prefs.getString("mergeMethod", null)?.let { n -> MergeMethod.entries.firstOrNull { it.name == n } },
            deleteBranch = prefs.getBoolean("deleteBranch", d.deleteBranch),
            showWhitespace = prefs.getBoolean("showWhitespace", d.showWhitespace),
            syncViewed = prefs.getBoolean("syncViewed", d.syncViewed),
            hideViewed = prefs.getBoolean("hideViewed", d.hideViewed),
        )
    }
}
