package io.github.professorengineergit.tentako.features.pulls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.features.Entry
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.features.Action
import io.github.professorengineergit.tentako.features.Feature
import io.github.professorengineergit.tentako.ui.ComingSoon
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route

object PullsFeature : Feature {
    override val id = "pulls"

    @Composable
    override fun Screen(path: List<String>, main: MainViewModel) = WithEntryStore(id, path, main) {
        when (val p = PullsRoutes.parse(path)) {
            PullsPath.Settings -> PullsSettingsScreen(main)
            is PullsPath.Files -> FilesScreen(p.repository, p.number, main)
            is PullsPath.Commits -> CommitsScreen(p.repository, p.number, main)
            is PullsPath.Checks -> ChecksScreen(p.repository, p.number, main)
            is PullsPath.Commit -> CommitScreen(p.repository, p.sha, main)
            is PullsPath.New -> CreatePullScreen(p.repository, p.base, p.head, main)
            is PullsPath.Compare -> CompareScreen(p, main)
            null -> ComingSoon(main)
        }
    }

    override fun route(parts: List<String>, query: Map<String, String>): List<String>? = PullsRoutes.route(parts, query)

    @Composable
    override fun ThreadSection(thread: Thread, main: MainViewModel) {
        if (thread.isPullRequest) PullHeader(thread, main)
    }

    @Composable
    override fun entries(thread: Thread, main: MainViewModel): List<Entry> {
        if (!thread.isPullRequest) return emptyList()
        val model = pullModel(thread.repository, thread.number)
        val state by model.state.collectAsStateWithLifecycle()
        return state.reviews.filter { it.submittedAt != null && (it.body.isNotBlank() || it.state != ReviewState.COMMENTED) && it.state != ReviewState.PENDING }
            .map { r -> Entry(r.submittedAt!!, "review:${r.id}") { ReviewEntry(r, thread, main) } }
    }

    override fun threadActions(thread: Thread): List<Action> {
        if (!thread.isPullRequest) return emptyList()
        // the one thing worth a shortcut from far down a long conversation, the card has the rest
        return listOf(Action(R.string.pulls_action_files) { main -> main.navigate(Route.Screen(id, PullsPath.Files(thread.repository, thread.number).parts())) })
    }
}
