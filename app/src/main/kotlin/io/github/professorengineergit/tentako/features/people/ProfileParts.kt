package io.github.professorengineergit.tentako.features.people

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.timeText

/** Avatar, names, pronouns, status and bio: the top of a profile. */
@Composable
fun ProfileHeader(p: Profile, main: MainViewModel, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(p.login, p.avatarUrl, 72.dp, square = p.isOrganization)
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text(p.name ?: p.login, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                val second = listOfNotNull(p.login.takeIf { p.name != null }, p.pronouns).joinToString(" · ")
                if (second.isNotEmpty()) Text(second, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        p.status?.let { StatusPill(it) }
        p.bio?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        Facts(p, main)
        if (!p.isOrganization) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Person, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                CountLink(pluralStringResource(R.plurals.people_followers, p.followers, p.followers)) {
                    main.navigate(PeopleFeature.screen("followers", p.login))
                }
                Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant)
                CountLink(pluralStringResource(R.plurals.people_following_count, p.following, p.following)) {
                    main.navigate(PeopleFeature.screen("following", p.login))
                }
            }
        }
    }
}

@Composable
private fun CountLink(text: String, onClick: () -> Unit) {
    Text(
        text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp),
    )
}

@Composable
fun StatusPill(status: UserStatus) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(50)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(status.emoji?.let { io.github.professorengineergit.tentako.features.people.markdown.Emoji.replace(it) } ?: "💭")
            Text(
                listOfNotNull(status.message?.takeIf { it.isNotBlank() }, if (status.busy) stringResource(R.string.people_busy) else null).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Facts(p: Profile, main: MainViewModel) {
    val facts = buildList<Triple<ImageVector, String, String?>> {
        p.company?.let { c ->
            val org = c.removePrefix("@").takeIf { c.startsWith("@") && PeopleRoutes.isLogin(it) }
            add(Triple(Icons.Outlined.Home, c, org?.let { "https://github.com/$it" }))
        }
        p.location?.let { add(Triple(Icons.Outlined.LocationOn, it, null)) }
        p.websiteUrl?.let { add(Triple(TentakoIcons.OpenInNew, it.removePrefix("https://").removePrefix("http://"), if (it.contains("://")) it else "https://$it")) }
        p.twitter?.let { add(Triple(Icons.Outlined.Person, "@$it", "https://x.com/$it")) }
        p.email?.let { add(Triple(Icons.Outlined.Email, it, null)) }
    }
    if (facts.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        facts.forEach { (icon, text, link) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = if (link != null) Modifier.clickable(role = Role.Button) { main.openLink(link) } else Modifier,
            ) {
                Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (link != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp).widthIn(max = 260.dp),
                )
            }
        }
    }
}

/** Pinned repositories and gists as cards. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PinnedCards(items: List<PinnedItem>, main: MainViewModel) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            OutlinedCard(onClick = { main.openLink(item.url) }, modifier = Modifier.widthIn(min = 150.dp, max = 340.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.isGist) Text(stringResource(R.string.people_gist_badge), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (item.isGist) Spacer(Modifier.width(6.dp))
                        Text(item.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    item.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    RepoMeta(item.language, item.languageColor, item.stars, null)
                }
            }
        }
    }
}

@Composable
fun RepoMeta(language: String?, color: String?, stars: Int, forks: Int?, updatedAt: Long? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (language != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LanguageDot(color)
                Text(language, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 4.dp))
            }
        }
        if (stars > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Star, stringResource(R.string.people_stars), Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(compact(stars), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 2.dp))
            }
        }
        if (forks != null && forks > 0) Text("⑂ ${compact(forks)}", style = MaterialTheme.typography.labelMedium)
        if (updatedAt != null) Text(timeText(updatedAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

fun compact(n: Int): String = when {
    n >= 1_000_000 -> "%.1fm".format(java.util.Locale.ROOT, n / 1_000_000.0)
    n >= 10_000 -> "${n / 1000}k"
    n >= 1000 -> "%.1fk".format(java.util.Locale.ROOT, n / 1000.0)
    else -> n.toString()
}

/** A repository in a list: name, description, language, stars. Opens the repository. */
@Composable
fun RepoRow(repo: RepoSummary, main: MainViewModel) {
    Row(
        Modifier.fillMaxWidth().clickable { main.openLink(repo.url) }
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    repo.fullName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                when {
                    repo.isPrivate -> Badge(stringResource(R.string.people_private))
                    repo.isArchived -> Badge(stringResource(R.string.people_archived))
                    repo.isFork -> Badge(stringResource(R.string.people_fork))
                }
            }
            repo.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            RepoMeta(repo.language, repo.languageColor, repo.stars, repo.forks, repo.updatedAt)
        }
    }
}

@Composable
fun Badge(text: String) {
    Surface(
        shape = CircleShape, color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline), modifier = Modifier.padding(start = 8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp))
    }
}

/** A person or organisation in a list. */
@Composable
fun AccountRow(account: AccountRef, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(account.login, account.avatarUrl, 40.dp)
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(account.name ?: account.login, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (account.name != null) Text(account.login, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            account.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}
