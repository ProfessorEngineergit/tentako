package io.github.professorengineergit.tentako.features.repos

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.ImageMode
import io.github.professorengineergit.tentako.data.RowDensity
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.timeText
import java.util.Locale

/** Content as wide as reads well on tablets and in landscape; full width on phones. */
val ReadableWidth: Dp = 840.dp

/** Shows a [LoadModel]: loading, the saved copy with a banner, or an empty state with Try again. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> Loadable(model: LoadModel<T>, modifier: Modifier = Modifier, onWeb: (() -> Unit)? = null, content: @Composable (T) -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val loaded = state.loaded
    PullToRefreshBox(isRefreshing = state.loading && loaded != null, onRefresh = { model.load(true) }, modifier = modifier.fillMaxSize()) {
        when {
            loaded == null && state.problem != null -> ProblemState(state.problem!!, onWeb) { model.load(true) }
            loaded == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            else -> Column(Modifier.fillMaxSize()) {
                StaleBanner(loaded.stale, loaded.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                content(loaded.value)
            }
        }
    }
}

/**
 * Nothing could be loaded. A refusal (SSO, missing token scope, private) can only be solved on
 * the website, so then the button opens the page there instead of trying again.
 */
@Composable
fun ProblemState(problem: Problem, onWeb: (() -> Unit)? = null, onRetry: () -> Unit) {
    val refused = problem.text == R.string.problem_forbidden || problem.text == R.string.problem_not_found
    if (refused && onWeb != null) {
        EmptyState(TentakoIcons.CloudOff, problem.message(), stringResource(R.string.repos_refused_hint), stringResource(R.string.open_in_web), onWeb)
    } else {
        EmptyState(TentakoIcons.CloudOff, problem.message(), action = stringResource(R.string.retry), onAction = onRetry)
    }
}

/**
 * A paged list with pull to refresh. [header] scrolls with the list. The next page loads when
 * the end comes into view.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> PagedList(
    model: PagedModel<T>,
    empty: String,
    modifier: Modifier = Modifier,
    key: ((T) -> Any)? = null,
    listState: LazyListState = rememberLazyListState(),
    onWeb: (() -> Unit)? = null,
    header: LazyListScope.() -> Unit = {},
    row: @Composable (T) -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val nearEnd by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, state.items.size, state.end) { if (nearEnd && state.loadedOnce && !state.end) model.more() }
    PullToRefreshBox(isRefreshing = state.loading && state.loadedOnce && state.items.isNotEmpty(), onRefresh = { model.refresh() }, modifier = modifier.fillMaxSize()) {
        when {
            !state.loadedOnce && state.problem != null -> ProblemState(state.problem!!, onWeb) { model.retry() }
            !state.loadedOnce -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            else -> LazyColumn(Modifier.fillMaxSize(), state = listState, horizontalAlignment = Alignment.CenterHorizontally) {
                item { StaleBanner(state.stale, state.fetchedAt, Modifier.widthIn(max = ReadableWidth).padding(horizontal = 16.dp, vertical = 4.dp)) }
                header()
                if (state.items.isEmpty() && state.end) {
                    item { Box(Modifier.fillMaxWidth().padding(top = 32.dp)) { EmptyState(TentakoIcons.Done, empty) } }
                }
                items(state.items.size, key = key?.let { k -> { i: Int -> k(state.items[i]) } }) { index ->
                    Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().grouped(index, state.items.size)) {
                        row(state.items[index])
                    }
                }
                item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        when {
                            state.problem != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(state.problem!!.message(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = { model.retry() }) { Text(stringResource(R.string.retry)) }
                            }
                            !state.end -> LoadingIndicator(Modifier.size(32.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Rows like the inbox: padding by density, surface background. */
@Composable
fun Modifier.rowPadding(): Modifier {
    val compact = LocalSettings.current.density == RowDensity.COMPACT
    return padding(horizontal = 20.dp, vertical = if (compact) 8.dp else 12.dp)
}

/** Whether pictures may load now, following the image setting. */
@Composable
fun imagesAllowed(): Boolean {
    val network by AppGraph.connectivity.state.collectAsStateWithLifecycle()
    return when (LocalSettings.current.images) {
        ImageMode.ALWAYS -> true
        ImageMode.UNMETERED -> network.unmetered
        ImageMode.NEVER -> false
    }
}

/** A user's or organisation's picture, or their initial when images are off. */
@Composable
fun Avatar(login: String, url: String?, size: Dp = 32.dp, square: Boolean = false) {
    val shape = if (square) RoundedCornerShape(size / 4) else CircleShape
    val source = url ?: "https://github.com/${login.substringBefore('/').substringBefore('[')}.png?size=${(size.value * 2).toInt()}"
    Box(Modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        Text(login.take(1).uppercase(Locale.ROOT), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (imagesAllowed() && !AppGraph.session.demo) AsyncImage(model = source, contentDescription = null, modifier = Modifier.size(size))
    }
}

/** A small icon and text, e.g. stars or forks. */
@Composable
fun Stat(icon: ImageVector, text: String, description: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, description, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 3.dp))
    }
}

@Composable
fun LanguageDot(language: String, size: Dp = 10.dp) {
    Box(Modifier.size(size).background(Languages.color(language), CircleShape))
}

@Composable
fun RepoRow(repo: RepoSummary, pinned: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = onLongClick, onClick = onClick).rowPadding(), verticalAlignment = Alignment.Top) {
        Avatar(repo.fullName, repo.ownerAvatar, 28.dp, square = false)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    repo.fullName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if (repo.isPrivate) Icon(RepoIcons.Lock, stringResource(R.string.repos_private), Modifier.padding(start = 6.dp).size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                if (repo.archived) Icon(RepoIcons.Archive, stringResource(R.string.repos_archived), Modifier.padding(start = 6.dp).size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                if (pinned) Icon(RepoIcons.PinFilled, stringResource(R.string.repos_pinned), Modifier.padding(start = 6.dp).size(14.dp), tint = MaterialTheme.colorScheme.primary)
            }
            repo.description?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Stat(RepoIcons.Star, compactCount(repo.stars), stringResource(R.string.repos_stars))
                repo.language?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LanguageDot(it)
                        Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
                    }
                }
                if (repo.updatedAt > 0) Text(stringResource(R.string.repos_updated, timeText(repo.updatedAt)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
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
            Text(person.login, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A small rounded label, e.g. "Default" or "Pre-release". */
@Composable
fun Badge(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Surface(shape = CircleShape, color = Color.Transparent, contentColor = color, border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.6f))) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

/** 1234 → "1.2k", like github.com. */
fun compactCount(n: Int): String = when {
    n < 1000 -> n.toString()
    n < 10_000 -> String.format(Locale.ROOT, "%.1fk", n / 1000.0).replace(".0k", "k")
    n < 1_000_000 -> "${n / 1000}k"
    else -> String.format(Locale.ROOT, "%.1fm", n / 1_000_000.0).replace(".0m", "m")
}

fun fileSize(context: Context, bytes: Long): String = Formatter.formatShortFileSize(context, bytes)

fun copyText(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13 and later show their own confirmation.
    if (android.os.Build.VERSION.SDK_INT < 33) Snacks.show(Snack(R.string.repos_copied))
}

fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** A 403 that is about SSO or a token's scope, which only the website can fix. */
fun Throwable.needsWeb(): Boolean = this is GitHubException && code == 403 &&
    (message.orEmpty().contains("SAML", ignoreCase = true) || message.orEmpty().contains("scope", ignoreCase = true) || message.orEmpty().contains("Resource not accessible", ignoreCase = true))

/** GitHub's colours for common languages (from linguist), so lists look like github.com. */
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
        // Unknown languages still get a stable colour of their own.
        val hue = (language.hashCode() and 0x7FFFFFFF) % 360
        Color.hsv(hue.toFloat(), 0.45f, 0.75f)
    }
}

/** A pill-shaped search or find field in the style of Material 3 search bars. */
@Composable
fun PillField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Search, null) },
    trailing: (@Composable () -> Unit)? = null,
    imeAction: androidx.compose.ui.text.input.ImeAction = androidx.compose.ui.text.input.ImeAction.Search,
    onAction: () -> Unit = {},
) {
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    androidx.compose.material3.TextField(
        value, onValueChange, singleLine = true, modifier = modifier,
        shape = androidx.compose.foundation.shape.CircleShape,
        placeholder = { androidx.compose.material3.Text(placeholder, maxLines = 1) },
        leadingIcon = leading, trailingIcon = trailing,
        colors = androidx.compose.material3.TextFieldDefaults.colors(
            focusedContainerColor = container, unfocusedContainerColor = container, disabledContainerColor = container,
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            disabledIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
        ),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = imeAction),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onAny = { onAction() }),
    )
}
