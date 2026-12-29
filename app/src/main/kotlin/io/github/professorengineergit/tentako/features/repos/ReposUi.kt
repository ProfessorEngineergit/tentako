package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.ui.KeepTop
import io.github.professorengineergit.tentako.ui.oneLine
import io.github.professorengineergit.tentako.ui.Initial
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material3.LocalContentColor
import io.github.professorengineergit.tentako.ui.rememberFeel
import io.github.professorengineergit.tentako.ui.Moments
import io.github.professorengineergit.tentako.ui.timeText
import io.github.professorengineergit.tentako.features.people.ownName
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.ui.listEnd
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.Icons
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.ui.TentakoLoader
import io.github.professorengineergit.tentako.ui.RefreshBox
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.ui.KeepFresh
import io.github.professorengineergit.tentako.data.ImageMode
import io.github.professorengineergit.tentako.data.RowDensity
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.grouped
import java.util.Locale

/** readable width on tablets/landscape, full width on phones */
val ReadableWidth: Dp = 840.dp

/** loading, saved copy + banner, or empty state with Try again */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> Loadable(
    model: LoadModel<T>,
    modifier: Modifier = Modifier,
    onWeb: (() -> Unit)? = null,
    scopes: Set<String> = setOf(Freshness.ANY),
    onRefresh: () -> Unit = { model.load(true) },
    content: @Composable (T) -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val loaded = state.loaded
    KeepFresh(model, scopes)
    RefreshBox(isRefreshing = state.loading && loaded != null, onRefresh = onRefresh, modifier = modifier.fillMaxSize()) {
        when {
            loaded == null && state.problem != null -> ProblemState(state.problem!!, onWeb) { model.load(true) }
            loaded == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
            else -> Column(Modifier.fillMaxSize()) {
                StaleBanner(loaded.stale, loaded.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                state.problem?.let { ProblemLine(it) { model.load(true) } }
                content(loaded.value)
            }
        }
    }
}

@Composable
fun KeepFresh(model: LoadModel<*>, scopes: Set<String> = setOf(Freshness.ANY)) {
    val state by model.state.collectAsStateWithLifecycle()
    KeepFresh(state.loaded?.fetchedAt, failed = state.loaded == null && state.problem != null, busy = state.loading, scopes = scopes) { model.revalidate(it) }
}

/** another [content] starts at the top, the same one is where it was when one comes back to it */
@Composable
fun rememberListStateOf(vararg content: Any?): LazyListState = rememberSaveable(*content, saver = LazyListState.Saver) { LazyListState() }

/** [header] scrolls with the list; next page loads when the end comes into view */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> PagedList(
    model: PagedModel<T>,
    empty: String,
    modifier: Modifier = Modifier,
    key: ((T) -> Any)? = null,
    listState: LazyListState = rememberListStateOf(model),
    onWeb: (() -> Unit)? = null,
    header: LazyListScope.() -> Unit = {},
    scopes: Set<String> = setOf(Freshness.ANY),
    /** a problem that has a better explanation here */
    explain: (Problem) -> Problem = { it },
    /** what the list is made of, for when there is none */
    icon: ImageVector = RepoIcons.Repo,
    /** room under the last row, more where a button floats */
    bottom: Dp = 24.dp,
    /** false for what is on its way out */
    visible: (T) -> Boolean = { true },
    row: @Composable (T) -> Unit,
) {
    // before the first answer arrives
    remember(model) { model.also { if (key != null) it.key = key } }
    val state by model.state.collectAsStateWithLifecycle()
    // loaded ahead by someone who had no key
    val shown = remember(state.items) { if (key == null) state.items else state.items.distinctBy(key) }.filter(visible)
    KeepFresh(state.fetchedAt, failed = !state.loadedOnce && state.problem != null, busy = state.loading, scopes = scopes) { model.revalidate(it) }
    KeepTop(listState, shown)
    val nearEnd by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, state.items.size, state.end) { if (nearEnd && state.loadedOnce && !state.end) model.more() }
    RefreshBox(isRefreshing = state.loading && state.loadedOnce && state.items.isNotEmpty(), onRefresh = { model.refresh() }, modifier = modifier.fillMaxSize()) {
        when {
            !state.loadedOnce && state.problem != null -> ProblemState(explain(state.problem!!), onWeb) { model.retry() }
            !state.loadedOnce -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
            else -> LazyColumn(
                Modifier.fillMaxSize(), state = listState, horizontalAlignment = Alignment.CenterHorizontally,
                // the last rows must get above the keyboard
                contentPadding = listEnd(bottom + WindowInsets.ime.exclude(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()),
            ) {
                // an empty row on top would count as scrolled past
                if (state.stale != null) item { StaleBanner(state.stale, state.fetchedAt, Modifier.widthIn(max = ReadableWidth).padding(horizontal = 16.dp, vertical = 4.dp)) }
                if (state.problem != null && state.refreshFailed) item { ProblemLine(state.problem!!) { model.retry() } }
                header()
                if (shown.isEmpty() && state.end) {
                    item { Box(Modifier.fillMaxWidth().padding(top = 32.dp)) { EmptyState(icon, empty) } }
                }
                items(shown.size, key = key?.let { k -> { i: Int -> k(shown[i]) } }) { index ->
                    Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().grouped(index, shown.size)) {
                        row(shown[index])
                    }
                }
                item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        when {
                            state.problem != null && !state.refreshFailed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(state.problem!!.short().message(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = { model.retry() }) { Text(stringResource(R.string.retry)) }
                            }
                            !state.end && state.problem == null -> LoadingIndicator(Modifier.size(32.dp))
                        }
                    }
                }
            }
        }
        if (state.loadedOnce) ToTop(listState, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current + bottom - 24.dp))
    }
}

@Composable
fun Modifier.rowPadding(): Modifier {
    val compact = LocalSettings.current.density == RowDensity.COMPACT
    return padding(horizontal = 20.dp, vertical = if (compact) 8.dp else 12.dp)
}

/** follows the image setting */
@Composable
fun imagesAllowed(): Boolean {
    val network by AppGraph.connectivity.state.collectAsStateWithLifecycle()
    return when (LocalSettings.current.images) {
        ImageMode.ALWAYS -> true
        ImageMode.UNMETERED -> network.unmetered
        ImageMode.NEVER -> false
    }
}

/** initial when images are off */
/** few sizes, so lists and headers share the downloaded picture */
fun avatarUrl(login: String, url: String?, pixels: Int): String {
    val size = listOf(64, 128, 256).firstOrNull { it >= pixels } ?: 460
    return when {
        url == null -> "${Hosts.web}/${login.substringBefore('/').substringBefore('[')}.png?size=$size"
        // others may not know the parameter
        !url.startsWith("https://avatars.githubusercontent.com/") || "?s=" in url || "&s=" in url -> url
        else -> url + (if ('?' in url) "&" else "?") + "s=$size"
    }
}

@Composable
fun Avatar(login: String, url: String?, size: Dp = 32.dp, square: Boolean = false, profile: Boolean = false) {
    val shape = if (square) RoundedCornerShape(size / 4) else CircleShape
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    val source = remember(login, url, pixels) { avatarUrl(login, url, pixels) }
    Box(Modifier.size(size).clip(shape).profileTap(login, profile).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        Initial(login, size)
        if (imagesAllowed() && !AppGraph.session.demo) AsyncImage(model = source, contentDescription = null, modifier = Modifier.size(size))
    }
}

// bots live under /apps
fun profileUrl(login: String): String =
    if (login.endsWith("[bot]")) "${Hosts.web}/apps/${login.removeSuffix("[bot]")}" else "${Hosts.web}/$login"

/** a tap opens the profile, a long press [onMention] */
@Composable
fun Modifier.profileTap(login: String, enabled: Boolean, onMention: ((String) -> Unit)? = null): Modifier {
    if (!enabled || login.isBlank() || '/' in login) return this
    val links = androidx.compose.ui.platform.LocalUriHandler.current
    val label = androidx.compose.ui.res.stringResource(io.github.professorengineergit.tentako.R.string.open_profile, login)
    val open = { links.openUri(profileUrl(login)) }
    val tap = if (onMention == null) Modifier.clickable(onClickLabel = label, onClick = open)
    else Modifier.combinedClickable(
        onClickLabel = label, onClick = open, onLongClick = { onMention(login) },
        onLongClickLabel = androidx.compose.ui.res.stringResource(io.github.professorengineergit.tentako.R.string.mention_person, shownLogin(login)),
    )
    return this.then(tap)
        .semantics { contentDescription = label }
}

@Composable
fun Stat(icon: ImageVector, text: String, description: String? = null, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, description, Modifier.size(14.dp), tint = tint)
        Text(text, maxLines = 1, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 3.dp))
    }
}

@Composable
fun LanguageDot(language: String, size: Dp = 10.dp) {
    Box(Modifier.size(size).background(Languages.color(language), CircleShape))
}

/** touch and hold offers the same in every list. on the page of [owner] name and picture are not said again */
@Composable
fun RepoRow(
    repo: RepoSummary, pinned: Boolean = false, owner: String? = null, onForget: (() -> Unit)? = null,
    /** one place up (-1) or down (1), only what is possible here */
    moves: Map<Int, () -> Unit> = emptyMap(),
    /** the star lists it is in, where that is worth a mark */
    inLists: List<String> = emptyList(), onClick: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var lists by rememberSaveable(repo.fullName) { mutableStateOf(false) }
    Box {
        RepoRowContent(repo, pinned, owner, inLists, Modifier.combinedClickable(onLongClick = { menu = true }, onLongClickLabel = stringResource(R.string.repos_row_menu), onClick = onClick))
        // under the name, not under the picture
        Box(Modifier.align(Alignment.BottomStart).padding(start = if (owner == null) 48.dp else 8.dp)) {
            RepoMenu(repo.fullName, menu, onLists = { lists = true }, onForget = onForget, moves = moves) { menu = false }
        }
    }
    if (lists) ListsSheet(repo.fullName) { lists = false }
}

@Composable
private fun RepoMenu(repo: String, open: Boolean, onLists: () -> Unit, onForget: (() -> Unit)?, moves: Map<Int, () -> Unit>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        val pinned = repo in ReposHistory.state.collectAsStateWithLifecycle().value.pinned
        MenuEntry(if (pinned) RepoIcons.PinFilled else RepoIcons.Pin, if (pinned) R.string.repos_unpin else R.string.repos_pin) { onDismiss(); togglePin(repo) }
        moves[-1]?.let { up -> MenuEntry(RepoIcons.Up, R.string.repos_pin_up) { onDismiss(); up() } }
        moves[1]?.let { down -> MenuEntry(RepoIcons.Down, R.string.repos_pin_down) { onDismiss(); down() } }
        // guests have neither stars nor lists
        if (!AppGraph.session.guest) {
            val starred = rememberStarred(repo) == true
            val feel = rememberFeel()
            MenuEntry(if (starred) RepoIcons.StarFilled else RepoIcons.Star, if (starred) R.string.repos_unstar else R.string.repos_star, if (starred) StarColor else null) {
                onDismiss()
                feel.play(if (starred) Moments.unstar else Moments.star)
                ReposActions.star(repo, !starred)
            }
            MenuEntry(RepoIcons.Bookmark, R.string.repos_lists_choose) { onDismiss(); onLists() }
        }
        MenuEntry(Icons.Outlined.Share, R.string.share) { onDismiss(); shareText(context, "${Hosts.web}/$repo") }
        if (onForget != null) MenuEntry(Icons.Outlined.Clear, R.string.repos_recent_remove) { onDismiss(); onForget() }
    }
}

@Composable
private fun MenuEntry(icon: ImageVector, @StringRes text: Int, tint: Color? = null, onClick: () -> Unit) =
    DropdownMenuItem(text = { Text(stringResource(text)) }, leadingIcon = { Icon(icon, null, Modifier.size(20.dp), tint = tint ?: LocalContentColor.current) }, onClick = onClick)

@Composable
private fun RepoRowContent(repo: RepoSummary, pinned: Boolean, owner: String?, inLists: List<String>, modifier: Modifier) {
    val name = ownName(repo.fullName, owner)
    Row(modifier.fillMaxWidth().rowPadding(), verticalAlignment = Alignment.Top) {
        if (name == repo.fullName) {
            Avatar(repo.fullName, repo.ownerAvatar, 28.dp, square = false)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RepoName(name, Modifier.weight(1f, fill = false))
                RepoMarks(repo.isPrivate, repo.archived, repo.isFork)
                if (pinned) Mark(RepoIcons.PinFilled, stringResource(R.string.repos_pinned), MaterialTheme.colorScheme.primary)
                if (inLists.isNotEmpty()) Mark(RepoIcons.Bookmark, stringResource(R.string.repos_in_lists, inLists.joinToString()), MaterialTheme.colorScheme.primary)
            }
            repo.description?.let {
                Text(Emoji.replace(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            FactRow(Modifier.padding(top = 4.dp)) {
                if (repo.stars >= 0) {
                    val starred = rememberStarred(repo.fullName) == true
                    Stat(
                        if (starred) RepoIcons.StarFilled else RepoIcons.Star, compactCount(repo.stars),
                        stringResource(if (starred) R.string.repos_starred_button else R.string.repos_stars),
                        if (starred) StarColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (repo.forks > 0) Stat(RepoIcons.Fork, compactCount(repo.forks), stringResource(R.string.people_fork))
                repo.language?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LanguageDot(it)
                        Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(start = 4.dp))
                    }
                }
                if (repo.updatedAt > 0) Text(timeText(repo.updatedAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun PersonRow(person: Person, detail: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).rowPadding(), verticalAlignment = Alignment.CenterVertically) {
        Avatar(person.login, person.avatar, 36.dp, square = person.isOrganization)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(shownLogin(person.login), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                BotMark(person.login)
            }
            if (detail != null) Text(detail, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Badge(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Surface(shape = CircleShape, color = Color.Transparent, contentColor = color, border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.6f))) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

fun fileSize(context: Context, bytes: Long): String = Formatter.formatShortFileSize(context, bytes)

fun copyText(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13+ shows its own confirmation
    if (android.os.Build.VERSION.SDK_INT < 33) Snacks.show(Snack(R.string.repos_copied))
}

fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** from linguist */
object Languages {
    private val colors = mapOf(
        "Kotlin" to 0xFFA97BFF, "Java" to 0xFFB07219, "JavaScript" to 0xFFF1E05A, "TypeScript" to 0xFF3178C6,
        "Python" to 0xFF3572A5, "Rust" to 0xFFDEA584, "Go" to 0xFF00ADD8, "C" to 0xFF555555, "C++" to 0xFFF34B7D,
        "C#" to 0xFF178600, "Swift" to 0xFFF05138, "Objective-C" to 0xFF438EFF, "Ruby" to 0xFF701516, "PHP" to 0xFF4F5D95,
        "Dart" to 0xFF00B4AB, "Shell" to 0xFF89E051, "HTML" to 0xFFE34C26, "CSS" to 0xFF663399, "SCSS" to 0xFFC6538C,
        "Vue" to 0xFF41B883, "Svelte" to 0xFFFF3E00, "Lua" to 0xFF000080, "Scala" to 0xFFC22D40, "Groovy" to 0xFF4298B8,
        "Haskell" to 0xFF5E5086, "Elixir" to 0xFF6E4A7E, "Erlang" to 0xFFB83998, "Clojure" to 0xFFDB5855, "R" to 0xFF198CE7,
        "Julia" to 0xFFA270BA, "Perl" to 0xFF0298C3, "Zig" to 0xFFEC915C, "Nix" to 0xFF7E7EFF, "Dockerfile" to 0xFF384D54,
        "Makefile" to 0xFF427819, "CMake" to 0xFFDA3434, "Jupyter Notebook" to 0xFFDA5B0B, "TeX" to 0xFF3D6117,
        "Vim Script" to 0xFF199F4B, "PowerShell" to 0xFF012456, "Assembly" to 0xFF6E4C13, "Batchfile" to 0xFFC1F12E,
        "OCaml" to 0xFFEF7A08, "F#" to 0xFFB845FC, "Elm" to 0xFF60B5CC, "Nim" to 0xFFFFC200, "Crystal" to 0xFF000100,
        "MDX" to 0xFFFCB32C, "Astro" to 0xFFFF5A03, "HCL" to 0xFF844FBA, "Solidity" to 0xFFAA6746, "GLSL" to 0xFF5686A5,
    )

    fun color(language: String): Color = colors[language]?.let { Color(it) } ?: run {
        // unknown languages still get a stable colour
        val hue = (language.hashCode() and 0x7FFFFFFF) % 360
        Color.hsv(hue.toFloat(), 0.45f, 0.75f)
    }
}

@Composable
fun PillField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = { SearchSign() },
    trailing: (@Composable () -> Unit)? = null,
    imeAction: androidx.compose.ui.text.input.ImeAction = androidx.compose.ui.text.input.ImeAction.Search,
    onAction: () -> Unit = {},
) = androidx.compose.material3.TextField(
    value, { onValueChange(it.oneLine()) }, singleLine = true, modifier = modifier, shape = CircleShape, placeholder = { Text(placeholder, maxLines = 1) },
    leadingIcon = leading, trailingIcon = trailing, colors = pillColors(),
    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = imeAction),
    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onAny = { onAction() }),
)

/** the same where the cursor has to be somewhere */
@Composable
fun PillField(
    value: androidx.compose.ui.text.input.TextFieldValue,
    onValueChange: (androidx.compose.ui.text.input.TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = { SearchSign() },
    trailing: (@Composable () -> Unit)? = null,
    onAction: () -> Unit = {},
) = androidx.compose.material3.TextField(
    value, { onValueChange(it.copy(text = it.text.oneLine())) }, singleLine = true, modifier = modifier, shape = CircleShape, placeholder = { Text(placeholder, maxLines = 1) },
    leadingIcon = leading, trailingIcon = trailing, colors = pillColors(),
    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onAny = { onAction() }),
)

@Composable
private fun SearchSign() = Icon(androidx.compose.material.icons.Icons.Outlined.Search, null)

@Composable
private fun pillColors() = MaterialTheme.colorScheme.surfaceContainerHigh.let { container ->
    androidx.compose.material3.TextFieldDefaults.colors(
        focusedContainerColor = container, unfocusedContainerColor = container, disabledContainerColor = container,
        focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
        disabledIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
    )
}
