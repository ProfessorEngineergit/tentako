package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.ui.LocalWindowShape
import androidx.compose.foundation.layout.fillMaxHeight
import io.github.professorengineergit.tentako.ui.KeepFresh
import io.github.professorengineergit.tentako.features.repos.Starred
import io.github.professorengineergit.tentako.data.Freshness
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import io.github.professorengineergit.tentako.ui.PopIcon
import io.github.professorengineergit.tentako.features.repos.compactCount
import androidx.compose.foundation.layout.size
import io.github.professorengineergit.tentako.features.repos.rememberStarred
import io.github.professorengineergit.tentako.features.repos.ReposActions
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import kotlin.coroutines.cancellation.CancellationException
import io.github.professorengineergit.tentako.ui.CodeFont
import io.github.professorengineergit.tentako.features.repos.profileUrl
import io.github.professorengineergit.tentako.features.repos.profileTap
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.features.repos.StarColor
import io.github.professorengineergit.tentako.features.repos.ReadableWidth
import androidx.compose.runtime.State
import androidx.compose.foundation.layout.widthIn
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.ui.RefreshBox
import androidx.annotation.StringRes
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.Motion
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.problem
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.timeText

enum class FeedSource(@StringRes val label: Int) {
    /** everything together, see [FeedRank] */
    FOR_YOU(R.string.feed_source_for_you),
    FOLLOWING(R.string.feed_source_following),
    /** not from events, see [StarReleases] */
    RELEASES(R.string.feed_source_releases),
    MINE(R.string.feed_source_mine),
    REPOS(R.string.feed_source_repos),
    ;

    fun path(login: String) = when (this) {
        FOR_YOU, FOLLOWING -> "/users/$login/received_events"
        MINE -> "/users/$login/events"
        REPOS -> "${FeedOwn.PREFIX}$login"
        RELEASES -> null
    }
}

/** GitHub only keeps 300 events, paging past them errors */
private const val MAX_PAGES = 300 / 50

/** github.com home feed. Consecutive stars/pushes collapse into one entry */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FeedScreen(main: MainViewModel) {
    var meTry by remember { mutableIntStateOf(0) }
    var meProblem by remember { mutableStateOf<Throwable?>(null) }
    val me by produceState(if (PeopleApi.demo) PeopleDemo.ME else AppGraph.login?.takeIf(PeopleRoutes::isLogin), meTry) {
        meProblem = null
        runCatching { AppGraph.login?.takeIf(PeopleRoutes::isLogin) ?: PeopleApi.me(meTry > 0).value.login }.onSuccess { value = it }.onFailure { if (value == null) meProblem = it }
    }
    val options by PeopleSettings.state.collectAsStateWithLifecycle()
    val source = options.feedSource
    val filter = options.feedFilter
    var filterMenu by remember { mutableStateOf(false) }
    // rows that show all their repositories
    var unfolded by rememberSaveable { mutableStateOf(listOf<String>()) }
    var people by remember { mutableStateOf<List<AccountRef>?>(null) }
    val pager = rememberPager("feed", FeedParse::events, PeopleDemo::feed, whole = FeedOwn::load)
    LaunchedEffect(me, source) { me?.let { login -> source.path(login)?.let(pager::show) } }
    val state by pager.state.collectAsStateWithLifecycle()
    val forYou = source == FeedSource.FOR_YOU
    val ownPager = rememberPager("feed:own", FeedParse::events, PeopleDemo::feed, whole = FeedOwn::load)
    LaunchedEffect(me, forYou) { if (forYou) me?.let { login -> FeedSource.REPOS.path(login)?.let(ownPager::show) } }
    val own by ownPager.state.collectAsStateWithLifecycle()
    val visit: FeedVisit = viewModel(key = "feed:visit") { FeedVisit() }
    val groups = remember(state.items, filter) { FeedParse.group(state.items.distinctBy { it.id }.filter(filter::shows)) }
    val titles by rememberTitles(state.items)
    val list = rememberLazyListState()
    val fold = { key: String ->
        if (key in unfolded) {
            unfolded = unfolded - key
            // its top is above the screen, without this the list would stand somewhere below it
            if (list.layoutInfo.visibleItemsInfo.firstOrNull()?.key == key) list.requestScrollToItem(list.firstVisibleItemIndex)
        } else unfolded = unfolded + key
    }
    val onReleases = source == FeedSource.RELEASES
    val starReleases: StarReleases = viewModel(key = "feed:releases:${Starred.account()}") { StarReleases() }
    val releases by starReleases.state.collectAsStateWithLifecycle()
    val preReleases = options.feedPreReleases
    val versions = remember(releases.releases, preReleases) { releases.releases.filter { preReleases || !it.pre } }
    // a slow list of stars must not hold up the rest
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(2_500); waited = true }
    val ready = waited || ((releases.problem != null || releases.fetchedAt != null && !releases.loading) && (own.problem != null || own.pages > 0))
    val eventsEnd = state.end || state.pages >= MAX_PAGES || state.problem != null
    LaunchedEffect(visit.refreshing) {
        if (!visit.refreshing) return@LaunchedEffect
        combine(pager.state, ownPager.state, starReleases.state) { a, b, c -> !a.loading && !b.loading && !c.loading }.first { it }
        visit.refreshing = false
    }
    val fresh = remember(forYou, ready, state.items, eventsEnd, own.items, versions, filter, visit.taste, me, visit.refreshing) {
        if (!forYou || !ready || visit.refreshing || state.pages == 0 && state.problem == null) null
        else FeedRank.rank(state.items, eventsEnd, own.items, versions, visit.taste, me.orEmpty(), collapse = filter == FeedFilter.ALL) { filter.shows(it) }
    }
    // the old list stays until all of the new one is here, it changes once and not in three steps
    LaunchedEffect(fresh) { if (fresh != null) visit.shown = fresh }
    val finds: FindsModel = viewModel(key = "feed:finds:${Starred.account()}") { FindsModel() }
    val wantsFinds = forYou && filter == FeedFilter.ALL && options.feedFinds
    LaunchedEffect(wantsFinds, visit.shown.isEmpty()) { if (wantsFinds && visit.shown.isNotEmpty()) finds.load(visit.taste) }
    val inOrder = fresh ?: if (forYou) visit.shown else emptyList()
    // a tablet on its side has a place of its own for releases and finds
    val beside = forYou && filter == FeedFilter.ALL && LocalWindowShape.current.wide && inOrder.any { it is FeedItem.Story } && (versions.isNotEmpty() || wantsFinds && finds.finds.isNotEmpty())
    val ranked = remember(inOrder, finds.finds, wantsFinds, beside) {
        if (beside) inOrder.filter { it !is FeedItem.Version } else if (wantsFinds) FeedRank.with(inOrder, finds.finds) else inOrder
    }
    val refreshAll = {
        visit.again()
        starReleases.load(true)
        ownPager.refresh()
        pager.refresh()
    }
    // coming back after a while is a new visit
    LaunchedEffect(forYou) {
        if (forYou && System.currentTimeMillis() - (pager.state.value.fetchedAt ?: return@LaunchedEffect) > FeedTaste.AGAIN_MS) {
            list.scrollToItem(0)
            refreshAll()
        }
    }
    val cards by rememberCards(if (forYou) remember(ranked) { ranked.filterIsInstance<FeedItem.Story>().map { it.group } } else groups, unfolded)
    val open = { repo: String, actor: String? -> FeedTaste.opened(repo, actor) }
    val dropFind = { find: Find ->
        val less = FeedTaste.less(find.card.fullName)
        val drop = finds.drop(find)
        Snacks.show(Snack(R.string.feed_less_done, listOf(find.card.fullName), action = R.string.undo) { less(); drop() })
    }
    if (forYou) LaunchedEffect(starReleases, ranked) {
        // well ahead of the finger, a card that grows on screen pushes the rest away
        snapshotFlow { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) / NOTES_AT_ONCE }.collect { block ->
            starReleases.notes(ranked.drop((block - 1).coerceAtLeast(0) * NOTES_AT_ONCE).take(4 * NOTES_AT_ONCE).filterIsInstance<FeedItem.Version>().map { it.release })
        }
    }
    if (onReleases || forYou) {
        LaunchedEffect(starReleases) { starReleases.load(false) }
        KeepFresh(releases.fetchedAt, failed = releases.problem != null, busy = releases.loading, scopes = remember { setOf(Freshness.STARRED) }) { starReleases.load(it) }
        if (onReleases) LaunchedEffect(starReleases, versions) {
            // a block at a time, not a request per row
            snapshotFlow { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) / NOTES_AT_ONCE }.collect { block ->
                starReleases.notes(versions.drop((block - 1).coerceAtLeast(0) * NOTES_AT_ONCE).take(3 * NOTES_AT_ONCE))
            }
        }
    }
    LoadMoreWhenNearEnd(list, state.copy(end = state.end || state.pages >= MAX_PAGES || onReleases)) { pager.more() }

    people?.let { PeopleSheet(it, main) { people = null } }
    ScreenScaffold(stringResource(R.string.feed_title), main) { padding -> Row {
        RefreshBox(
            isRefreshing = if (forYou) visit.refreshing else if (onReleases) releases.loading && versions.isNotEmpty() else state.loading && state.items.isNotEmpty(),
            onRefresh = { if (onReleases) starReleases.load(true) else if (me == null) meTry++ else if (forYou) refreshAll() else pager.refresh() },
            modifier = Modifier.weight(1f).fillMaxHeight().underBars(padding),
        ) {
            val level = LocalSettings.current.motion
            val readable = Modifier.widthIn(max = ReadableWidth).fillMaxWidth()
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = listEnd(), horizontalAlignment = Alignment.CenterHorizontally) {
                item(key = "chips") {
                    Row(
                        readable.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // a menu like the sorting of other lists, two rows of chips in one looked like a single choice. First, or it stands off screen
                        Box {
                            val label = if (onReleases) releasesLabel(preReleases) else filterLabel(filter)
                            FilterChip(
                                if (onReleases) preReleases else filter != FeedFilter.ALL, onClick = { filterMenu = true }, label = { Text(stringResource(label)) },
                                leadingIcon = { Icon(RepoIcons.Filter, null, Modifier.size(18.dp)) },
                                trailingIcon = { Icon(RepoIcons.Down, stringResource(R.string.feed_filter), Modifier.size(18.dp)) },
                            )
                            DropdownMenu(expanded = filterMenu, onDismissRequest = { filterMenu = false }) {
                                if (onReleases) listOf(false, true).forEach { pre ->
                                    FilterItem(releasesLabel(pre), preReleases == pre) { PeopleSettings.update { it.copy(feedPreReleases = pre) }; filterMenu = false }
                                } else FeedFilter.entries.forEach { f -> FilterItem(filterLabel(f), filter == f) { PeopleSettings.update { it.copy(feedFilter = f) }; filterMenu = false } }
                            }
                        }
                        FeedSource.entries.forEach { s ->
                            FilterChip(source == s, onClick = { PeopleSettings.update { it.copy(feedSource = s) } }, label = { Text(stringResource(s.label)) })
                        }
                    }
                }
                item(key = "stale") { StaleBanner(if (onReleases) releases.stale else state.stale, if (onReleases) releases.fetchedAt else state.fetchedAt, readable.padding(horizontal = 16.dp, vertical = 4.dp)) }
                if (onReleases) when {
                    versions.isEmpty() && releases.problem != null -> item(key = "problem") {
                        Failure(releases.problem!!, false, "${Hosts.web}/", main) { starReleases.load(true) }
                    }
                    versions.isEmpty() && (releases.loading || releases.fetchedAt == null) -> item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    }
                    versions.isEmpty() -> item(key = "empty") { EmptyState(TentakoIcons.Release, stringResource(R.string.feed_releases_empty), stringResource(R.string.feed_releases_empty_text)) }
                    else -> {
                        itemsIndexed(versions, key = { _, it -> "r:${it.id}" }) { index, release ->
                            Box(readable.grouped(index, versions.size)) { ReleaseRow(release, releases.notes[release.node], main) }
                        }
                        if (releases.problem != null) item(key = "retry") {
                            TextButton(onClick = { starReleases.load(true) }, modifier = Modifier.padding(16.dp)) { Text(stringResource(R.string.retry)) }
                        }
                    }
                } else if (forYou && ranked.isNotEmpty()) {
                    val split = ranked.indexOf(FeedItem.CaughtUp)
                    itemsIndexed(ranked, key = { _, it -> it.key }, contentType = { _, it -> it::class }) { index, item ->
                        val row = readable.animateItem(Motion.itemFade(level), Motion.itemPlacement(level), Motion.itemFade(level))
                        if (item is FeedItem.CaughtUp) return@itemsIndexed FeedNote(stringResource(R.string.feed_caught_up), row)
                        val (at, size) = if (split < 0) index to ranked.size else if (index < split) index to split else index - split - 1 to ranked.size - split - 1
                        Box(row.grouped(at, size)) {
                            when (item) {
                                is FeedItem.Version -> WithLess(item.repo, null, visit::changed) { hold -> ReleaseRow(item.release, releases.notes[item.release.node], main, { open(item.repo, null) }, hold = hold) }
                                is FeedItem.Story -> WithLess(item.repo, item.actor, visit::changed) { hold ->
                                    FeedRow(item.group, titles, cards, main, all = item.key in unfolded, unfold = { fold(item.key) }, onOpen = open, hold = hold) { people = item.group.accounts }
                                }
                                is FeedItem.Quiet -> QuietRow(item, titles, item.key in unfolded, main) { fold(item.key) }
                                is FeedItem.Discovery -> FindRow(item.find, main, { open(item.repo, null) }) { dropFind(item.find) }
                                FeedItem.CaughtUp -> Unit
                            }
                        }
                    }
                    if (eventsEnd && state.problem == null) item(key = "end") { FeedNote(stringResource(R.string.feed_end), readable) }
                    if (state.problem != null) item(key = "retry") {
                        TextButton(onClick = { pager.more() }, modifier = Modifier.padding(16.dp)) { Text(stringResource(R.string.retry)) }
                    } else if (!eventsEnd) item(key = "more") {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    }
                } else when {
                    me == null && meProblem != null -> item(key = "me") {
                        Failure(meProblem!!.problem(AppGraph.context), (meProblem as? GitHubException)?.code == 403, "${Hosts.web}/", main) { meTry++ }
                    }
                    state.items.isEmpty() && state.problem != null -> item(key = "problem") {
                        Failure(state.problem!!, state.forbidden, "${Hosts.web}/", main) { pager.refresh() }
                    }
                    (state.items.isEmpty() && (state.loading || state.pages == 0)) || (forYou && (!ready || !eventsEnd)) -> item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    }
                    groups.isEmpty() || forYou -> item(key = "empty") {
                        // a filter that hides everything is not an empty feed
                        if (state.items.isNotEmpty()) EmptyState(RepoIcons.Filter, stringResource(R.string.people_nothing_matches))
                        else EmptyState(TentakoIcons.Feed, stringResource(R.string.feed_empty), when (source) {
                            FeedSource.FOR_YOU -> stringResource(R.string.feed_for_you_empty_text)
                            FeedSource.FOLLOWING -> stringResource(R.string.feed_empty_text)
                            else -> null
                        })
                    }
                    else -> {
                        itemsIndexed(groups, key = { _, it -> it.key }) { index, group ->
                            Box(readable.grouped(index, groups.size)) { FeedRow(group, titles, cards, main, all = group.key in unfolded, unfold = { fold(group.key) }) { people = group.accounts } }
                        }
                        if (state.problem != null) item(key = "retry") {
                            TextButton(onClick = { pager.more() }, modifier = Modifier.padding(16.dp)) { Text(stringResource(R.string.retry)) }
                        } else if (state.loading) item(key = "more") {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                        }
                    }
                }
            }
            ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current), down = false)
        }
        if (beside) FeedBeside(versions, if (wantsFinds) finds.finds else emptyList(), main, Modifier.width(360.dp).fillMaxHeight().underBars(padding), { open(it, null) }, dropFind)
    } }
}

/** who is behind "and 4 others" */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeopleSheet(people: List<AccountRef>, main: MainViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(people, key = { it.login }) { account -> AccountRow(account) { onDismiss(); main.openLink(profileUrl(account.login)) } }
        }
    }
}

@StringRes
private fun releasesLabel(preReleases: Boolean) = if (preReleases) R.string.feed_releases_pre else R.string.feed_releases_stable

@Composable
private fun FilterItem(@StringRes label: Int, chosen: Boolean, onClick: () -> Unit) = DropdownMenuItem(
    text = { Text(stringResource(label)) }, onClick = onClick,
    trailingIcon = if (chosen) ({ Icon(TentakoIcons.Done, null, Modifier.size(18.dp)) }) else null,
)

@StringRes
private fun filterLabel(filter: FeedFilter) = when (filter) {
    FeedFilter.ALL -> R.string.feed_filter_all
    FeedFilter.STARS -> R.string.feed_filter_stars
    FeedFilter.CODE -> R.string.feed_filter_code
    FeedFilter.ISSUES -> R.string.feed_filter_issues
}

@Composable
private fun FeedRow(group: FeedGroup, titles: Map<String, String>, cards: Map<String, RepoSummary>, main: MainViewModel, all: Boolean, unfold: () -> Unit, onOpen: (String, String?) -> Unit = { _, _ -> }, hold: (() -> Unit)? = null, who: () -> Unit) {
    val event = group.lead
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().feedRow(stringResource(R.string.more), hold) { onOpen(event.repo, event.actor); main.openLink(if (group.isMany) profileUrl(event.actor) else event.url) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (group.accounts.size > 1) Several(group.accounts, who)
        else Avatar(event.actor, event.actorAvatar, 40.dp, Modifier.profileTap(event.actor, true))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val time = timeText(event.createdAt)
            Text(
                buildAnnotatedString {
                    append(sentence(group))
                    withStyle(SpanStyle(color = colors.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)) { append("  ${time.replace(' ', '\u00A0')}") }
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            val title = event.title ?: titles[event.ref]
            if (title != null || event.number != null) {
                Text(
                    codeText(listOfNotNull(title, event.number?.let { "#$it" }).joinToString(" ")),
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            if (group.showsRepos) {
                group.repos.take(if (all) Int.MAX_VALUE else CARDS).forEach { RepoCard(it, cards[it], main, hold) { onOpen(it, null) } }
                val more = group.repos.drop(CARDS)
                if (more.isNotEmpty()) {
                    if (!all) Text(more.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = unfold) { Text(if (all) stringResource(R.string.repos_less) else stringResource(R.string.feed_show_all, group.repos.size)) }
                }
            }
            // of a new repository that is its description, the card has it
            event.excerpt?.takeIf { !group.showsRepos || cards[event.repo]?.description == null }?.let { text ->
                Surface(color = colors.surfaceContainerHigh, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        if (event.kind == FeedKind.PUSHED) AnnotatedString(text) else codeText(text), Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        fontFamily = if (event.kind == FeedKind.PUSHED || event.kind == FeedKind.COMMENTED_COMMIT) CodeFont else null,
                    )
                }
            }
        }
    }
}

private const val CARDS = 3
private const val NOTES_AT_ONCE = 12

/** the repository an entry is about: what it is, and our star right there */
@Composable
internal fun RepoCard(repo: String, card: RepoSummary?, main: MainViewModel, hold: (() -> Unit)? = null, onOpen: () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    val starred = rememberStarred(repo, load = false)
    Surface(color = colors.surfaceContainerHigh, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(Modifier.feedRow(stringResource(R.string.more), hold) { onOpen(); main.openLink("${Hosts.web}/$repo") }.padding(start = 14.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(ownName(repo, null), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                card?.description?.let {
                    Text(Emoji.replace(it), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (card != null) RepoMeta(card.language, card.languageColor, if (starred == null) card.stars else -1, card.forks, null)
            }
            // unknown for guests, or before the answer is here
            if (starred != null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = {
                    ReposActions.star(repo, !starred)
                }) {
                    PopIcon(starred, RepoIcons.StarFilled, RepoIcons.Star, StarColor, colors.onSurfaceVariant, stringResource(if (starred) R.string.repos_unstar else R.string.repos_star), 20.dp)
                }
                // under the star it counts, not a second star next to it
                if (card != null) Text(compactCount(card.stars), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            } else Spacer(Modifier.width(14.dp))
        }
    }
}

/** the repositories of the entries on this page, asked for in one go */
@Composable
private fun rememberCards(groups: List<FeedGroup>, unfolded: List<String>): State<Map<String, RepoSummary>> {
    val cards = remember { mutableStateOf(emptyMap<String, RepoSummary>()) }
    val asked = remember { mutableSetOf<String>() }
    LaunchedEffect(groups, unfolded) {
        groups.filter { it.showsRepos }.flatMap { if (it.key in unfolded) it.repos else it.repos.take(CARDS) }.distinct().filter { it !in asked }.chunked(20).forEach { repos ->
            runCatching { PeopleApi.repoCards(repos) }.onSuccess { cards.value += it; asked += repos }.onFailure { if (it is CancellationException) throw it }
        }
    }
    return cards
}

/** "coral starred example/ink", person and repo bold */
@Composable
internal fun sentence(group: FeedGroup): AnnotatedString {
    val e = group.lead
    val n = group.repos.size
    val others = group.people.size - 1
    val commits = group.commits
    val target = e.target.orEmpty()
    val text = when (e.kind) {
        FeedKind.STARRED -> if (others > 0) pluralStringResource(R.plurals.feed_starred_people, others, e.actor, others, e.repo) else if (n > 1) pluralStringResource(R.plurals.feed_starred_many, n, e.actor, n) else stringResource(R.string.feed_starred, e.actor, e.repo)
        FeedKind.FORKED -> if (others > 0) pluralStringResource(R.plurals.feed_forked_people, others, e.actor, others, e.repo) else if (n > 1) pluralStringResource(R.plurals.feed_forked_many, n, e.actor, n) else stringResource(R.string.feed_forked, e.actor, e.repo)
        FeedKind.CREATED_REPO -> stringResource(R.string.feed_created_repo, e.actor, e.repo)
        FeedKind.CREATED_BRANCH -> stringResource(R.string.feed_created_branch, e.actor, e.repo, target)
        FeedKind.CREATED_TAG -> stringResource(R.string.feed_created_tag, e.actor, e.repo, target)
        FeedKind.DELETED_BRANCH -> stringResource(R.string.feed_deleted_branch, e.actor, e.repo, target)
        FeedKind.DELETED_TAG -> stringResource(R.string.feed_deleted_tag, e.actor, e.repo, target)
        FeedKind.PUSHED -> if (commits == 0) stringResource(R.string.feed_pushed_some, e.actor, e.repo, target.ifEmpty { "–" }) else pluralStringResource(R.plurals.feed_pushed, commits, e.actor, e.repo, target.ifEmpty { "–" }, commits)
        FeedKind.OPENED_ISSUE -> stringResource(R.string.feed_opened_issue, e.actor, e.repo)
        FeedKind.CLOSED_ISSUE -> stringResource(R.string.feed_closed_issue, e.actor, e.repo)
        FeedKind.REOPENED_ISSUE -> stringResource(R.string.feed_reopened_issue, e.actor, e.repo)
        FeedKind.COMMENTED_ISSUE -> stringResource(R.string.feed_commented_issue, e.actor, e.repo)
        FeedKind.COMMENTED_PULL -> stringResource(R.string.feed_commented_pull, e.actor, e.repo)
        FeedKind.OPENED_PULL -> stringResource(R.string.feed_opened_pull, e.actor, e.repo)
        FeedKind.CLOSED_PULL -> stringResource(R.string.feed_closed_pull, e.actor, e.repo)
        FeedKind.MERGED_PULL -> stringResource(R.string.feed_merged_pull, e.actor, e.repo)
        FeedKind.REOPENED_PULL -> stringResource(R.string.feed_reopened_pull, e.actor, e.repo)
        FeedKind.REVIEWED_PULL -> stringResource(
            when (e.target) {
                "approved" -> R.string.feed_approved_pull
                "changes_requested" -> R.string.feed_changes_pull
                else -> R.string.feed_reviewed_pull
            },
            e.actor, e.repo,
        )
        FeedKind.RELEASED -> stringResource(R.string.feed_released, e.actor, e.repo)
        FeedKind.MADE_PUBLIC -> stringResource(R.string.feed_made_public, e.actor, e.repo)
        FeedKind.ADDED_MEMBER -> stringResource(R.string.feed_added_member, e.actor, e.repo, target)
        FeedKind.EDITED_WIKI -> stringResource(R.string.feed_edited_wiki, e.actor, e.repo)
        FeedKind.COMMENTED_COMMIT -> stringResource(R.string.feed_commented_commit, e.actor, e.repo, target)
        FeedKind.SPONSORED -> stringResource(R.string.feed_sponsored, e.actor, e.repo.substringBefore('/'))
        FeedKind.OTHER -> stringResource(R.string.feed_other, e.actor, e.repo)
    }
    // review target is its state ("approved"), the sentence already says it
    val bold = if (e.kind == FeedKind.REVIEWED_PULL) listOf(e.actor, e.repo) else listOf(e.actor, e.repo, target)
    return bolden(text, bold.filter { it.isNotEmpty() })
}

/** GitHub leaves pull request titles out of the feed */
@Composable
private fun rememberTitles(events: List<FeedEvent>): State<Map<String, String>> {
    val titles = remember { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(events) {
        events.filter { it.title == null && it.number != null }.map { it.ref!! }.distinct().filter { it !in titles.value }.chunked(30).forEach { refs ->
            titles.value += runCatching { PeopleApi.titles(refs) }.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyMap())
        }
    }
    return titles
}

private fun bolden(text: String, words: List<String>): AnnotatedString = buildAnnotatedString {
    append(text)
    for (word in words) {
        var at = text.indexOf(word)
        while (at >= 0) {
            addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), at, at + word.length)
            at = text.indexOf(word, at + word.length)
        }
    }
}
