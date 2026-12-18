package io.github.professorengineergit.tentako.features.repos

import androidx.compose.runtime.Composable
import io.github.professorengineergit.tentako.features.Feature
import io.github.professorengineergit.tentako.ui.ComingSoon
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route

/**
 * Explore (search and your repositories), repositories, code, history, releases and branches.
 * Its empty path is the Explore tab. See [RepoPaths] for all addresses.
 */
object ReposFeature : Feature {
    override val id = "repos"

    @Composable
    override fun Screen(path: List<String>, main: MainViewModel) {
        when (val page = RepoPaths.decode(path)) {
            RepoPage.Explore -> ExploreScreen(main)
            RepoPage.Settings -> ReposSettingsScreen(main)
            RepoPage.Stars -> StarsScreen(main)
            RepoPage.Rising -> RisingScreen(main)
            RepoPage.Projects -> ProjectsScreen(main)
            is RepoPage.Project -> ProjectBoardScreen(page.id, main)
            is RepoPage.Search -> SearchScreen(page, main)
            is RepoPage.Repository -> RepoScreen(page.repo, main)
            is RepoPage.Code -> if (page.ref == null) ResolveScreen(page, main) else when (page.kind) {
                CodeKind.COMMITS -> CommitsScreen(page.repo, page.ref, page.path, main)
                CodeKind.EDIT -> EditorScreen(page.repo, page.ref, page.path, isNew = false, main)
                CodeKind.NEW -> EditorScreen(page.repo, page.ref, page.path, isNew = true, main)
                else -> CodeScreen(page.repo, page.ref, page.path, page.lines, main)
            }
            is RepoPage.Section -> when (page.section) {
                RepoSection.PULLS -> PullsScreen(page.repo, main)
                RepoSection.RELEASES -> ReleasesScreen(page.repo, main)
                RepoSection.BRANCHES -> BranchesScreen(page.repo, tags = false, main)
                RepoSection.TAGS -> BranchesScreen(page.repo, tags = true, main)
                else -> PeopleScreen(page.repo, page.section, main)
            }
            is RepoPage.Release -> ReleaseScreen(page.repo, page.tag, main)
            is RepoPage.CreateRepo -> CreateRepoScreen(page.owner, main)
            is RepoPage.RepoSettings -> RepoSettingsScreen(page.repo, main)
            is RepoPage.Wiki -> WikiScreen(page.repo, page.page, main)
            is RepoPage.Security -> SecurityScreen(page.repo, main)
            is RepoPage.Insights -> InsightsScreen(page.repo, main)
            null -> ComingSoon(main)
        }
    }

    override fun route(parts: List<String>, query: Map<String, String>): List<String>? = RepoPaths.route(parts, query)
}

/** Opens a screen of this feature. */
fun MainViewModel.repos(path: List<String>) = navigate(Route.Screen(ReposFeature.id, path))
