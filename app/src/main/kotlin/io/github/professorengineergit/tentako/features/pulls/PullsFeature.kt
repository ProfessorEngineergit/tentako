package io.github.professorengineergit.tentako.features.pulls

import androidx.compose.runtime.Composable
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
    override fun Screen(path: List<String>, main: MainViewModel) {
        when (val p = PullsRoutes.parse(path)) {
            PullsPath.Settings -> PullsSettingsScreen(main)
            is PullsPath.Files -> FilesScreen(p.repository, p.number, main)
            is PullsPath.Commits -> CommitsScreen(p.repository, p.number, main)
            is PullsPath.Checks -> ChecksScreen(p.repository, p.number, main)
            is PullsPath.Commit -> CommitScreen(p.repository, p.sha, main)
            is PullsPath.New -> CreatePullScreen(p.repository, p.base, p.head, main)
            is PullsPath.Compare -> CompareScreen(p.repository, p.base, p.head, main)
            null -> ComingSoon(main)
        }
    }

    override fun route(parts: List<String>, query: Map<String, String>): List<String>? = PullsRoutes.route(parts, query)

    @Composable
    override fun ThreadSection(thread: Thread, main: MainViewModel) {
        if (thread.isPullRequest) PullHeader(thread, main)
    }

    override fun threadActions(thread: Thread): List<Action> {
        if (!thread.isPullRequest) return emptyList()
        fun open(path: PullsPath) = { main: MainViewModel -> main.navigate(Route.Screen(id, path.parts())) }
        return listOf(
            Action(R.string.pulls_action_files, run = open(PullsPath.Files(thread.repository, thread.number))),
            Action(R.string.pulls_action_commits, run = open(PullsPath.Commits(thread.repository, thread.number))),
            Action(R.string.pulls_action_checks, run = open(PullsPath.Checks(thread.repository, thread.number))),
        )
    }
}
