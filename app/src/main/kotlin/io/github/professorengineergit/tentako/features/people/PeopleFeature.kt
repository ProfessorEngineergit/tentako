package io.github.professorengineergit.tentako.features.people

import androidx.compose.runtime.Composable
import io.github.professorengineergit.tentako.features.repos.StarsScreen
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.features.Feature
import io.github.professorengineergit.tentako.ui.ComingSoon
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.features.recap.RecapScreen

/**
  * "You" tab and people stuff: profiles, orgs, gists, discussions, rich Markdown options.
 *
 * Paths: `[]` You, `["user", login]`, `["org", login]`, `["edit"]`, `["recap"]`, `["stats"(, login)]`, `["repos"(, login)]`,
 * `["starred"(, login)]`, `["followers"(, login)]`, `["following"(, login)]`, `["orgs"(, login)]`,
 * `["members", org]`, `["gists"(, login)]`, `["gist-new"]`, `["gist", id(, "edit" | "revisions" | "rev", sha)]`,
 * `["discussions"]`, `["owner/repo", "discussions"(, number(, comment) | "new"(, "category=ideas", "title=…", "body=…") | "category", slug)]`,
 * `["settings"]`.
 */
object PeopleFeature : Feature {
    override val id = "people"

    fun screen(vararg path: String) = Route.Screen(id, path.toList())

    @Composable
    override fun Screen(path: List<String>, main: MainViewModel) {
        val first = path.getOrNull(0)
        val second = path.getOrNull(1)
        when {
            path.isEmpty() -> YouScreen(main)
            first == "user" && second != null -> ProfileScreen(second, main)
            first == "org" && second != null -> ProfileScreen(second, main)
            first == "edit" -> EditProfileScreen(main)
            first == "recap" -> RecapScreen(main)
            first == "stats" -> ContributionStatsScreen(second, main)
            first == "feed" -> FeedScreen(main)
            first == "repos" -> RepoListScreen(RepoList.REPOS, second, main)
            // your own stars have lists and search
            first == "starred" && (second == null || PeopleApi.isMe(second)) -> StarsScreen(main)
            first == "starred" -> RepoListScreen(RepoList.STARRED, second, main)
            first == "followers" -> AccountListScreen(AccountList.FOLLOWERS, second, main)
            first == "following" -> AccountListScreen(AccountList.FOLLOWING, second, main)
            first == "orgs" -> AccountListScreen(AccountList.ORGS, second, main)
            first == "members" && second != null -> AccountListScreen(AccountList.MEMBERS, second, main)
            first == "gists" -> GistsScreen(second, main)
            first == "gist-new" -> GistEditScreen(null, main)
            first == "gist" && second != null -> when (path.getOrNull(2)) {
                null -> GistScreen(second, null, main)
                "edit" -> GistEditScreen(second, main)
                "revisions" -> GistRevisionsScreen(second, main)
                "rev" -> GistScreen(second, path.getOrNull(3), main)
                else -> ComingSoon(main)
            }
            first == "discussions" -> DiscussionsScreen(null, main)
            first == "settings" -> PeopleSettingsScreen(main)
            first != null && GitHubLinks.isRepository(first) && second == "discussions" -> when (val third = path.getOrNull(2)) {
                null -> DiscussionsScreen(first, main)
                "new" -> NewDiscussionScreen(first, main, path.drop(3).associate { it.substringBefore('=') to it.substringAfter('=') })
                "category" -> DiscussionsScreen(first, main, path.getOrNull(3))
                "closed" -> DiscussionsScreen(first, main, onlyClosed = true)
                "titled" -> TitledDiscussion(first, path.getOrNull(3).orEmpty(), main)
                else -> third.toIntOrNull()?.let { DiscussionScreen(first, it, main, comment = path.getOrNull(3)) } ?: ComingSoon(main)
            }
            else -> ComingSoon(main)
        }
    }

    override fun preloads(path: List<String>): Boolean = path.size == 4 && path[1] == "discussions" && path[2] == "titled"

    override suspend fun preload(path: List<String>, all: Boolean) {
        PeopleApi.discussionTitled(path[0], path[3]).value?.let { PeopleApi.discussion(path[0], it, false) }
    }

    override fun route(parts: List<String>, query: Map<String, String>): List<String>? = PeopleRoutes.route(parts, query)
}
