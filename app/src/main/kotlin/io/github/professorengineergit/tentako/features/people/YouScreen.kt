package io.github.professorengineergit.tentako.features.people

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.GroupCard
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.TentakoIcons

/** The "You" tab: your profile at a glance and the ways into your own things. */
@Composable
fun YouScreen(main: MainViewModel) {
    val loader = rememberLoader("me") { PeopleApi.me(it) }
    val state by loader.state.collectAsStateWithLifecycle()
    val options by PeopleSettings.state.collectAsStateWithLifecycle()
    val me = state.loaded?.value
    OnSent("profile:") { loader.load(true) }
    ScreenScaffold(
        stringResource(R.string.tab_you), main,
        actions = {
            if (me != null) {
                IconButton(onClick = { main.navigate(PeopleFeature.screen("edit")) }) { Icon(Icons.Outlined.Edit, stringResource(R.string.people_edit_profile)) }
            }
            if (!AppGraph.session.demo) {
                IconButton(onClick = { main.accountSheet = true }) { Icon(TentakoIcons.Accounts, stringResource(R.string.accounts_title)) }
            }
            IconButton(onClick = { main.navigate(Route.Settings) }) { Icon(Icons.Outlined.Settings, stringResource(R.string.tab_settings)) }
        },
    ) { padding ->
        LoadedBody(loader, main, "https://github.com/settings/profile", Modifier.padding(padding)) { profile ->
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= 600.dp
                val head: @Composable () -> Unit = {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        ProfileHeader(profile, main)
                        FilledTonalButton(onClick = { main.navigate(Route.Screen("repos", listOf("new"))) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.people_new_repository))
                        }
                        if (options.showContributions) ContributionSection(null)
                    }
                }
                val rows: @Composable () -> Unit = { QuickRows(profile, main) }
                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { head() }
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { rows() }
                    }
                } else {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        head()
                        rows()
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickRows(me: Profile, main: MainViewModel) {
    Column {
        SectionHeader(stringResource(R.string.people_yours))
        GroupCard {
        QuickRow(R.string.people_your_repositories, TentakoIcons.Storage) { main.navigate(PeopleFeature.screen("repos")) }
        QuickRow(R.string.people_starred, Icons.Outlined.Star) { main.navigate(PeopleFeature.screen("starred")) }
        QuickRow(R.string.people_gists, TentakoIcons.Attach) { main.navigate(PeopleFeature.screen("gists")) }
        QuickRow(R.string.people_organisations, Icons.Outlined.Home) { main.navigate(PeopleFeature.screen("orgs")) }
        QuickRow(R.string.people_discussions, TentakoIcons.Discussion) { main.navigate(PeopleFeature.screen("discussions")) }
        QuickRow(R.string.people_projects, Icons.AutoMirrored.Outlined.List) { main.navigate(Route.Screen("repos", listOf("projects"))) }
        if (LocalSettings.current.copilot) {
            QuickRow(R.string.copilot_chat, TentakoIcons.Discussion, web = true) { main.webLink = io.github.professorengineergit.tentako.features.copilot.CopilotFeature.CHAT }
            // What the coding agent is working on for you: its pull requests you are involved in.
            QuickRow(R.string.copilot_work, TentakoIcons.PullRequest) {
                main.navigate(Route.Screen("repos", listOf("search", "issues", "is:pr is:open author:app/copilot-swe-agent involves:@me")))
            }
        }
        }
        SectionHeader(stringResource(R.string.tab_settings))
        GroupCard {
        QuickRow(R.string.people_app_settings, Icons.Outlined.Settings) { main.navigate(Route.Settings) }
        QuickRow(R.string.people_markdown_settings, TentakoIcons.Palette) { main.navigate(PeopleFeature.screen("settings")) }
        QuickRow(R.string.people_github_settings, TentakoIcons.OpenInNew, web = true) { main.webLink = "https://github.com/settings/profile" }
        }
    }
}

@Composable
private fun QuickRow(@StringRes title: Int, icon: ImageVector, web: Boolean = false, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        leadingContent = { Icon(icon, null) },
        trailingContent = if (web) ({ Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web), Modifier.size(18.dp)) }) else null,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}
