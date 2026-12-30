package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.issues.IssueListScreen
import androidx.compose.runtime.Composable
import io.github.professorengineergit.tentako.features.Feature
import io.github.professorengineergit.tentako.ui.ComingSoon
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route

/** empty path = Explore tab. See [RepoPaths] for all addresses */
object ReposFeature : Feature {
    override val id = "repos"

    override fun preloads(path: List<String>): Boolean = RepoPaths.decode(path) is RepoPage.Release

    override suspend fun preload(path: List<String>, all: Boolean) {
        val page = RepoPaths.decode(path) as? RepoPage.Release ?: return
        if (page.draft != null) ReposSource.release(page.repo, page.draft, false) else ReposSource.release(page.repo, page.tag, false)
    }

    @Composable
    override fun Screen(path: List<String>, main: MainViewModel) {
        when (val page = RepoPaths.decode(path)) {
            RepoPage.Explore -> ExploreScreen(main)
            RepoPage.Settings -> ReposSettingsScreen(main)
            is RepoPage.Stars -> StarsScreen(main, page.list)
            RepoPage.Rising -> RisingScreen(main)
            RepoPage.Apps -> AppsScreen(main)
            is RepoPage.Projects -> ProjectsScreen(page.owner, page.org, main)
            is RepoPage.Bookmarks -> BookmarksScreen(main, page.repo)
            is RepoPage.Project -> ProjectScreen(page.id, main)
            is RepoPage.ProjectLink -> ProjectLinkScreen(page.owner, page.number, page.org, main)
            is RepoPage.Search -> SearchScreen(page, main)
            is RepoPage.Repository -> RepoScreen(page.repo, main)
            is RepoPage.Code -> if (page.ref == null) ResolveScreen(page, main) else when (page.kind) {
                CodeKind.COMMITS -> CommitsScreen(page.repo, page.ref, page.path, main)
                CodeKind.EDIT -> EditorScreen(page.repo, page.ref, page.path, isNew = false, main)
                CodeKind.NEW -> EditorScreen(page.repo, page.ref, page.path, isNew = true, main)
                else -> CodeScreen(page.repo, page.ref, page.path, page.lines, main, blame = page.kind == CodeKind.BLAME)
            }
            is RepoPage.Section -> when (page.section) {
                RepoSection.PULLS -> IssueListScreen(page.repo, "is:pr is:open", main)
                RepoSection.RELEASES -> ReleasesScreen(page.repo, main)
                RepoSection.BRANCHES -> BranchesScreen(page.repo, tags = false, main)
                RepoSection.TAGS -> BranchesScreen(page.repo, tags = true, main)
                else -> PeopleScreen(page.repo, page.section, main)
            }
            is RepoPage.Release -> ReleaseScreen(page.repo, page.tag, page.draft, main)
            is RepoPage.NewRelease -> ReleasesScreen(page.repo, main, create = true)
            is RepoPage.CreateRepo -> CreateRepoScreen(page.owner, main)
            is RepoPage.RepoSettings -> RepoSettingsScreen(page.repo, main)
            is RepoPage.Wiki -> WikiScreen(page.repo, page.page, main)
            is RepoPage.Security -> SecurityScreen(page.repo, main)
            is RepoPage.Insights -> InsightsScreen(page.repo, main)
            null -> ComingSoon(main)
        }
    }

    override fun route(parts: List<String>, query: Map<String, String>): List<String>? {
        // the app only knows our own lists
        if (parts.size == 4 && parts[0] == "stars" && parts[2] == "lists") return if (AppGraph.session.demo || parts[1].equals(AppGraph.session.login, ignoreCase = true)) listOf("stars", parts[3]) else null
        return RepoPaths.route(parts, query)
    }
}

fun MainViewModel.repos(path: List<String>) = navigate(Route.Screen(ReposFeature.id, path))

/** see [MainViewModel.replaceTop] */
fun MainViewModel.reposInstead(path: List<String>) = replaceTop(Route.Screen(ReposFeature.id, path))

/** see [MainViewModel.up] */
fun MainViewModel.reposUp(path: List<String>) = up(Route.Screen(ReposFeature.id, path))
