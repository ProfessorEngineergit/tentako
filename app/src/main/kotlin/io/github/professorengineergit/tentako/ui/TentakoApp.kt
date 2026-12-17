package io.github.professorengineergit.tentako.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.Alignment
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.NavKind
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.Tabs
import io.github.professorengineergit.tentako.features.Features
import io.github.professorengineergit.tentako.openWeb

@Composable
fun TentakoApp(main: MainViewModel) {
    val settings by AppGraph.settings.state.collectAsStateWithLifecycle()
    val session by main.session.collectAsStateWithLifecycle()
    val context = LocalContext.current

    TentakoTheme(settings) {
        val colors = MaterialTheme.colorScheme
        LaunchedEffect(main.webLink) {
            main.webLink?.let {
                openWeb(context, it, colors.surfaceContainer.toArgb(), colors.surfaceContainer.toArgb())
                main.webLink = null
            }
        }
        val snackbar = remember { SnackbarHostState() }
        val resources = LocalResources.current
        LaunchedEffect(resources) {
            Snacks.flow.collect { snack ->
                val text = snack.quantity?.let { resources.getQuantityString(snack.text, it, it, *snack.args.toTypedArray()) }
                    ?: resources.getString(snack.text, *snack.args.toTypedArray())
                val result = snackbar.showSnackbar(
                    message = text,
                    actionLabel = snack.action?.let(resources::getString),
                    duration = if (snack.action != null) SnackbarDuration.Long else SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) snack.onAction?.invoke()
            }
        }
        // Links inside Markdown go through the same router as every other link.
        val links = remember(main) {
            object : UriHandler {
                override fun openUri(uri: String) = main.openLink(uri)
            }
        }

        CompositionLocalProvider(LocalUriHandler provides links) {
            val welcomed by Onboarding.welcomed.collectAsStateWithLifecycle()
            val setupDone by Onboarding.setupDone.collectAsStateWithLifecycle()
            if (session == Session.Kind.SIGNED_OUT) {
                Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
                    if (!welcomed) WelcomeScreen(Onboarding::finishWelcome, Modifier.padding(padding))
                    else SignInScreen(main, Modifier.padding(padding))
                }
                return@CompositionLocalProvider
            }
            if (!setupDone) {
                Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
                    SetupScreen(Onboarding::finishSetup, Modifier.padding(padding))
                }
                return@CompositionLocalProvider
            }
            MainFrame(main, snackbar)
            if (main.arranging) TabArranger(main)
            if (main.layoutSheet) LayoutSheet(main)
            LinkMenuSheet(main)
            AccountSheet(main)
            AddAccountScreen(main)
        }
    }
}

/** View models of the main tabs, created once and shared by the layouts. */
private class TabModels(val inbox: InboxViewModel, val work: WorkViewModel, val pulls: PullsViewModel)

/**
 * The frame around the screens: tabs in a bar, rail, top row or drawer depending on the layout
 * and window, and one or two panes of content.
 */
@Composable
private fun MainFrame(main: MainViewModel, snackbar: SnackbarHostState) {
    val settings = LocalSettings.current
    val models = TabModels(viewModel { InboxViewModel() }, viewModel { WorkViewModel() }, viewModel { PullsViewModel() })
    val inboxState by models.inbox.state.collectAsStateWithLifecycle()
    val top = main.stack.last()
    BackHandler(enabled = main.stack.size > 1) { main.back() }
    BackHandler(enabled = main.drawerOpen) { main.drawerOpen = false }

    val window = LocalWindowInfo.current.containerSize
    val (width, height) = with(LocalDensity.current) { window.width.toDp().value.toInt() to window.height.toDp().value.toInt() }
    val nav = Tabs.navigation(settings.layout, width, height)
    // The rail takes about 80dp; two panes need room beyond that.
    val twoPane = Tabs.twoPane(width - if (nav == NavKind.RAIL) 80 else 0)
    SideEffect { main.twoPane = twoPane }

    val tabs = tabSpecs(Tabs.visible(settings.layout, settings.tabs), inboxState.unread)
    val selected = main.stack.first().tabId
    val select = { tab: TabSpec -> if (main.stack.size == 1 && selected == tab.id) Unit else main.selectTab(tab.route) }
    val openSheet = { main.arranging = true }

    val frame = @Composable {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            contentWindowInsets = WindowInsets(0),
            topBar = {
                BarVisibility(nav == NavKind.TOP_TABS && top.isTab, fromTop = true) {
                    TopTabs(tabs, selected, settings.tabLabels, select, openSheet)
                }
            },
            bottomBar = {
                BarVisibility(nav == NavKind.BAR && top.isTab, fromTop = false) {
                    TabBar(tabs, selected, settings.tabLabels, select, openSheet)
                }
            },
        ) { padding ->
            // Bars added here already cover the system bars; screens inside must not pad again.
            Row(Modifier.padding(padding).consumeWindowInsets(padding)) {
                if (nav == NavKind.RAIL) TabRail(tabs, selected, settings.tabLabels, select, openSheet)
                val content = if (nav == NavKind.RAIL) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier
                Box(Modifier.weight(1f).then(content)) { Screens(main, models, twoPane, tabs.map { it.id }) }
            }
        }
    }

    if (nav == NavKind.DRAWER) {
        val drawer = rememberDrawerState(DrawerValue.Closed)
        LaunchedEffect(main.drawerOpen) { if (main.drawerOpen) drawer.open() else drawer.close() }
        LaunchedEffect(drawer) { snapshotFlow { drawer.currentValue }.collect { main.drawerOpen = it == DrawerValue.Open } }
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = drawer.isOpen || top.isTab,
            drawerContent = {
                ModalDrawerSheet {
                    DrawerTabs(tabs, selected, onSelect = select, onLayout = { main.drawerOpen = false; main.layoutSheet = true })
                }
            },
        ) { frame() }
    } else {
        frame()
    }
}

/** Tab bars slide away when a screen opens on top and come back with the tab. */
@Composable
private fun BarVisibility(visible: Boolean, fromTop: Boolean, content: @Composable () -> Unit) {
    val level = LocalSettings.current.motion
    if (level == MotionLevel.OFF) {
        if (visible) content()
        return
    }
    val full = level == MotionLevel.FULL
    AnimatedVisibility(
        visible = visible,
        enter = (if (full) expandVertically(Motion.sizeSpring, expandFrom = if (fromTop) Alignment.Top else Alignment.Bottom) else EnterTransition.None) + fadeIn(),
        exit = (if (full) shrinkVertically(Motion.sizeSpring, shrinkTowards = if (fromTop) Alignment.Top else Alignment.Bottom) else ExitTransition.None) + fadeOut(),
    ) { content() }
}

/**
 * The screens, animated as they change: shared axis between tabs, a container transform from a
 * row into its thread, and list and thread side by side when there is room.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Screens(main: MainViewModel, models: TabModels, twoPane: Boolean, tabOrder: List<io.github.professorengineergit.tentako.data.TabId>) {
    val level = LocalSettings.current.motion
    val panes = panesOf(main.stack, twoPane)
    if (panes != null) {
        val (list, detail) = panes
        Row(Modifier.fillMaxSize()) {
            AnimatedContent(list, transitionSpec = { Motion.swap(level) }, label = "listPane", modifier = Modifier.weight(0.42f)) { route ->
                RouteContent(route, main, models)
            }
            VerticalDivider()
            AnimatedContent(detail, transitionSpec = { Motion.swap(level) }, label = "detailPane", modifier = Modifier.weight(0.58f)) { route ->
                if (route == null) {
                    EmptyState(TentakoIcons.Inbox, stringResource(R.string.pane_empty), stringResource(R.string.pane_empty_text))
                } else {
                    RouteContent(route, main, models)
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
                    RouteContent(route, main, models)
                }
            }
        }
    }
}

/** Rows of these lists carry the keys a thread can grow out of. */
private fun hasSharedRows(route: Route) = route == Route.Inbox || route == Route.Dashboard || route == Route.Pulls

private fun AnimatedContentTransitionScope<List<Route>>.screenTransition(
    level: MotionLevel,
    tabOrder: List<io.github.professorengineergit.tentako.data.TabId>,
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
        Route.Work -> WorkScreen(models.work, main)
        Route.Dashboard -> DashboardScreen(models.inbox, main)
        Route.Pulls -> PullsScreen(models.pulls, main)
        Route.ActionsHub -> ActionsHubScreen(models.inbox, main)
        Route.Settings -> SettingsScreen(main)
        is Route.SettingsPage -> SettingsPageScreen(main, route.page)
        is Route.Screen -> Features.byId(route.feature)?.Screen(route.path, main) ?: ComingSoon(main)
        is Route.Thread -> {
            val detail: DetailViewModel = viewModel(key = "thread:${route.repository}#${route.number}") {
                DetailViewModel(route.repository, route.number, route.title)
            }
            DetailScreen(detail, main)
        }
    }
}
