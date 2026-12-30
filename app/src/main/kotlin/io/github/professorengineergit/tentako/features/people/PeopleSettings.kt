package io.github.professorengineergit.tentako.features.people

import android.content.Context
import androidx.core.content.edit
import io.github.professorengineergit.tentako.data.AppGraph
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PeopleOptions(
    /** off = show source */
    val mermaid: Boolean = true,
    /** off = show TeX source */
    val math: Boolean = true,
    /** for long threads on slow phones */
    val diagramsOnTap: Boolean = false,
    /** @mentions, #123, :emoji: */
    val smartText: Boolean = true,
    val showContributions: Boolean = true,
    val showProfileReadme: Boolean = true,
    val wrapCode: Boolean = false,
    /** among the releases in the feed */
    val feedPreReleases: Boolean = false,
    /** repositories somebody may not know, between the rest */
    val feedFinds: Boolean = true,
    /** the feed opens the way it was left */
    val feedSource: FeedSource = FeedSource.FOR_YOU,
    val feedFilter: FeedFilter = FeedFilter.ALL,
)

/** own SharedPreferences, separate from the main settings */
object PeopleSettings {
    private var store: Store? = null

    private class Store(context: Context) {
        val prefs = context.getSharedPreferences("people_settings", Context.MODE_PRIVATE)
        val state = MutableStateFlow(read())
        val public: StateFlow<PeopleOptions> = state.asStateFlow()

        fun read(): PeopleOptions {
            val d = PeopleOptions()
            return PeopleOptions(
                mermaid = prefs.getBoolean("mermaid", d.mermaid),
                math = prefs.getBoolean("math", d.math),
                diagramsOnTap = prefs.getBoolean("diagramsOnTap", d.diagramsOnTap),
                smartText = prefs.getBoolean("smartText", d.smartText),
                showContributions = prefs.getBoolean("showContributions", d.showContributions),
                showProfileReadme = prefs.getBoolean("showProfileReadme", d.showProfileReadme),
                wrapCode = prefs.getBoolean("wrapCode", d.wrapCode),
                feedPreReleases = prefs.getBoolean("feedPreReleases", d.feedPreReleases),
                feedFinds = prefs.getBoolean("feedFinds", d.feedFinds),
                feedSource = prefs.getString("feedView", null)?.let { n -> FeedSource.entries.firstOrNull { it.name == n } } ?: d.feedSource,
                feedFilter = prefs.getString("feedFilter", null)?.let { n -> FeedFilter.entries.firstOrNull { it.name == n } } ?: d.feedFilter,
            )
        }

        fun write(o: PeopleOptions) = prefs.edit {
            putBoolean("mermaid", o.mermaid)
            putBoolean("math", o.math)
            putBoolean("diagramsOnTap", o.diagramsOnTap)
            putBoolean("smartText", o.smartText)
            putBoolean("showContributions", o.showContributions)
            putBoolean("showProfileReadme", o.showProfileReadme)
            putBoolean("wrapCode", o.wrapCode)
            putBoolean("feedPreReleases", o.feedPreReleases)
            putBoolean("feedFinds", o.feedFinds)
            putString("feedView", o.feedSource.name)
            putString("feedFilter", o.feedFilter.name)
        }
    }

    private fun store(): Store = store ?: synchronized(this) { store ?: Store(AppGraph.context).also { store = it } }

    val state: StateFlow<PeopleOptions> get() = store().public
    val value: PeopleOptions get() = store().state.value

    fun update(change: (PeopleOptions) -> PeopleOptions) {
        val s = store()
        val next = change(s.state.value)
        s.state.value = next
        s.write(next)
    }

    /** after an import replaced them */
    fun reload() = store().run { state.value = read() }
}
