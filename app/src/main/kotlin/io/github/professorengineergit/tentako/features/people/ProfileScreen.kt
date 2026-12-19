package io.github.professorengineergit.tentako.features.people

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.TentakoIcons

/** user or org, decided by GitHub's answer */
@Composable
fun ProfileScreen(login: String, main: MainViewModel) {
    val loader = rememberLoader("profile:${login.lowercase()}") { PeopleApi.profile(login, it) }
    val state by loader.state.collectAsStateWithLifecycle()
    val profile = state.loaded?.value
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val webUrl = profile?.url ?: "https://github.com/$login"
    ScreenScaffold(
        login, main,
        actions = {
            IconButton(onClick = { main.webLink = webUrl }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }
            IconButton(onClick = {
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, webUrl), null))
            }) { Icon(Icons.Filled.Share, stringResource(R.string.share)) }
            if (profile != null && !profile.isOrganization) {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.people_achievements)) }, onClick = {
                            menu = false; main.webLink = "https://github.com/${profile.login}?tab=achievements"
                        })
                        if (!profile.isViewer) {
                            // blocking needs admin scopes via the API, so it's web only
                            DropdownMenuItem(text = { Text(stringResource(R.string.people_block_on_web)) }, onClick = {
                                menu = false; main.webLink = "https://github.com/settings/blocked_users"
                            })
                        }
                    }
                }
            }
        },
    ) { padding ->
        LoadedBody(loader, main, webUrl, Modifier.padding(padding)) { p -> ProfileBody(p, loader, main) }
    }
}

@Composable
private fun ProfileBody(p: Profile, loader: Loader<Profile>, main: MainViewModel) {
    val options by PeopleSettings.state.collectAsStateWithLifecycle()
    val readme = if (!p.isOrganization && options.showProfileReadme) {
        rememberLoader("readme:${p.login.lowercase()}") { Loaded(PeopleApi.readme(p.login, it), System.currentTimeMillis(), null) }
    } else null
    val readmeState = readme?.state?.collectAsStateWithLifecycle()?.value
    OnSent("follow:${p.login}") { loader.load(true) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Column(
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp).then(if (wide) Modifier.widthIn(max = 840.dp) else Modifier),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ProfileHeader(p, main)
                    if (!p.isOrganization && !p.isViewer && (p.viewerCanFollow || p.viewerIsFollowing || PeopleApi.demo)) FollowButton(p, loader)
                    FailedChanges("follow:${p.login}")
                    if (p.organizations.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(p.organizations, key = { it.login }) { org ->
                                Box(Modifier.clickable { main.navigate(PeopleFeature.screen("org", org.login)) }) {
                                    Avatar(org.login, org.avatarUrl, 36.dp, square = true)
                                }
                            }
                        }
                    }
                }
            }
            val text = readmeState?.loaded?.value
            if (text != null) {
                item { SectionHeader("${p.login} / README.md") }
                item {
                    Box(Modifier.padding(horizontal = 20.dp)) { MarkdownText(text, repository = "${p.login}/${p.login}") }
                }
            }
            if (p.pinned.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.people_pinned)) }
                item { Box(Modifier.padding(horizontal = 20.dp)) { PinnedCards(p.pinned, main) } }
            }
            if (!p.isOrganization && options.showContributions) {
                item { SectionHeader(stringResource(R.string.people_contributions_title)) }
                item { ContributionSection(p.login, Modifier.padding(horizontal = 20.dp)) }
            }
            if (p.popular.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.people_popular)) }
                items(p.popular, key = { "popular:" + it.fullName }) { repo ->
                    RepoRow(repo, main)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            item {
                Column(Modifier.padding(bottom = 24.dp)) {
                    SectionHeader(stringResource(R.string.people_more))
                    Link(stringResource(R.string.people_repositories_count, p.repositoryCount), TentakoIcons.Storage) {
                        main.navigate(PeopleFeature.screen("repos", p.login))
                    }
                    if (p.isOrganization) {
                        Link(stringResource(R.string.people_people), Icons.Outlined.Person) { main.navigate(PeopleFeature.screen("members", p.login)) }
                        Link(stringResource(R.string.people_teams), Icons.Outlined.Home, web = true) { main.webLink = "https://github.com/orgs/${p.login}/teams" }
                    } else {
                        Link(stringResource(R.string.people_starred), Icons.Outlined.Star) { main.navigate(PeopleFeature.screen("starred", p.login)) }
                        Link(stringResource(R.string.people_gists), TentakoIcons.Attach) { main.navigate(PeopleFeature.screen("gists", p.login)) }
                        Link(stringResource(R.string.people_organisations), Icons.Outlined.Home) { main.navigate(PeopleFeature.screen("orgs", p.login)) }
                        Link(stringResource(R.string.people_achievements), TentakoIcons.Release, web = true) {
                            main.webLink = "https://github.com/${p.login}?tab=achievements"
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Link(text: String, icon: ImageVector, web: Boolean = false, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(text) },
        leadingContent = { Icon(icon, null) },
        trailingContent = if (web) ({ Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }) else null,
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** optimistic; the change sits in the outbox for the undo window */
@Composable
private fun FollowButton(p: Profile, loader: Loader<Profile>) {
    val pending = pendingWith("follow:${p.login}").lastOrNull { it.error == null }
    val following = pending?.let { it.method == "PUT" } ?: p.viewerIsFollowing
    fun toggle() {
        val next = !following
        if (PeopleApi.demo) loader.edit { it.copy(viewerIsFollowing = next, followers = it.followers + if (next) 1 else -1) }
        PeopleWrites.send(
            if (next) "PUT" else "DELETE", "/user/following/${p.login}", null, "follow:${p.login}",
            if (next) R.string.people_snack_following else R.string.people_snack_unfollowed,
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (following) OutlinedButton(onClick = ::toggle, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.people_unfollow)) }
        else Button(onClick = ::toggle, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.people_follow)) }
    }
}
