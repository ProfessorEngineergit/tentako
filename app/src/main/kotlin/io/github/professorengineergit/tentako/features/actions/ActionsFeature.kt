package io.github.professorengineergit.tentako.features.actions

import androidx.compose.runtime.Composable
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.features.Feature
import io.github.professorengineergit.tentako.ui.ComingSoon
import io.github.professorengineergit.tentako.ui.MainViewModel

object ActionsFeature : Feature {
    override val id = "actions"

    @Composable
    override fun Screen(path: List<String>, main: MainViewModel) {
        if (path == listOf(ActionsLinks.SETTINGS)) return ActionsSettingsScreen(main)
        val repository = path.firstOrNull()?.takeIf(GitHubLinks::isRepository) ?: return ComingSoon(main)
        val rest = path.drop(1)
        fun id(i: Int) = rest.getOrNull(i)?.toLongOrNull()
        when {
            rest.isEmpty() -> RunsScreen(repository, null, null, main)
            rest.size == 2 && rest[0] == "filter" -> RunsScreen(repository, rest[1], null, main)
            rest.size == 2 && rest[0] == "workflow" -> RunsScreen(repository, null, rest[1], main)
            rest[0] == "runs" && id(1) != null -> RunScreen(repository, id(1)!!, if (rest.getOrNull(2) == "attempts") id(3)?.toInt() else null, main)
            rest[0] == "jobs" && id(1) != null -> LogScreen(repository, id(1)!!, main)
            rest == listOf("workflows") -> WorkflowsScreen(repository, main)
            rest.size == 3 && rest[0] == "workflows" && rest[2] == "run" && id(1) != null -> DispatchScreen(repository, id(1)!!, main)
            else -> ComingSoon(main)
        }
    }

    override fun route(parts: List<String>, query: Map<String, String>): List<String>? = ActionsLinks.route(parts, query)
}
