package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.Snack
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import android.content.Intent
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.features.repos.Languages
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.features.repos.Stat
import io.github.professorengineergit.tentako.features.repos.compactCount
import io.github.professorengineergit.tentako.features.repos.rowPadding
import io.github.professorengineergit.tentako.ui.ImageViewer
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.timeText

/** [showLogin]: off where the bar already says it. [extraFollowers]: a follow or unfollow still on its way */
@Composable
fun ProfileHeader(p: Profile, main: MainViewModel, modifier: Modifier = Modifier, showLogin: Boolean = true, extraFollowers: Int = 0, status: @Composable () -> Unit = { p.status?.let { StatusPill(it) } }) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // tap = big picture
            Avatar(
                p.login, p.avatarUrl, 72.dp,
                Modifier.clip(if (p.isOrganization) RoundedCornerShape(12.dp) else CircleShape)
                    .clickable(enabled = p.avatarUrl != null, onClickLabel = stringResource(R.string.people_show_picture), role = Role.Image) {
                        p.avatarUrl?.let { ImageViewer.show(it.substringBefore("?") + "?s=640", p.login) }
                    },
                square = p.isOrganization,
            )
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                FittingName(p.name ?: p.login)
                val sameName = p.name == null || p.name.equals(p.login, ignoreCase = true)
                val second = listOfNotNull(p.login.takeIf { showLogin && !sameName }, p.pronouns).joinToString(" · ")
                if (second.isNotEmpty()) Text(second, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        status()
        p.bio?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        Facts(p, main)
        if (!p.isOrganization) {
            // with large letters the second one goes below, whole
            FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(TentakoIcons.Accounts, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    val followers = (p.followers + extraFollowers).coerceAtLeast(0)
                    CountLink(pluralStringResource(R.plurals.people_followers, followers, compactCount(followers))) {
                        main.navigate(PeopleFeature.screen("followers", p.login))
                    }
                }
                CountLink(pluralStringResource(R.plurals.people_following_count, p.following, compactCount(p.following))) {
                    main.navigate(PeopleFeature.screen("following", p.login))
                }
            }
        }
    }
}

/** user names are often one long word: smaller letters rather than a break in the middle of it */
@Composable
private fun FittingName(name: String) {
    val type = MaterialTheme.typography
    val styles = listOf(type.headlineSmall, type.titleLarge, type.titleMedium).map { it.copy(fontWeight = FontWeight.SemiBold) }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints {
        val width = constraints.maxWidth
        val style = remember(name, width, styles, density) {
            val longest = name.split(' ', '-').maxByOrNull { it.length }.orEmpty()
            styles.firstOrNull { measurer.measure(longest, it, softWrap = false).size.width <= width } ?: styles.last()
        }
        Text(name, style = style, maxLines = 3, overflow = TextOverflow.Ellipsis)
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
fun StatusPill(status: UserStatus, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(18.dp)
    val tap = if (onClick == null) Modifier else Modifier.minimumInteractiveComponentSize().clip(shape).clickable(onClickLabel = stringResource(R.string.people_set_status), role = Role.Button, onClick = onClick)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = shape, modifier = tap) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(status.emoji?.let { Emoji.replace(it) } ?: "💭")
            val text = listOfNotNull(status.message?.takeIf { it.isNotBlank() }, if (status.busy) stringResource(R.string.people_busy) else null).joinToString(" · ")
            if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

private fun writeMail(context: Context, link: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, link.toUri())) }.onFailure { Snacks.show(Snack(R.string.people_no_mail_app)) }
}

internal data class Fact(val icon: ImageVector, val text: String, val link: String?)

/** address without the parts nobody reads */
internal fun shortUrl(url: String): String = url.substringAfter("://").removePrefix("www.").trimEnd('/')

/** website, X and the other accounts can name the same page twice */
internal fun webFacts(p: Profile): List<Fact> {
    val out = ArrayList<Fact>()
    fun add(icon: ImageVector, text: String, link: String) {
        if (out.none { shortUrl(it.link.orEmpty()).equals(shortUrl(link), ignoreCase = true) }) out += Fact(icon, text, link)
    }
    p.websiteUrl?.let { add(RepoIcons.Link, shortUrl(it), if ("://" in it) it else "https://$it") }
    p.twitter?.let { add(RepoIcons.Link, "x.com/$it", "https://x.com/$it") }
    p.social.forEach { s ->
        if (s.provider == "TWITTER" && p.twitter != null) return@forEach
        add(RepoIcons.Link, if ("://" in s.label) shortUrl(s.label) else if (s.provider in plainNames) s.label else shortUrl(s.url), s.url)
    }
    return out
}

// their display names already say where they lead ("@name@server")
private val plainNames = setOf("MASTODON", "BLUESKY")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Facts(p: Profile, main: MainViewModel) {
    val context = LocalContext.current
    val facts = remember(p) {
        buildList {
            p.company?.let { c ->
                val org = c.trim().removePrefix("@").takeIf { c.trim().startsWith("@") && PeopleRoutes.isLogin(it) }
                add(Fact(PeopleIcons.Company, c.trim(), org?.let { "${Hosts.web}/$it" }))
            }
            p.location?.let { add(Fact(Icons.Outlined.LocationOn, it, null)) }
            p.email?.let { add(Fact(Icons.Outlined.Email, it, "mailto:$it")) }
            addAll(webFacts(p))
        }
    }
    if (facts.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        facts.forEach { (icon, text, link) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = (if (link != null) Modifier.clickable(role = Role.Button) { if (link.startsWith("mailto:")) writeMail(context, link) else main.openLink(link) } else Modifier).heightIn(min = 32.dp),
            ) {
                Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (link != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp).widthIn(max = 280.dp),
                )
            }
        }
    }
}

/** all cards equally wide, the two of a row equally high. [owner]: whose profile this is */
@Composable
fun PinnedCards(items: List<PinnedItem>, owner: String, main: MainViewModel, modifier: Modifier = Modifier) {
    val large = LocalDensity.current.fontScale > 1.3f
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 340.dp || large) 1 else 2
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { PinnedCard(it, owner, main, Modifier.weight(1f).fillMaxHeight()) }
                    if (row.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PinnedCard(item: PinnedItem, owner: String, main: MainViewModel, modifier: Modifier) {
    OutlinedCard(onClick = { main.openLink(item.url) }, modifier = modifier) {
        Column(Modifier.padding(12.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (item.isGist) RepoIcons.Code else RepoIcons.Repo, if (item.isGist) stringResource(R.string.people_gist_badge) else null,
                    Modifier.padding(end = 6.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(ownName(item.title, owner), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            item.description?.takeIf { it.isNotBlank() }?.let {
                Text(
                    Emoji.replace(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.weight(1f))
            RepoMeta(item.language, item.languageColor, item.stars, null, repo = item.title.takeUnless { item.isGist })
        }
    }
}

/** the owner in front only where it is not the one whose list this is */
internal fun ownName(fullName: String, owner: String?): String =
    if (owner != null && fullName.substringBefore('/', "").equals(owner, ignoreCase = true)) fullName.substringAfter('/') else fullName

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RepoMeta(language: String?, color: String?, stars: Int, forks: Int?, updatedAt: Long? = null, repo: String? = null) {
    if (language == null && stars <= 0 && (forks ?: 0) <= 0 && updatedAt == null) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        if (stars > 0) {
            val mine = repo != null && io.github.professorengineergit.tentako.features.repos.rememberStarred(repo) == true
            Stat(
                if (mine) RepoIcons.StarFilled else RepoIcons.Star, compactCount(stars), stringResource(if (mine) R.string.repos_starred_button else R.string.people_stars),
                if (mine) io.github.professorengineergit.tentako.features.repos.StarColor else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (forks != null && forks > 0) Stat(RepoIcons.Fork, compactCount(forks), stringResource(R.string.people_fork))
        if (language != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LanguageDot(color, language)
                Text(language, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp), maxLines = 1)
            }
        }
        if (updatedAt != null) Text(timeText(updatedAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** the same row as in every other list */
@Composable
fun RepoRow(repo: RepoSummary, main: MainViewModel, owner: String? = null) {
    val row = remember(repo) {
        io.github.professorengineergit.tentako.features.repos.RepoSummary(
            repo.fullName, repo.description, repo.language, repo.stars, repo.forks, repo.updatedAt ?: 0, repo.isPrivate, repo.isFork, repo.isArchived,
        )
    }
    io.github.professorengineergit.tentako.features.repos.RepoRow(row, owner = owner.orEmpty()) { main.openLink(repo.url) }
}

@Composable
fun Badge(text: String) {
    Surface(
        shape = CircleShape, color = Color.Transparent,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline), modifier = Modifier.padding(start = 8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp), maxLines = 1)
    }
}

/** [square]: organizations, as everywhere on GitHub */
@Composable
fun AccountRow(account: AccountRef, square: Boolean = account.isOrganization, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    // with large letters a button next to it leaves no room for the name
    val below = LocalDensity.current.fontScale > 1.3f
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).rowPadding(), verticalAlignment = Alignment.CenterVertically) {
        Avatar(account.login, account.avatarUrl, 40.dp, square = square)
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(account.name ?: account.login, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (account.name != null && !account.name.equals(account.login, ignoreCase = true)) {
                Text(account.login, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            account.description?.let { Text(Emoji.replace(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (below) trailing?.invoke()
        }
        if (!below) trailing?.invoke()
    }
}

/** a row in a group that opens something. [count] only when GitHub said how many */
@Composable
fun LinkRow(
    text: String, icon: ImageVector, count: Int? = null, web: Boolean = false,
    trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(text) },
        leadingContent = { Icon(icon, null) },
        trailingContent = when {
            trailing != null -> trailing
            web -> ({ Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web), Modifier.size(18.dp)) })
            count != null -> ({ Text(compactCount(count), style = MaterialTheme.typography.labelLarge) })
            else -> null
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
fun LanguageDot(color: String?, language: String, modifier: Modifier = Modifier) {
    val c = remember(color, language) { languageColor(color, language) }
    Box(modifier.size(10.dp).background(c, CircleShape))
}

internal fun languageColor(color: String?, language: String): Color =
    color?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() } ?: Languages.color(language)
