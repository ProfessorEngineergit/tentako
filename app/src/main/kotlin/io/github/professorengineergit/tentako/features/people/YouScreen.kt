package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.features.repos.shareText
import androidx.compose.material.icons.filled.Share
import androidx.compose.ui.platform.LocalContext
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.features.copilot.CopilotFeature
import io.github.professorengineergit.tentako.features.more.MoreFeature
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.features.repos.compactCount
import io.github.professorengineergit.tentako.ui.GroupCard
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.features.recap.RecapCard

@Composable
fun YouScreen(main: MainViewModel) {
    val loader = rememberLoader("me") { PeopleApi.me(it) }
    val state by loader.state.collectAsStateWithLifecycle()
    val options by PeopleSettings.state.collectAsStateWithLifecycle()
    if (options.showContributions) rememberContributions(null)
    val me = state.loaded?.value
    val readme = if (options.showProfileReadme && me != null) rememberReadme(me.login) else null
    OnSent("profile:") { loader.load(true) }
    val context = LocalContext.current
    ScreenScaffold(
        stringResource(R.string.tab_you), main,
        actions = {
            if (me != null) {
                IconButton(onClick = { shareText(context, me.url) }) { Icon(Icons.Filled.Share, stringResource(R.string.share)) }
                IconButton(onClick = { main.navigate(PeopleFeature.screen("edit")) }) { Icon(Icons.Outlined.Edit, stringResource(R.string.people_edit_profile)) }
            }
            IconButton(onClick = { main.accountSheet = true }) { Icon(TentakoIcons.Accounts, stringResource(R.string.accounts_title)) }
            IconButton(onClick = { main.navigate(Route.Settings) }) { Icon(Icons.Outlined.Settings, stringResource(R.string.tab_settings)) }
        },
    ) { padding ->
        LoadedBody(loader, main, "${Hosts.web}/settings/profile", Modifier.underBars(padding), onRefresh = { readme?.load(true) }) { profile ->
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val head: @Composable () -> Unit = {
                    RecapCard { main.navigate(PeopleFeature.screen("recap")) }
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { ProfileHeader(profile, main) { StatusButton(profile, loader) } }
                    FailedChanges("profile:", Modifier.padding(horizontal = 16.dp))
                }
                val graph: @Composable () -> Unit = {
                    if (options.showContributions) ContributionSection(null, main) { graph ->
                        Column {
                            SectionHeader(stringResource(R.string.people_contributions_title))
                            Box(Modifier.padding(horizontal = 20.dp)) { graph() }
                        }
                    }
                }
                if (maxWidth >= 600.dp) {
                    Row(Modifier.fillMaxSize()) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(listEnd())) {
                            head()
                            graph()
                            if (readme != null) ReadmeSection(profile.login, readme)
                            OrganizationSection(profile, own = true, main)
                        }
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(listEnd())) {
                            Yours(profile, main)
                            MoreRows(main)
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(listEnd())) {
                        head()
                        Yours(profile, main)
                        if (readme != null) ReadmeSection(profile.login, readme)
                        OrganizationSection(profile, own = true, main)
                        graph()
                        MoreRows(main)
                    }
                }
            }
        }
    }
}

@Composable
private fun Yours(me: Profile, main: MainViewModel) {
    SectionHeader(stringResource(R.string.people_yours))
    GroupCard {
        LinkRow(
            stringResource(R.string.people_your_repositories), RepoIcons.Repo,
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(compactCount(me.repositoryCount), style = MaterialTheme.typography.labelLarge)
                    IconButton(onClick = { main.navigate(Route.Screen("repos", listOf("new"))) }) {
                        Icon(Icons.Outlined.Add, stringResource(R.string.people_new_repository))
                    }
                }
            },
        ) { main.navigate(PeopleFeature.screen("repos")) }
        LinkRow(stringResource(R.string.people_starred), RepoIcons.Star, me.starredCount) { main.navigate(PeopleFeature.screen("starred")) }
        LinkRow(stringResource(R.string.people_gists), RepoIcons.Code, me.gistCount) { main.navigate(PeopleFeature.screen("gists")) }
        LinkRow(stringResource(R.string.people_discussions), TentakoIcons.Discussion) { main.navigate(PeopleFeature.screen("discussions")) }
        LinkRow(stringResource(R.string.people_projects), io.github.professorengineergit.tentako.features.issues.IssueIcons.Project) { main.navigate(Route.Screen("repos", listOf("projects"))) }
        LinkRow(stringResource(R.string.more_offline), RepoIcons.Download) { main.navigate(MoreFeature.screen("offline")) }
    }
}

@Composable
private fun MoreRows(main: MainViewModel) {
    SectionHeader(stringResource(R.string.people_more))
    GroupCard {
        if (LocalSettings.current.copilot) {
            LinkRow(stringResource(R.string.copilot_chat), TentakoIcons.SavedReply, web = true) { main.webLink = CopilotFeature.CHAT }
            // PRs from the coding agent that involve you
            LinkRow(stringResource(R.string.copilot_work), TentakoIcons.PullRequest) {
                main.navigate(Route.Screen("repos", listOf("search", "issues", "is:pr is:open author:app/copilot-swe-agent involves:@me")))
            }
        }
        LinkRow(stringResource(R.string.more_invitations), Icons.Outlined.Email) { main.navigate(MoreFeature.screen("invitations")) }
        LinkRow(stringResource(R.string.more_blocked), Icons.Outlined.Lock) { main.navigate(MoreFeature.screen("blocked")) }
        // the app's own settings are behind the gear above
        LinkRow(stringResource(R.string.people_markdown_settings), TentakoIcons.Palette) { main.navigate(PeopleFeature.screen("settings")) }
        LinkRow(stringResource(R.string.people_github_settings), Icons.Outlined.Settings, web = true) { main.webLink = "${Hosts.web}/settings/profile" }
    }
}
