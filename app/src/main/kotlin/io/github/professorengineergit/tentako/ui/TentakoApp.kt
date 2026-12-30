package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Density
import io.github.professorengineergit.tentako.data.shell
import io.github.professorengineergit.tentako.data.shownTabs
import androidx.compose.ui.semantics.clearAndSetSemantics
import io.github.professorengineergit.tentako.data.WinterEffect
import io.github.professorengineergit.tentako.features.repos.ListHintDialog
import io.github.professorengineergit.tentako.features.repos.StarsSource
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import androidx.compose.foundation.layout.Column
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.Alignment
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import io.github.professorengineergit.tentako.data.WindowShape
import kotlinx.coroutines.delay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.collectLatest
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.features.people.PeopleFeature
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.NavKind
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.TabId
import io.github.professorengineergit.tentako.data.Tabs
import io.github.professorengineergit.tentako.features.Features
import io.github.professorengineergit.tentako.openWeb

/** [locked]: covered by the lock screen, everything below stays open and as it was */
@Composable
fun TentakoApp(main: MainViewModel, locked: Boolean = false, onUnlock: () -> Unit = {}) {
    val settings by AppGraph.settings.state.collectAsStateWithLifecycle()
    val session by main.session.collectAsStateWithLifecycle()
    val login by AppGraph.session.active.collectAsStateWithLifecycle()

    TentakoTheme(settings) {
        // nothing is open yet, so nothing has to be shown below the lock
        var opened by remember { mutableStateOf(!locked) }
        if (!locked) opened = true
        val density = LocalDensity.current
        val zoom = Tabs.zoom(windowShape())
        CompositionLocalProvider(LocalDensity provides if (zoom == 1f) density else Density(density.density * zoom, density.fontScale)) { CompositionLocalProvider(LocalWindowShape provides windowShape()) {
            if (opened) AppContent(main, session, "$session:${login.orEmpty()}", locked) else LockScreen(onUnlock)
            // last, so it lies above every sheet that is open
            if (opened && locked) LockOverlay(onUnlock)
        } }
    }
}

@Composable
private fun windowShape(): WindowShape {
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val covered = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    return with(density) {
        WindowShape(
            (window.width - covered.getLeft(this, direction) - covered.getRight(this, direction)).toDp().value.toInt(),
            (window.height - covered.getTop(this) - covered.getBottom(this)).toDp().value.toInt(),
        )
    }
}

@Composable
private fun AppContent(main: MainViewModel, session: Session.Kind, identity: String, locked: Boolean) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(main.webLink) {
        main.webLink?.let {
            openWeb(context, it, colors.surfaceContainer.toArgb(), colors.surfaceContainer.toArgb())
            main.webLink = null
        }
    }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(resources, locked) {
        if (locked) return@LaunchedEffect
        Snacks.current.collectLatest { item ->
            if (item == null) return@collectLatest
            val snack = item.snack
            val left = Snacks.remaining(item, context)
            if (left > 0) {
                val text = snack.quantity?.let { resources.getQuantityString(snack.text, it, it, *snack.args.toTypedArray()) }
                    ?: resources.getString(snack.text, *snack.args.toTypedArray())
                val result = kotlinx.coroutines.withTimeoutOrNull(left) {
                    snackbar.showSnackbar(message = text, actionLabel = snack.action?.let(resources::getString), duration = SnackbarDuration.Indefinite)
                }
                if (result == SnackbarResult.ActionPerformed) {
                    snack.onAction?.invoke()
                    snack.web?.let { main.webLink = it }
                }
            }
            Snacks.gone(item)
        }
    }
    LaunchedEffect(main) {
        AppGraph.outbox.refused.collect { item ->
            Snacks.show(Snack(R.string.outbox_refused, listOf(item.describe(context), item.error.orEmpty()), R.string.outbox_show) {
                main.navigate(Route.SettingsPage(Page.DATA.key + "#pending"))
            })
        }
    }
    // markdown links use the same router
    val links = remember(main) {
        object : UriHandler {
            override fun openUri(uri: String) = main.openLink(uri)
        }
    }

    val tilt = rememberTilt(winterHas(WinterEffect.TILT))
    CompositionLocalProvider(LocalUriHandler provides links, LocalTilt provides tilt) {
        val welcomed by Onboarding.welcomed.collectAsStateWithLifecycle()
        val setupDone by Onboarding.setupDone.collectAsStateWithLifecycle()
        val viewChosen by Onboarding.viewChosen.collectAsStateWithLifecycle()
        val newsSeen by Onboarding.newsSeen.collectAsStateWithLifecycle()
        val winterSeen by Onboarding.winterSeen.collectAsStateWithLifecycle()
        val statsSeen by Onboarding.statsSeen.collectAsStateWithLifecycle()
        val filmSeen by Onboarding.filmSeen.collectAsStateWithLifecycle()
        val filmAsked by Onboarding.filmAsked.collectAsStateWithLifecycle()
        // decided when the app opens, not in the middle of the settings
        val snows = winter().effects.isNotEmpty() && LocalSettings.current.motion == MotionLevel.FULL
        val snowsAtStart = remember { snows }
        val first: (@Composable () -> Unit)? = when {
            session == Session.Kind.SIGNED_OUT && !welcomed -> ({ WelcomeScreen(Onboarding::finishWelcome) })
            !viewChosen -> ({ ViewStartScreen { simple -> main.startWith(simple); Onboarding.finishView() } })
            session == Session.Kind.SIGNED_OUT -> ({ SignInScreen(main) })
            !setupDone && session != Session.Kind.GUEST -> ({ SetupScreen(main, Onboarding::finishSetup) })
            !newsSeen -> ({ NewsScreen(Onboarding::finishNews, { main.navigate(Route.SettingsPage(it)) }) })
            (filmAsked || (!filmSeen && snowsAtStart)) && session != Session.Kind.GUEST -> ({ WinterFilm(Onboarding::finishFilm) })
            !winterSeen && session != Session.Kind.GUEST -> ({ WinterChoiceScreen(Onboarding::finishWinter) { Onboarding.finishWinter(); main.navigate(Route.SettingsPage(Page.WINTER.key)) } })
            !statsSeen && session != Session.Kind.GUEST -> ({ StatsNewsScreen(Onboarding::finishStats) { Onboarding.finishStats(); main.navigate(PeopleFeature.screen("stats")) } })
            else -> null
        }
        // nothing may outlive the person it was loaded for
        val screens = main.screensFor(identity)
        if (first != null) {
            Surface(Modifier.fillMaxSize(), color = colors.background) {
                first()
                SnackSlot(snackbar)
            }
        } else {
            val updating = updateShows()
            key(identity) { CompositionLocalProvider(LocalViewModelStoreOwner provides screens) {
                // the update lies above it in the same window, a screen reader must not wander behind it
                Box(if (updating) Modifier.fillMaxSize().clearAndSetSemantics { } else Modifier.fillMaxSize()) { MainFrame(main, snackbar) }
                if (main.arranging) TabArranger(main)
                if (main.layoutSheet) LayoutSheet(main)
                LinkMenuSheet(main)
                ImageViewerOverlay()
                AccountSheet(main)
                AddAccountScreen(main)
            } }
            UpdateSheet(updating, main.stack.last())
        }
        val listHint by StarsSource.hint.collectAsStateWithLifecycle()
        if (!locked) listHint?.let { hint -> ListHintDialog(hint) { main.webLink = it } }
        main.askDownload?.let { (url, name) ->
            AlertDialog(
                onDismissRequest = { main.askDownload = null },
                title = { Text(stringResource(R.string.download_ask_title)) },
                text = { Text(stringResource(R.string.download_ask_text, name)) },
                confirmButton = { TextButton(onClick = { main.askDownload = null; main.openLink(url) }) { Text(stringResource(R.string.repos_download)) } },
                dismissButton = { TextButton(onClick = { main.askDownload = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
}

/** one place for messages, always at the bottom: above the bar of the screen or the keyboard */
@Composable
internal fun SnackSlot(snackbar: SnackbarHostState) {
    val density = LocalDensity.current
    // the bars reach down behind the system bar
    val bar = with(density) { ((bottomBars.values.maxOrNull() ?: 0) - WindowInsets.safeDrawing.getBottom(density)).coerceAtLeast(0).toDp() }
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(bottom = bar), contentAlignment = Alignment.BottomCenter) { SwipeSnackbarHost(snackbar) }
}

/** created once, shared by all layouts */
private class TabModels(val inbox: InboxViewModel, val work: WorkViewModel, val pulls: PullsViewModel, val reports: ReportsViewModel)

/** Tabs as bar, rail, top row or drawer depending on layout and window, plus one or two panes. */
@Composable
private fun MainFrame(main: MainViewModel, snackbar: SnackbarHostState) {
    val settings = LocalSettings.current
    val models = TabModels(viewModel { InboxViewModel() }, viewModel { WorkViewModel() }, viewModel { PullsViewModel() }, viewModel { ReportsViewModel() })
    val inboxState by models.inbox.state.collectAsStateWithLifecycle()
    val top = main.stack.last()
    val kind by AppGraph.session.state.collectAsStateWithLifecycle()
    val owner = LocalViewModelStoreOwner.current
    // preload what the other tabs show first: searches have a small allowance of their own
    LaunchedEffect(kind) {
        if (kind != Session.Kind.ACCOUNT) return@LaunchedEffect
        delay(2_000)
        if (!Background.prefetch()) return@LaunchedEffect
        val shown = settings.shownTabs(guest = false)
        if (TabId.EXPLORE in shown && owner != null) {
            Prefetch.model(owner, "repos:mine:$kind") { io.github.professorengineergit.tentako.features.repos.LoadModel { io.github.professorengineergit.tentako.features.repos.ReposSource.myRepos(it) } }
            Prefetch.model(owner, "repos:starred:$kind") { io.github.professorengineergit.tentako.features.repos.LoadModel { io.github.professorengineergit.tentako.features.repos.ReposSource.starredRepos(it) } }
        }
        if (TabId.WORK in shown) (if (settings.simple) models.reports else models.work).revalidate(false)
        if (TabId.PULLS in shown) {
            delay(5_000)
            models.pulls.revalidate(false)
        }
    }
    // the badge and the inbox keep up on every screen
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(kind, lifecycle) {
        if (kind != Session.Kind.ACCOUNT) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                if (Background.inbox()) models.inbox.poll()
                delay(models.inbox.pollMs / 4)
            }
        }
    }
    // the other lists of a hub only once somebody is there
    LaunchedEffect(kind, top) {
        if (kind != Session.Kind.ACCOUNT || (top != Route.Work && top != Route.Pulls)) return@LaunchedEffect
        delay(1_200)
        if (!Background.prefetch()) return@LaunchedEffect
        if (top == Route.Work) (if (settings.simple) models.reports else models.work).revalidate(false, all = true) else models.pulls.revalidate(false, all = true)
    }
    BackHandler(enabled = main.stack.size > 1) { main.back() }
    BackHandler(enabled = main.drawerOpen) { main.drawerOpen = false }

    val shape = LocalWindowShape.current
    val guest = kind == Session.Kind.GUEST
    val nav = Tabs.navigation(settings.shell, shape)
    // one place to be needs no bar to get there
    val alone = guest && !settings.simple
    val rail = nav == NavKind.RAIL && !alone
    val room = shape.width - if (rail) Tabs.RAIL else 0
    val twoPane = Tabs.twoPane(room)
    SideEffect { main.twoPane = twoPane }

    val tabs = tabSpecs(settings.shownTabs(guest), inboxState.unread, settings.simple)
    val selected = main.stack.first().tabId
    val select = { tab: TabSpec -> if (main.stack.size == 1 && selected == tab.id) Unit else main.selectTab(tab.route) }
    val openSheet = { if (settings.simple) main.viewMenu = true else main.arranging = true }
    // the feed for example can also be opened on top of another tab, then it has an arrow back instead
    val onTab = main.stack.size == 1 && top.isTab
    LaunchedEffect(guest, settings.simple) { if (guest && tabs.none { it.id == selected }) main.replaceRoot(tabs.first().route) }

    val winter = winter().effects
    val festive = winter().festive
    val powder = remember { PowderState() }
    val drift = remember { SnowDrift() }
    val backdrop = rememberBackdrop(festive)
    val content = @Composable {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            topBar = {
                val demo = kind == Session.Kind.DEMO
                Column {
                    if (guest) GuestBar(main, quiet = settings.simple)
                    if (demo) DemoBar(main)
                    // the bar above already keeps clear of the status bar
                    Box(if (demo) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)) else Modifier) {
                        BarVisibility(!alone && nav == NavKind.TOP_TABS && onTab) {
                            TopTabs(tabs, selected, settings.tabLabels, select, openSheet)
                        }
                    }
                }
            },
            bottomBar = {
                BarVisibility(!alone && nav == NavKind.BAR && onTab) {
                    Box(if (WinterEffect.DRIFT in winter) Modifier.snowDrift(drift) else Modifier) { TabBar(tabs, selected, settings.tabLabels, select, openSheet) }
                }
            },
        ) { padding ->
            // these bars already cover the system bars, screens inside must not pad again
            Row(Modifier.padding(padding).consumeWindowInsets(padding)) {
                // deeper screens may belong to anybody, no tab claims them
                val atRoot = main.stack.size == 1 || panesOf(main.stack, twoPane)?.first == main.stack.first()
                if (rail) TabRail(tabs, selected.takeIf { atRoot }, settings.tabLabels, select, openSheet)
                // sides once and for all here, so that no pane or screen keeps a gap at an inner edge
                val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                Box(
                    Modifier.weight(1f)
                        .then(if (rail) Modifier.consumeWindowInsets(sides.only(WindowInsetsSides.Start)) else Modifier)
                        .windowInsetsPadding(sides),
                ) {
                    CompositionLocalProvider(LocalWindowShape provides WindowShape(room, shape.height)) {
                        Screens(main, models, room.takeIf { twoPane }, tabs.map { it.id })
                    }
                    SnackSlot(snackbar)
                }
            }
        }
    }
    val frame = @Composable {
        Box((if (WinterEffect.TOUCH in winter) Modifier.powder(powder) else Modifier).then(if (WinterEffect.DRIFT in winter && settings.motion != MotionLevel.OFF) Modifier.brushes(drift) else Modifier).onSizeChanged { backdrop?.area = it }) {
            Box(if (NewYearShow.playing) Modifier.background(FlightSky).graphicsLayer { scaleX = NewYearShow.arrival; scaleY = NewYearShow.arrival } else Modifier) { CompositionLocalProvider(LocalBackdrop provides backdrop) { content() } }
            val snowing = !NewYearShow.playing
            if (!festive && WinterEffect.FROST in winter) Frost(Modifier.matchParentSize())
            if (snowing && !festive && WinterEffect.AIR in winter) Snowfall(Modifier.matchParentSize(), count = 62, alpha = 0.8f, fade = 1f)
            if (WinterEffect.TOUCH in winter) PowderLayer(powder, Modifier.matchParentSize())
            if (WinterEffect.MERGE in winter) SnowBurstLayer(Modifier.matchParentSize(), backdrop)
            NewYear(Modifier.matchParentSize())
        }
    }

    if (nav == NavKind.DRAWER && !alone) {
        val drawer = rememberDrawerState(DrawerValue.Closed)
        LaunchedEffect(main.drawerOpen) { if (main.drawerOpen) drawer.open() else drawer.close() }
        LaunchedEffect(drawer) { snapshotFlow { drawer.currentValue }.collect { main.drawerOpen = it == DrawerValue.Open } }
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = drawer.isOpen || onTab,
            drawerContent = {
                ModalDrawerSheet {
                    DrawerTabs(tabs, selected, onSelect = select, onSettings = { main.drawerOpen = false; main.navigate(Route.Settings) }, onLayout = { main.drawerOpen = false; main.layoutSheet = true })
                }
            },
        ) { frame() }
    } else {
        frame()
    }
}

/** hides while a screen is on top, comes back with the tab */
@Composable
private fun BarVisibility(visible: Boolean, content: @Composable () -> Unit) {
    val level = LocalSettings.current.motion
    if (level == MotionLevel.OFF) {
        if (visible) content()
        return
    }
    // only fades: growing would push the page below it around
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) { content() }
}

/** Shared axis between tabs, container transform from row into thread, side by side when there's [room], in dp. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Screens(main: MainViewModel, models: TabModels, room: Int?, tabOrder: List<TabId>) {
    val level = LocalSettings.current.motion
    val shape = LocalWindowShape.current
    // saved state per back stack entry, dropped when popped
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    fun entries(stack: List<Route>) = stack.mapIndexed { i, route -> "$i:$route" }
    val used = remember { entries(main.stack).toMutableSet() }
    LaunchedEffect(main.stack) {
        val live = entries(main.stack).toSet()
        // except tab roots
        used.filter { it !in live && !it.startsWith("0:") }.forEach { holder.removeState(it); used -= it }
    }
    /** [depth]: place in the stack, 1 = tab root */
    @Composable fun Saved(depth: Int, route: Route, content: @Composable () -> Unit) {
        val key = "${depth - 1}:$route"
        used += key
        holder.SaveableStateProvider(key) { CompositionLocalProvider(LocalDepth provides depth, content = content) }
    }
    val panes = panesOf(main.stack, room != null)
    if (panes != null && room != null) {
        val width = Tabs.listPane(room)
        val listDepth = if (panes.second == null) main.stack.size else main.stack.size - 1
        Row(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalWindowShape provides WindowShape(width, shape.height)) {
                AnimatedContent(listDepth to panes.first, transitionSpec = { Motion.swap(level) }, label = "listPane", modifier = Modifier.width(width.dp)) { (depth, route) ->
                    Saved(depth, route) { RouteContent(route, main, models) }
                }
            }
            VerticalDivider()
            CompositionLocalProvider(LocalWindowShape provides WindowShape(room - width, shape.height)) {
                // the depth travels along, a thread that fades out keeps its state
                AnimatedContent(listDepth + 1 to panes.second, transitionSpec = { Motion.swap(level) }, contentKey = { it.second }, label = "detailPane", modifier = Modifier.weight(1f)) { (depth, route) ->
                    if (route == null) EmptyPane(panes.first) else Saved(depth, route) { RouteContent(route, main, models) }
                }
            }
        }
        return
    }
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = main.stack,
            transitionSpec = { screenTransition(level, tabOrder) },
            contentKey = { it.last() },
            label = "screens",
        ) { stack ->
            val route = stack.last()
            val scopes = if (level == MotionLevel.FULL) SharedScopes(this@SharedTransitionLayout, this) else null
            CompositionLocalProvider(LocalSharedScopes provides scopes) {
                val thread = route as? Route.Thread
                Box(Modifier.fillMaxSize().containerTransform(thread?.let { Motion.threadKey(it.repository, it.number) })) {
                    Saved(stack.size, route) { RouteContent(route, main, models) }
                }
            }
        }
    }
}

/** what to pick depends on the list next to it */
@Composable
private fun EmptyPane(list: Route) {
    val inbox = list == Route.Inbox || list == Route.Dashboard
    val icon = when {
        inbox -> TentakoIcons.Inbox
        list == Route.Pulls -> TentakoIcons.PullRequest
        list == Route.Work -> TentakoIcons.Work
        else -> TentakoIcons.IssueOpen
    }
    Box(Modifier.safeDrawingPadding()) {
        EmptyState(icon, stringResource(R.string.pane_empty), stringResource(if (inbox) R.string.pane_empty_inbox else R.string.pane_empty_text))
    }
}

/** rows here carry the shared-element keys threads grow out of */
private fun hasSharedRows(route: Route) = route == Route.Inbox || route == Route.Dashboard || route == Route.Pulls

private fun AnimatedContentTransitionScope<List<Route>>.screenTransition(
    level: MotionLevel,
    tabOrder: List<TabId>,
): ContentTransform {
    val from = initialState
    val to = targetState
    return when {
        to.size == 1 && from.size == 1 -> {
            val a = tabOrder.indexOf(from.first().tabId)
            val b = tabOrder.indexOf(to.first().tabId)
            Motion.tabs(level, forward = b >= a)
        }
        to.size > from.size -> Motion.push(level, shared = to.last() is Route.Thread && hasSharedRows(from.last()))
        to.size < from.size -> Motion.pop(level, shared = from.last() is Route.Thread && hasSharedRows(to.last()))
        else -> Motion.swap(level)
    }
}

@Composable
private fun RouteContent(route: Route, main: MainViewModel, models: TabModels) {
    when (route) {
        Route.Inbox -> InboxScreen(models.inbox, main)
        Route.Work -> if (LocalSettings.current.simple) ReportsScreen(models.reports, main) else WorkScreen(models.work, main)
        Route.Dashboard -> DashboardScreen(models.inbox, main)
        Route.Pulls -> PullsScreen(models.pulls, main)
        Route.ActionsHub -> ActionsHubScreen(models.inbox, main)
        Route.Settings -> SettingsScreen(main)
        is Route.SettingsPage -> SettingsPageScreen(main, route.page)
        is Route.Screen -> {
            val repo = route.path.firstOrNull()?.takeIf { io.github.professorengineergit.tentako.core.GitHubLinks.isRepository(it) }
            androidx.compose.runtime.CompositionLocalProvider(LocalMarkdownRepository provides repo) {
                Features.byId(route.feature)?.Screen(route.path, main) ?: ComingSoon(main)
            }
        }
        is Route.Thread -> {
            val detail: DetailViewModel = viewModel(key = "thread:${route.repository}#${route.number}") {
                DetailViewModel(route.repository, route.number, route.title)
            }
            androidx.compose.runtime.CompositionLocalProvider(LocalMarkdownRepository provides route.repository) { DetailScreen(detail, main, route.comment) }
        }
    }
}
