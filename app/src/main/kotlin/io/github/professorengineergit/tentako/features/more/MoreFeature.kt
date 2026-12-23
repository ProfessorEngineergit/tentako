package io.github.professorengineergit.tentako.features.more

import androidx.compose.runtime.Composable
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.features.Feature
import io.github.professorengineergit.tentako.ui.ComingSoon
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route

/** the smaller parts of github.com: invitations, activity, deployments, teams, blocked people, service status */
object MoreFeature : Feature {
    override val id = "more"

    fun screen(vararg path: String) = Route.Screen(id, path.toList())

    @Composable
    override fun Screen(path: List<String>, main: MainViewModel) {
        val head = path.firstOrNull().orEmpty()
        val second = path.getOrNull(1)
        when {
            head == "invitations" -> InvitationsScreen(main)
            head == "blocked" -> BlockedScreen(main)
            head == "status" -> StatusScreen(main)
            head == "offline" -> OfflineScreen(main)
            GitHubLinks.isRepository(head) && second == "find" -> OfflineSearchScreen(head, main)
            head == "teams" && second != null && GitHubLinks.isLogin(second) ->
                path.getOrNull(2)?.let { TeamScreen(second, it, main) } ?: TeamsScreen(second, main)
            GitHubLinks.isRepository(head) && second == "activity" -> ActivityScreen(head, main)
            GitHubLinks.isRepository(head) && second == "deployments" -> DeploymentsScreen(head, main)
            else -> ComingSoon(main)
        }
    }

    override fun route(parts: List<String>, query: Map<String, String>): List<String>? {
        if (parts == listOf("settings", "blocked_users")) return listOf("blocked")
        if (parts.firstOrNull() == "orgs" && parts.size >= 3 && GitHubLinks.isLogin(parts[1])) return when {
            parts.size == 3 && parts[2] == "invitation" -> listOf("invitations")
            parts.size == 3 && parts[2] == "teams" -> listOf("teams", parts[1])
            parts.size == 4 && parts[2] == "teams" && SLUG.matches(parts[3]) -> listOf("teams", parts[1], parts[3])
            else -> null
        }
        if (parts.size < 3 || !GitHubLinks.isRepository("${parts[0]}/${parts[1]}")) return null
        val repo = "${parts[0]}/${parts[1]}"
        return when {
            parts.size == 3 && parts[2] == "invitations" -> listOf("invitations")
            parts.size == 3 && parts[2] == "activity" -> listOf(repo, "activity")
            // .../deployments, .../deployments/<environment>, .../deployments/activity_log
            parts[2] == "deployments" -> listOf(repo, "deployments")
            else -> null
        }
    }

    private val SLUG = Regex("[A-Za-z0-9_-]+")
}
