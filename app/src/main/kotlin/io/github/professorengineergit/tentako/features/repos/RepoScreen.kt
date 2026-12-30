package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.features.people.PinnedDiscussions
import io.github.professorengineergit.tentako.features.issues.IssuesFeature
import io.github.professorengineergit.tentako.ui.fadingEdges
import io.github.professorengineergit.tentako.features.translate.translatedTitle
import androidx.compose.ui.platform.LocalWindowInfo
import io.github.professorengineergit.tentako.ui.TentakoLoader
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LeadingIconTab
import androidx.compose.material3.SecondaryScrollableTabRow
import io.github.professorengineergit.tentako.ui.oneLine
import io.github.professorengineergit.tentako.features.people.PeopleDemo
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Search
import io.github.professorengineergit.tentako.ui.PageButtons
import io.github.professorengineergit.tentako.ui.problem
import kotlinx.coroutines.CancellationException
import io.github.professorengineergit.tentako.ui.Moments
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.alpha
import io.github.professorengineergit.tentako.features.more.MoreFeature
import io.github.professorengineergit.tentako.features.more.OfflineChip
import io.github.professorengineergit.tentako.ui.ForkStep
import io.github.professorengineergit.tentako.ui.ForkScene
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import io.github.professorengineergit.tentako.background.ReleaseWatch
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.ui.PopIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.timeWithin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.burstWhenOn
import io.github.professorengineergit.tentako.ui.particleBurst
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.ui.GroupCard
import io.github.professorengineergit.tentako.ui.ProvideAnchors
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownFile
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.isDark

private fun <T> now(value: T) = Loaded(value, System.currentTimeMillis(), null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoScreen(repo: String, main: MainViewModel) {
    val model: LoadModel<Repo> = viewModel(key = RepoModels.repoKey(repo)) { RepoModels.repo(repo) }
    val state by model.state.collectAsStateWithLifecycle()
    val loaded = state.loaded?.value
    val context = LocalContext.current
    val history by ReposHistory.state.collectAsStateWithLifecycle()
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Snacks.show(Snack(R.string.permission_denied))
    }
    var menu by remember { mutableStateOf(false) }
    var watchSheet by rememberSaveable { mutableStateOf(false) }
    var forkDialog by rememberSaveable { mutableStateOf(false) }
    var pulls by remember { mutableIntStateOf(0) }
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    val guest = session == Session.Kind.GUEST
    // whoever is here for the app wants to follow and report, not to fork
    val simple = LocalSettings.current.simple || guest
    val following by Apps.followed().collectAsStateWithLifecycle()
    val follow = rememberFollow()
    val star: LoadModel<Boolean> = viewModel(key = "repos:star:$repo:$guest") { LoadModel(autoLoad = !guest) { now(ReposSource.isStarred(repo)) } }
    val watch: LoadModel<WatchState> = viewModel(key = "repos:watch:$repo:$guest") { LoadModel(autoLoad = !guest) { now(ReposSource.watchState(repo)) } }
    // the rest of the page starts now too, not after the first answer
    viewModel(key = RepoModels.countsKey(repo)) { RepoModels.counts(repo) }
    viewModel(key = RepoModels.readmeKey(repo)) { RepoModels.readme(repo) }
    languagesModel(repo)
    val pending by AppGraph.outbox.state.collectAsStateWithLifecycle()
    val starState by star.state.collectAsStateWithLifecycle()
    val watchState by watch.state.collectAsStateWithLifecycle()
    val sent by Freshness.recent.collectAsStateWithLifecycle()
    val starred = rememberStarred(repo, load = false)
    // what GitHub has, without changes that still wait here
    val counted = ReposActions.shownStar(emptyList(), sent, repo, starState.loaded?.fetchedAt) ?: starState.loaded?.value
    val watching = ReposActions.shownWatch(pending, sent, repo, watchState.loaded?.fetchedAt) ?: watchState.loaded?.value
    val scopes = remember(repo) { setOf(Freshness.repo(repo)) }
    if (!guest) {
        KeepFresh(star, scopes)
        KeepFresh(watch, scopes)
    }
    val scroll = rememberScrollState()
    val headerEnd = with(LocalDensity.current) { 64.dp.roundToPx() }
    // the page itself starts with the name
    val titled by remember(headerEnd) { derivedStateOf { scroll.value > headerEnd } }
    val title = loaded == null || titled

    LaunchedEffect(loaded?.fullName) { loaded?.let(ReposHistory::visited) }
    io.github.professorengineergit.tentako.ui.PrefetchWhenIdle(loaded?.fullName) { owner ->
        val r = loaded ?: return@PrefetchWhenIdle
        if (r.hasIssues) io.github.professorengineergit.tentako.ui.Prefetch.issues(owner, repo)
        io.github.professorengineergit.tentako.ui.Prefetch.repoDepth(owner, repo, r.defaultBranch)
    }

    /** changes need an account */
    fun change(action: () -> Unit) {
        if (guest) Snacks.show(Snack(R.string.repos_needs_account, action = R.string.guest_sign_in) { main.leaveGuest() }) else action()
    }

    ScreenScaffold(
        if (title) repo.substringAfter('/') else "", main, subtitle = if (title) repo.substringBefore('/') else null,
        actions = {
            // GitHub looks into code for signed in people only
            if (!guest) IconButton(onClick = { main.repos(RepoPaths.search(SearchScope.CODE, "repo:$repo ")) }) { Icon(Icons.Outlined.Search, stringResource(R.string.repos_search_code)) }
            val narrow = narrowBar()
            if (!narrow) IconButton(onClick = { shareText(context, "${Hosts.web}/$repo") }) { Icon(Icons.Outlined.Share, stringResource(R.string.share)) }
            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(if (repo in history.pinned) R.string.repos_unpin else R.string.repos_pin)) }, onClick = {
                    menu = false
                    togglePin(repo)
                })
                if (narrow) DropdownMenuItem(text = { Text(stringResource(R.string.share)) }, onClick = {
                    menu = false
                    shareText(context, "${Hosts.web}/$repo")
                })
                DropdownMenuItem(text = { Text(stringResource(R.string.copy_link)) }, onClick = {
                    menu = false
                    copyText(context, "link", "${Hosts.web}/$repo")
                })
                loaded?.defaultBranch?.let { branch ->
                    DropdownMenuItem(text = { Text(stringResource(R.string.repos_download_zip)) }, onClick = {
                        menu = false
                        val name = repo.substringAfter('/') + "-" + branch + ".zip"
                        if (Downloads.enqueue(context, Downloads.repoZip(repo, branch), name)) {
                            Snacks.show(Snack(R.string.repos_snack_downloading, listOf(name)))
                        } else main.webLink = "${Hosts.web}/$repo/archive/refs/heads/$branch.zip"
                    })
                }
                DropdownMenuItem(text = { Text(stringResource(R.string.more_activity)) }, onClick = {
                    menu = false
                    main.navigate(MoreFeature.screen(repo, "activity"))
                })
                if (!guest) DropdownMenuItem(text = { Text(stringResource(R.string.more_deployments)) }, onClick = {
                    menu = false
                    main.navigate(MoreFeature.screen(repo, "deployments"))
                })
                DropdownMenuItem(text = { Text(stringResource(R.string.open_in_web)) }, onClick = {
                    menu = false
                    main.webLink = "${Hosts.web}/$repo"
                })
            }
        },
    ) { padding ->
        // also reloads counts and readme
        Loadable(
            model, Modifier.underBars(padding), onWeb = { main.webLink = "${Hosts.web}/$repo" }, scopes = scopes,
            onRefresh = {
                model.load(true)
                if (!guest) { star.load(true); watch.load(true) }
                pulls++
            },
        ) { r ->
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= 720.dp
                val header: @Composable () -> Unit = {
                    // survives rotation, so a star still waiting here is not taken for a counted one
                    var atLoad by rememberSaveable(repo, model.loadedAt) { mutableStateOf<Boolean?>(null) }
                    if (atLoad == null && counted != null) atLoad = counted
                    RepoHeader(r, shownStars(r.stars, atLoad, starred), starred, main, pulls) { modifier, stacked ->
                        if (simple) {
                            FollowButton(modifier, stacked, repo in following) { follow(repo) }
                            HeaderButton(TentakoIcons.Report, R.string.report_button, R.string.report_title, modifier, stacked) { main.navigate(IssuesFeature.screen(repo, "new")) }
                        }
                        StarButton(modifier, stacked, guest, starred, failed = starState.problem != null, onRetry = { star.load(true) }) { change { ReposActions.star(repo, starred != true) } }
                        if (!simple) WatchButton(modifier, stacked, guest, watching, failed = watchState.problem != null, onRetry = { watch.load(true) }) { change { watchSheet = true } }
                        if (!simple) HeaderButton(RepoIcons.Fork, R.string.repos_button_fork, R.string.repos_fork, modifier, stacked) { change { forkDialog = true } }
                    }
                    if (r.hasDiscussions) PinnedDiscussions(repo, main)
                    Entries(r, main, pulls)
                }
                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        Column(Modifier.weight(0.42f).fillMaxSize().verticalScroll(scroll).padding(bottom = LocalCoveredEnd.current + 24.dp)) { header() }
                        val readmeScroll = rememberScrollState()
                        ProvideAnchors(readmeScroll, Modifier.weight(0.58f)) {
                            Column(Modifier.fillMaxSize().verticalScroll(readmeScroll).padding(end = 8.dp, bottom = LocalCoveredEnd.current + 24.dp)) { Readme(r, main, pulls) }
                            PageButtons(readmeScroll)
                        }
                    }
                } else {
                    ProvideAnchors(scroll) {
                        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = LocalCoveredEnd.current + 24.dp)) {
                            header()
                            Readme(r, main, pulls)
                        }
                        PageButtons(scroll)
                    }
                }
            }
        }
    }

    if (watchSheet) {
        WatchSheet(
            repo, watching, main,
            // nothing to tell guests and samples about
            releases = if (session == Session.Kind.ACCOUNT) repo in ReleaseWatch.state.collectAsStateWithLifecycle().value.repos else null,
            onReleases = {
                val on = ReleaseWatch.toggle(repo)
                if (on && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            },
            onDismiss = { watchSheet = false },
        ) { choice ->
            watchSheet = false
            if (choice != watching) {
                ReposActions.watch(repo, choice)
                if (AppGraph.session.demo) watch.edit { choice }
            }
        }
    }
    if (forkDialog) ForkDialog(repo, main) { forkDialog = false }
}

@Composable
private fun PulledWith(pulls: Int, model: LoadModel<*>) {
    val first = remember { pulls }
    LaunchedEffect(pulls) { if (pulls != first) model.load(true) }
}

val StarColor = androidx.compose.ui.graphics.Color(0xFFE3B341)
private val StarBurst = listOf(androidx.compose.ui.graphics.Color(0xFFF2CC60), StarColor, androidx.compose.ui.graphics.Color(0xFFDB8B3A), androidx.compose.ui.graphics.Color(0xFFE3B341))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RepoHeader(r: Repo, stars: Int, starred: Boolean?, main: MainViewModel, pulls: Int, buttons: @Composable RowScope.(Modifier, stacked: Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(r.owner, r.ownerAvatar, 44.dp, profile = true)
            Column(Modifier.padding(start = 12.dp)) {
                Text(
                    r.owner, style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { main.openLink("${Hosts.web}/${r.owner}") }.padding(vertical = 2.dp),
                )
                Text(r.fullName.substringAfter('/'), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            }
        }
        if (r.isPrivate || r.archived) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (r.isPrivate) Badge(stringResource(R.string.repos_private))
            if (r.archived) Badge(stringResource(R.string.repos_archived))
        }
        r.parent?.let { parent ->
            Text(
                stringResource(R.string.repos_forked_from, parent), style = MaterialTheme.typography.bodySmall, color = colors.primary,
                modifier = Modifier.clickable { main.repos(RepoPaths.repo(parent)) }.padding(vertical = 4.dp),
            )
            if (r.canPush && !r.archived) ForkSync(r, parent)
        }
        r.description?.let { Text(Emoji.replace(translatedTitle(it)), style = MaterialTheme.typography.bodyLarge) }
        r.homepage?.let { site ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { main.openLink(if (site.startsWith("http")) site else "https://$site") }.padding(vertical = 4.dp)) {
                Icon(RepoIcons.Link, null, Modifier.size(16.dp), tint = colors.primary)
                Text(
                    site.removePrefix("https://").removePrefix("http://").removeSuffix("/"), style = MaterialTheme.typography.bodyMedium, color = colors.primary, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        if (r.topics.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                r.topics.forEach { topic ->
                    Text(
                        topic, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
                        modifier = Modifier.clip(CircleShape).background(colors.surfaceContainerHigh)
                            .clickable { main.repos(RepoPaths.search(SearchScope.REPOSITORIES, "topic:$topic")) }.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
        // GitHub shows who starred or watches only to people with write access
        fun list(section: RepoSection) = { main.repos(RepoPaths.section(r.fullName, section)) }
        // in words: the signs stand on the buttons right below, and only there they say what we did
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Count(compactCount(stars), pluralStringResource(R.plurals.repos_n_stars, stars, compactCount(stars)), list(RepoSection.STARGAZERS).takeIf { r.canPush })
            Count(compactCount(r.forks), pluralStringResource(R.plurals.repos_n_forks, r.forks, compactCount(r.forks)), list(RepoSection.FORKS).takeIf { r.forks > 0 })
            Count(compactCount(r.watchers), pluralStringResource(R.plurals.repos_n_watchers, r.watchers, compactCount(r.watchers)), list(RepoSection.WATCHERS).takeIf { r.canPush })
        }
        HeaderButtons(buttons)
        LanguageBar(r.fullName, pulls)
        Contributors(r.fullName, pulls, list(RepoSection.CONTRIBUTORS))
        FactRow {
            r.license?.let { license ->
                val scope = rememberCoroutineScope()
                val context = LocalContext.current
                Box(
                    if (AppGraph.session.demo) Modifier else Modifier.clip(CircleShape).clickable {
                        scope.launch {
                            try {
                                main.repos(RepoPaths.code(r.fullName, CodeKind.BLOB, r.defaultBranch, ReposSource.licensePath(r.fullName)))
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                val why = e.problem(context)
                                Snacks.show(Snack(why.text, listOfNotNull(why.arg)))
                            }
                        }
                    }.padding(vertical = 8.dp),
                ) { Stat(RepoIcons.Law, license) }
            }
            r.pushedAt?.let { Text(stringResource(R.string.repos_pushed, timeWithin(it)), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant) }
            OfflineChip(r.fullName, r.defaultBranch, main)
        }
    }
}

/** "1.284 Sterne", the number stands out. [onClick] opens the list behind it */
@Composable
private fun Count(number: String, text: String, onClick: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val at = text.indexOf(number)
    Text(
        buildAnnotatedString {
            append(text)
            if (at >= 0) addStyle(SpanStyle(color = colors.onSurface, fontWeight = FontWeight.SemiBold), at, at + number.length)
        },
        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1,
        modifier = Modifier.clip(CircleShape).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 10.dp),
    )
}

/** three equal buttons in one row. all put the sign over the label when one label, in any state, needs it */
@Composable
private fun HeaderButtons(buttons: @Composable RowScope.(Modifier, stacked: Boolean) -> Unit) {
    val labels = listOf(
        R.string.repos_button_star, R.string.repos_button_starred, R.string.repos_button_watch,
        R.string.repos_button_watching, R.string.repos_button_ignoring, R.string.repos_button_fork,
        R.string.apps_follow, R.string.apps_following, R.string.report_button,
    ).map { stringResource(it) }
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val gap = 6.dp
    BoxWithConstraints(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
        val density = LocalDensity.current
        val widest = remember(labels, style, density) { with(density) { labels.maxOf { measurer.measure(it, style, maxLines = 1).size.width }.toDp() } }
        val stacked = widest + ButtonSign + ButtonGap + ButtonEdge * 2 + 2.dp > (maxWidth - gap * 2) / 3
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) { buttons(Modifier.weight(1f), stacked) }
    }
}

private val ButtonSign = 18.dp
private val ButtonGap = 4.dp
private val ButtonEdge = 8.dp

@Composable
private fun StarButton(modifier: Modifier, stacked: Boolean, guest: Boolean, starred: Boolean?, failed: Boolean, onRetry: () -> Unit, onClick: () -> Unit) {
    val known = guest || starred != null
    HeaderButton(
        null, if (!known) null else if (starred == true) R.string.repos_button_starred else R.string.repos_button_star,
        if (starred == true) R.string.repos_starred_button else R.string.repos_star,
        // gold dust when a star lands, the icon gives the feeling to it
        modifier.burstWhenOn(starred, StarBurst, haptic = false),
        stacked, on = starred == true, enabled = known || failed, onClick = if (known) onClick else onRetry,
        sign = { PopIcon(starred, RepoIcons.StarFilled, RepoIcons.Star, StarColor, LocalContentColor.current, null, ButtonSign, Moments.starSweep) },
    )
}

@Composable
private fun FollowButton(modifier: Modifier, stacked: Boolean, following: Boolean, onClick: () -> Unit) =
    HeaderButton(TentakoIcons.Apps, if (following) R.string.apps_following else R.string.apps_follow, if (following) R.string.apps_unfollow else R.string.apps_follow_full, modifier, stacked, on = following, onClick = onClick)

@Composable
private fun WatchButton(modifier: Modifier, stacked: Boolean, guest: Boolean, watching: WatchState?, failed: Boolean, onRetry: () -> Unit, onClick: () -> Unit) {
    val known = guest || watching != null
    val (label, full) = when (watching) {
        WatchState.ALL -> R.string.repos_button_watching to R.string.repos_watching
        WatchState.IGNORING -> R.string.repos_button_ignoring to R.string.repos_ignoring
        else -> R.string.repos_button_watch to R.string.repos_watch
    }
    HeaderButton(
        if (watching == WatchState.IGNORING) RepoIcons.EyeOff else RepoIcons.Eye, label.takeIf { known }, full, modifier, stacked,
        on = watching == WatchState.ALL, enabled = known || failed, onClick = if (known) onClick else onRetry,
    )
}

/** [label] is short, null while unknown. [full] is what it means, for TalkBack */
@Composable
private fun HeaderButton(
    icon: ImageVector?, label: Int?, full: Int, modifier: Modifier, stacked: Boolean, on: Boolean = false, enabled: Boolean = true,
    sign: @Composable () -> Unit = { Icon(icon!!, null, Modifier.size(ButtonSign)) }, onClick: () -> Unit,
) {
    val description = stringResource(full)
    val text: @Composable (Modifier) -> Unit = {
        val style = MaterialTheme.typography.labelLarge
        Text(
            if (label == null) "…" else stringResource(label), it.clearAndSetSemantics { contentDescription = description }, maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp), style = style,
        )
    }
    val padding = PaddingValues(horizontal = ButtonEdge, vertical = 8.dp)
    val content: @Composable RowScope.() -> Unit = {
        if (stacked) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            sign()
            text(Modifier)
        } else {
            sign()
            text(Modifier.padding(start = ButtonGap))
        }
    }
    val shape = if (stacked) RoundedCornerShape(20.dp) else ButtonDefaults.shape
    // one button that changes, two would throw away the icon in the middle of its animation
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (on) colors.secondaryContainer else colors.secondaryContainer.copy(alpha = 0f), label = "fill")
    val ink by animateColorAsState(if (on) colors.onSecondaryContainer else colors.primary, label = "ink")
    val edge by animateColorAsState(if (on) colors.outlineVariant.copy(alpha = 0f) else colors.outlineVariant, label = "edge")
    OutlinedButton(
        onClick, modifier, enabled, shape, colors = ButtonDefaults.outlinedButtonColors(containerColor = fill, contentColor = ink),
        border = BorderStroke(1.dp, edge), contentPadding = padding, content = content,
    )
}

@Composable
private fun languagesModel(repo: String): LoadModel<List<Pair<String, Long>>> = viewModel(key = "repos:languages:$repo") { LoadModel { ReposSource.languages(repo, it) } }

// one bar like github.com
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageBar(repo: String, pulls: Int) {
    val model = languagesModel(repo)
    PulledWith(pulls, model)
    val state by model.state.collectAsStateWithLifecycle()
    val languages = state.loaded?.value.orEmpty()
    val total = languages.sumOf { it.second }.toDouble()
    if (total <= 0) return
    val shown = languages.filter { it.second / total >= 0.005 }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)) {
            shown.forEach { (name, bytes) -> Spacer(Modifier.weight((bytes / total).toFloat()).fillMaxSize().background(Languages.color(name))) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            shown.take(6).forEach { (name, bytes) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LanguageDot(name, 8.dp)
                    Text(
                        "$name ${share(bytes.toDouble() / total.toDouble())}", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
    }
}

/** "2", or "30+" when there is more than one page of them */
internal fun peopleCount(people: List<Person>): String = if (people.size < ReposSource.PAGE) "${people.size}" else "${ReposSource.PAGE}+"

/** the ones with the most commits, by picture and name. The first page of the list behind it, so that one opens at once */
@Composable
private fun Contributors(repo: String, pulls: Int, onClick: () -> Unit) {
    val model: LoadModel<Chunk<Person>> = viewModel(key = "repos:contributors:$repo") { LoadModel { ReposSource.contributors(repo, 1, it) } }
    PulledWith(pulls, model)
    val state by model.state.collectAsStateWithLifecycle()
    val people = state.loaded?.value?.items.orEmpty()
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (people.isEmpty()) Icon(RepoIcons.People, null, Modifier.padding(6.dp).size(20.dp), tint = colors.onSurfaceVariant)
        else Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
            people.take(4).forEach { Box(Modifier.background(colors.surface, CircleShape).padding(2.dp).clearAndSetSemantics {}) { Avatar(it.login, it.avatar, 28.dp) } }
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Row {
                Text(stringResource(R.string.repos_contributors), style = MaterialTheme.typography.labelLarge)
                if (people.isNotEmpty()) Text(peopleCount(people), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
            }
            if (people.isNotEmpty()) Text(
                people.take(10).joinToString { it.login }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Entries(r: Repo, main: MainViewModel, pulls: Int) {
    val counts: LoadModel<Pair<Int, Int>?> = viewModel(key = RepoModels.countsKey(r.fullName)) { RepoModels.counts(r.fullName) }
    val countState by counts.state.collectAsStateWithLifecycle()
    KeepFresh(counts, remember(r.fullName) { setOf(Freshness.repo(r.fullName)) })
    PulledWith(pulls, counts)
    val (issues, pulls) = countState.loaded?.value ?: (null to null)
    val repo = r.fullName
    val web = "${Hosts.web}/$repo"
    val marks = CodeBookmarks.state.collectAsStateWithLifecycle().value.count { it.isIn(repo) }
    val items = buildList {
        add(Section(RepoIcons.Code, stringResource(R.string.repos_code), r.defaultBranch) { main.repos(RepoPaths.code(repo, CodeKind.TREE, r.defaultBranch)) })
        if (marks > 0) add(Section(RepoIcons.Bookmark, stringResource(R.string.repos_bookmarks), "$marks") { main.repos(listOf("bookmarks", repo)) })
        if (r.hasIssues) add(Section(TentakoIcons.IssueOpen, stringResource(R.string.repos_issues), issues?.let { compactCount(it) }) { main.navigate(Route.Screen("issues", listOf(repo, "issues"))) })
        if (r.hasPulls) add(Section(TentakoIcons.PullRequest, stringResource(R.string.repos_pulls), pulls?.let { compactCount(it) }) { main.repos(RepoPaths.section(repo, RepoSection.PULLS)) })
        add(Section(TentakoIcons.Checks, stringResource(R.string.repos_actions)) { main.navigate(Route.Screen("actions", listOf(repo))) })
        add(Section(TentakoIcons.Release, stringResource(R.string.repos_releases)) { main.repos(RepoPaths.section(repo, RepoSection.RELEASES)) })
        if (r.hasDiscussions) add(Section(TentakoIcons.Discussion, stringResource(R.string.repos_discussions)) { main.openLink("$web/discussions") })
        if (r.canPush) add(Section(io.github.professorengineergit.tentako.features.issues.IssueIcons.Project, stringResource(R.string.repos_projects)) { main.repos(listOf("projects", "repo", repo)) })
        if (r.hasWiki) add(Section(RepoIcons.Wiki, stringResource(R.string.repos_wiki)) { main.repos(listOf(repo, "wiki")) })
        add(Section(TentakoIcons.Commit, stringResource(R.string.repos_commits)) { main.repos(RepoPaths.code(repo, CodeKind.COMMITS, r.defaultBranch)) })
        add(Section(RepoIcons.Branch, stringResource(R.string.repos_branches)) { main.repos(RepoPaths.section(repo, RepoSection.BRANCHES)) })
        add(Section(RepoIcons.Tag, stringResource(R.string.repos_tags)) { main.repos(RepoPaths.section(repo, RepoSection.TAGS)) })
        add(Section(RepoIcons.Shield, stringResource(R.string.repos_security)) { main.repos(listOf(repo, "security")) })
        add(Section(RepoIcons.Graph, stringResource(R.string.repos_insights)) { main.repos(listOf(repo, "insights")) })
        if (r.isAdmin) add(Section(Icons.Outlined.Settings, stringResource(R.string.repos_settings_repo)) { main.repos(listOf(repo, "settings")) })
    }
    val bar = ReposSettings.state.collectAsStateWithLifecycle().value.sectionBar
    if (bar) {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.title }) { item ->
                AssistChip(
                    onClick = item.onClick,
                    label = { Text(if (item.detail != null && item.icon != RepoIcons.Code) "${item.title} ${item.detail}" else item.title) },
                    leadingIcon = { Icon(item.icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) },
                    shape = RoundedCornerShape(50),
                )
            }
        }
    } else {
        // the readme says what this is, it should not start two screens down
        var all by rememberSaveable(repo) { mutableStateOf(false) }
        val first = FIRST_SECTIONS + listOf(marks > 0, r.hasDiscussions).count { it }
        GroupCard {
            (if (all) items else items.take(first)).forEach { Entry(it.icon, it.title, it.detail, onClick = it.onClick) }
            if (items.size > first) Entry(if (all) RepoIcons.Up else RepoIcons.Down, stringResource(if (all) R.string.repos_less else R.string.more)) { all = !all }
        }
    }
}

private const val FIRST_SECTIONS = 5

private class Section(val icon: ImageVector, val title: String, val detail: String? = null, val onClick: () -> Unit)

@Composable
private fun Entry(icon: ImageVector, title: String, detail: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp).weight(1f))
        if (detail != null) Text(detail, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private data class ReadmeKey(val repo: String, val branch: String, val dark: Boolean, val path: String, val text: String)

/** the last few, so a page one comes back to has its full height at once and the place in it is kept */
private val rewrittenReadmes = android.util.LruCache<ReadmeKey, String>(6)

/** the README and, like on the website, what belongs next to it */
@Composable
private fun Readme(r: Repo, main: MainViewModel, pulls: Int) {
    val model: LoadModel<Pair<String, String>?> = viewModel(key = RepoModels.readmeKey(r.fullName)) { RepoModels.readme(r.fullName) }
    val state by model.state.collectAsStateWithLifecycle()
    val more: LoadModel<List<Paper>> = viewModel(key = RepoModels.papersKey(r.fullName)) { RepoModels.papers(r.fullName, r.defaultBranch) }
    val papers = more.state.collectAsStateWithLifecycle().value.loaded?.value.orEmpty()
    KeepFresh(model, remember(r.fullName) { setOf(Freshness.repo(r.fullName)) })
    PulledWith(pulls, model)
    PulledWith(pulls, more)
    if (state.loaded == null) state.problem?.let { ProblemLine(it, Modifier.padding(top = 8.dp)) { model.load(true) } }
    // the README decides where things are, tabs that come before it would jump
    if (state.loaded == null && state.problem == null) return
    val readme = state.loaded?.value
    var chosen by rememberSaveable(r.fullName) { mutableStateOf<String?>(null) }
    var switched by rememberSaveable(r.fullName) { mutableStateOf(false) }
    val paper = papers.firstOrNull { it.path == chosen } ?: papers.firstOrNull().takeIf { readme == null }
    val path = paper?.path ?: readme?.first ?: return
    val open = { main.repos(RepoPaths.code(r.fullName, CodeKind.BLOB, r.defaultBranch, path)) }
    if (papers.isEmpty()) {
        Row(Modifier.padding(top = 8.dp).fillMaxWidth().clickable(onClick = open).padding(end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(path.substringAfterLast('/'), Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.padding(top = 10.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else PaperTabs(r, readme != null, papers, paper, open) { chosen = it?.path; switched = true }
    // a short text would let the page slide down and the tabs away from the finger
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    Box(if (switched) Modifier.heightIn(min = window) else Modifier) {
        Surface(
            shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).padding(bottom = 24.dp),
        ) {
            if (paper != null) key(paper.path) { PaperText(r, paper, pulls) }
            else if (readme != null) RepoMarkdown(r, readme.first, readme.second)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaperTabs(r: Repo, readme: Boolean, papers: List<Paper>, chosen: Paper?, onOpen: () -> Unit, onChoose: (Paper?) -> Unit) {
    val tabs = if (readme) listOf<Paper?>(null) + papers else papers
    val severalLicenses = papers.count { it.kind == PaperKind.LICENSE } > 1
    val scroll = rememberScrollState()
    Row(Modifier.padding(top = 16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SecondaryScrollableTabRow(
            tabs.indexOf(chosen).coerceAtLeast(0), Modifier.weight(1f).fadingEdges(scroll), scroll, containerColor = Color.Transparent, edgePadding = 12.dp, divider = {},
        ) {
            tabs.forEach { tab ->
                LeadingIconTab(
                    selected = tab == chosen, onClick = { onChoose(tab) },
                    text = { Text(paperTitle(r, tab, severalLicenses), maxLines = 1) },
                    icon = { Icon(paperIcon(tab), null, Modifier.size(18.dp)) },
                    selectedContentColor = MaterialTheme.colorScheme.primary, unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onOpen, modifier = Modifier.padding(end = 8.dp)) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.repos_open_file), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun paperTitle(r: Repo, paper: Paper?, severalLicenses: Boolean): String = when (paper?.kind) {
    null -> "README"
    PaperKind.CONDUCT -> stringResource(R.string.repos_conduct)
    PaperKind.CONTRIBUTING -> stringResource(R.string.repos_contributing)
    PaperKind.LICENSE -> when {
        severalLicenses -> paper.path
        r.license != null && r.license.length <= 14 -> stringResource(R.string.repos_license_named, r.license)
        else -> stringResource(R.string.repos_license)
    }
    PaperKind.SECURITY -> stringResource(R.string.repos_security)
}

private fun paperIcon(paper: Paper?): ImageVector = when (paper?.kind) {
    null -> RepoIcons.Book
    PaperKind.CONDUCT, PaperKind.CONTRIBUTING -> RepoIcons.People
    PaperKind.LICENSE -> RepoIcons.Law
    PaperKind.SECURITY -> RepoIcons.Shield
}

@Composable
private fun PaperText(r: Repo, paper: Paper, pulls: Int) {
    val model: LoadModel<String> = viewModel(key = "repos:paper:${r.fullName}:${paper.path}") { RepoModels.paper(r.fullName, r.defaultBranch, paper.path) }
    val state by model.state.collectAsStateWithLifecycle()
    PulledWith(pulls, model)
    val text = state.loaded?.value
    when {
        text == null -> state.problem?.let { ProblemLine(it, Modifier.padding(vertical = 8.dp)) { model.load(true) } }
            ?: Box(Modifier.fillMaxWidth().height(160.dp), Alignment.Center) { TentakoLoader() }
        RepoPapers.isMarkdown(paper.path) -> RepoMarkdown(r, paper.path, text)
        else -> {
            val paragraphs = remember(text) { RepoPapers.paragraphs(text) }
            SelectionContainer {
                Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp)) {
                    paragraphs.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

@Composable
private fun RepoMarkdown(r: Repo, path: String, source: String) {
    val dark = isDark(LocalSettings.current, isSystemInDarkTheme())
    val key = remember(r.fullName, r.defaultBranch, dark, path, source) { ReadmeKey(r.fullName, r.defaultBranch, dark, path, source) }
    val text by produceState(rewrittenReadmes[key], key) {
        value = rewrittenReadmes[key] ?: withContext(Dispatchers.Default) { ReadmeLinks.rewrite(key.text, key.repo, key.branch, path.substringBeforeLast('/', ""), dark) }.also { rewrittenReadmes.put(key, it) }
    }
    text?.let { MarkdownFile(it, Modifier.padding(16.dp), repository = null, title = r.description?.takeIf(String::isNotBlank)) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WatchSheet(repo: String, current: WatchState?, main: MainViewModel, releases: Boolean?, onReleases: () -> Unit, onDismiss: () -> Unit, onChoose: (WatchState) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(stringResource(R.string.repos_watch_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            listOf(
                Triple(WatchState.PARTICIPATING, R.string.repos_watch_participating, R.string.repos_watch_participating_text),
                Triple(WatchState.ALL, R.string.repos_watch_all, R.string.repos_watch_all_text),
                Triple(WatchState.IGNORING, R.string.repos_watch_ignore, R.string.repos_watch_ignore_text),
            ).forEach { (state, title, text) ->
                Row(
                    Modifier.fillMaxWidth().selectable(selected = current == state, role = Role.RadioButton) { onChoose(state) }.padding(horizontal = 24.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = current == state, onClick = null)
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (releases != null) Row(
                Modifier.fillMaxWidth().toggleable(releases, role = Role.Switch) { onReleases() }.padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(stringResource(R.string.rel_notify), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.repos_watch_releases_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(releases, onCheckedChange = null)
            }
            Row(
                Modifier.fillMaxWidth().clickable { onDismiss(); main.webLink = "${Hosts.web}/$repo" }.padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(TentakoIcons.OpenInNew, null, Modifier.size(24.dp).padding(2.dp))
                Column(Modifier.padding(start = 16.dp)) {
                    Text(stringResource(R.string.repos_watch_custom), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.repos_watch_custom_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// waits until GitHub finished the copy, then opens it
@Composable
private fun ForkDialog(repo: String, main: MainViewModel, onDismiss: () -> Unit) {
    var sending by rememberSaveable { mutableStateOf<String?>(null) }
    var step by rememberSaveable { mutableStateOf(ForkStep.READY) }
    var more by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf(repo.substringAfter('/')) }
    val scope = rememberCoroutineScope()
    val orgs = viewModel<LoadModel<List<Person>>>(key = "repos:orgs") { LoadModel { ReposSource.orgs(it) } }.state.collectAsStateWithLifecycle().value.loaded?.value.orEmpty().map { it.login }
    val source = repo.substringBefore('/')
    val me = if (AppGraph.session.demo) PeopleDemo.ME else AppGraph.login
    // nobody can have both the original and its fork
    val owners = (listOfNotNull(me) + orgs).filterNot { it.equals(source, ignoreCase = true) }
    val owner = chosen ?: owners.firstOrNull() ?: me
    val finalName = RepoNames.normalize(name)
    LaunchedEffect(sending) {
        val id = sending ?: return@LaunchedEffect
        if (settled(id)) {
            // GitHub picks another name when this one is taken
            val answer = AppGraph.outbox.results.value[id]
            val copy = answer?.let { runCatching { ReposJson.repo(it).fullName }.getOrNull() }
            step = ForkStep.DONE
            delay(FORK_DONE_MS)
            Snacks.show(Snack(R.string.repos_forked, listOf(copy ?: repo.substringAfter('/'))))
            onDismiss()
            if (copy != null) main.repos(RepoPaths.repo(copy))
        } else onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.repos_fork_title, repo)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!more || step != ForkStep.READY) ForkScene(step, Modifier.fillMaxWidth())
                // both keep their room, the dialog must not jump
                Box {
                    val shown = if (step == ForkStep.READY) R.string.repos_fork_text else if (step == ForkStep.DONE) R.string.repos_fork_done else R.string.repos_forking
                    listOf(R.string.repos_fork_text, R.string.repos_forking, R.string.repos_fork_done).forEach {
                        val foreign = owner.takeIf { _ -> it == R.string.repos_fork_text && owner != me }
                        Text(if (foreign != null) stringResource(R.string.repos_fork_text_org, foreign) else stringResource(it), if (it == shown) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier.alpha(0f).clearAndSetSemantics {})
                    }
                }
                if (step == ForkStep.READY) {
                    // who it will belong to is said before, changing it is one tap away
                    if (!more) Text(
                        stringResource(R.string.repos_fork_target, listOfNotNull(owner, finalName).joinToString("/")), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { more = true }.heightIn(min = 48.dp).wrapContentHeight(),
                    ) else {
                        var ownerMenu by remember { mutableStateOf(false) }
                        Box {
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = owners.size > 1) { ownerMenu = true }.heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                owner?.let { Avatar(it, null, 28.dp, square = it != me) }
                                Text(owner ?: "…", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp).weight(1f))
                                if (owners.size > 1) Icon(RepoIcons.Down, stringResource(R.string.repos_owner))
                            }
                            DropdownMenu(ownerMenu, { ownerMenu = false }) {
                                owners.forEach { login ->
                                    DropdownMenuItem(text = { Text(login) }, leadingIcon = { Avatar(login, null, 24.dp, square = login != me) }, onClick = { chosen = login; ownerMenu = false })
                                }
                            }
                        }
                        OutlinedTextField(
                            name, { name = it.oneLine() }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.repos_repo_name)) },
                            isError = !RepoNames.isValid(finalName), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                            supportingText = if (finalName != name.trim() && RepoNames.isValid(finalName)) ({ Text(stringResource(R.string.repos_name_becomes, finalName)) }) else null,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = step == ForkStep.READY && RepoNames.isValid(finalName), onClick = {
                if (AppGraph.session.demo) scope.launch {
                    step = ForkStep.COPYING
                    delay(1_800)
                    step = ForkStep.DONE
                    delay(FORK_DONE_MS)
                    onDismiss()
                    Snacks.show(Snack(R.string.repos_demo_not_sent))
                } else {
                    sending = ReposActions.fork(repo, owner?.takeIf { it != me }, finalName.takeIf { it != repo.substringAfter('/') })?.id
                    if (sending != null) step = ForkStep.COPYING
                }
            }) { Text(stringResource(R.string.repos_fork)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}


/** long enough to see the new end light up */
private const val FORK_DONE_MS = 1_100L

/** false when it was refused or taken back */
private suspend fun settled(id: String): Boolean {
    val refused = AppGraph.outbox.state.first { items -> items.none { it.id == id } || items.any { it.id == id && it.error != null } }.any { it.id == id }
    return !refused && ReposEdits.delivered(id)
}

/** "3 commits behind" with a sync button, like the banner on github.com */
@Composable
private fun ForkSync(r: Repo, parent: String) {
    val colors = MaterialTheme.colorScheme
    var behind by remember(r.fullName) { mutableStateOf<Int?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var synced by remember { mutableIntStateOf(0) }
    var sending by rememberSaveable(r.fullName) { mutableStateOf<String?>(null) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(r.fullName, reload) { behind = ReposSource.behindParent(r.fullName, parent, r.defaultBranch, refresh = reload > 0) }
    LaunchedEffect(sending) {
        val id = sending ?: return@LaunchedEffect
        val done = settled(id)
        sending = null
        if (done) {
            synced++
            Snacks.show(Snack(R.string.repos_synced, listOf(parent)))
            delay(950)
            behind = 0
            reload++
        } else haptics.performHapticFeedback(HapticFeedbackType.Reject)
    }
    val count = behind ?: return
    if (count == 0 && sending == null) {
        Text(stringResource(R.string.repos_up_to_date, parent), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        return
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.secondaryContainer).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(RepoIcons.Fork, null, Modifier.size(18.dp), tint = colors.onSecondaryContainer)
        Text(
            pluralStringResource(R.plurals.repos_behind, count, count, parent),
            style = MaterialTheme.typography.bodyMedium, color = colors.onSecondaryContainer,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        )
        Button(modifier = Modifier.particleBurst(synced), onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            sending = ReposActions.syncFork(r.fullName, r.defaultBranch)?.id
            if (sending == null) { behind = 0; Snacks.show(Snack(R.string.repos_synced, listOf(parent))) }
        }, enabled = sending == null) {
            Text(stringResource(if (sending != null) R.string.repos_syncing else R.string.repos_sync_fork))
        }
    }
}

private fun share(part: Double): String =
    java.text.NumberFormat.getPercentInstance().apply { minimumFractionDigits = 1; maximumFractionDigits = 1 }.format(part)
