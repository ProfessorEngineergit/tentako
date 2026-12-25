package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.features.recap.RecapCard
import io.github.professorengineergit.tentako.features.people.PeopleFeature
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.AppGraph
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.BuildConfig
import io.github.professorengineergit.tentako.data.Updates
import androidx.compose.foundation.layout.PaddingValues
import io.github.professorengineergit.tentako.data.Tabs
import androidx.compose.runtime.LaunchedEffect
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R

/** key is part of the route, keep it stable */
internal enum class Page(val key: String, @StringRes val title: Int, @StringRes val summary: Int) {
    APPEARANCE("appearance", R.string.settings_appearance, R.string.settings_appearance_summary),
    TEXT("text", R.string.settings_text, R.string.settings_text_summary),
    WINTER("winter", R.string.set_winter, R.string.settings_winter_summary),
    GENERAL("general", R.string.settings_general, R.string.settings_general_summary),
    INBOX("inbox", R.string.settings_inbox, R.string.settings_inbox_summary),
    READING("reading", R.string.settings_reading, R.string.settings_reading_summary),
    NOTIFICATIONS("notifications", R.string.settings_notifications, R.string.settings_notifications_summary),
    WIDGETS("widgets", R.string.settings_widgets, R.string.settings_widgets_summary),
    DATA("data", R.string.settings_data, R.string.settings_data_summary),
    ACCOUNT("account", R.string.settings_account, R.string.settings_account_summary),
    ABOUT("about", R.string.settings_about, R.string.settings_about_summary),
    UPDATES("updates", R.string.settings_updates, R.string.settings_updates_summary),
}

internal fun Page.icon(): ImageVector = when (this) {
    Page.APPEARANCE -> TentakoIcons.Palette
    Page.TEXT -> Icons.Outlined.Create
    Page.WINTER -> TentakoIcons.Snowflake
    Page.GENERAL -> Icons.Outlined.Home
    Page.INBOX -> TentakoIcons.Inbox
    Page.READING -> TentakoIcons.OpenInNew
    Page.NOTIFICATIONS -> Icons.Outlined.Notifications
    Page.WIDGETS -> TentakoIcons.Widgets
    Page.DATA -> TentakoIcons.Storage
    Page.ACCOUNT -> Icons.Outlined.AccountCircle
    Page.ABOUT -> Icons.Outlined.Info
    Page.UPDATES -> TentakoIcons.Release
}

internal enum class AreaSettings(val feature: String, @StringRes val title: Int, @StringRes val summary: Int) {
    ISSUES("issues", R.string.settings_area_issues, R.string.settings_area_issues_summary),
    PULLS("pulls", R.string.settings_area_pulls, R.string.settings_area_pulls_summary),
    ACTIONS("actions", R.string.settings_area_actions, R.string.settings_area_actions_summary),
    REPOS("repos", R.string.settings_area_repos, R.string.settings_area_repos_summary),
    PEOPLE("people", R.string.settings_area_people, R.string.settings_area_people_summary),
    ;

    val route: Route get() = Route.Screen(feature, listOf("settings"))
}

internal fun AreaSettings.icon(): ImageVector = when (this) {
    AreaSettings.ISSUES -> TentakoIcons.IssueOpen
    AreaSettings.PULLS -> TentakoIcons.PullRequest
    AreaSettings.ACTIONS -> TentakoIcons.Checks
    AreaSettings.REPOS -> TentakoIcons.Commit
    AreaSettings.PEOPLE -> Icons.Outlined.Person
}

private val GROUPS: List<Pair<Int, List<Any>>> = listOf(
    R.string.settings_group_look to listOf(Page.APPEARANCE, Page.TEXT, Page.WIDGETS, Page.WINTER),
    R.string.settings_group_use to listOf(Page.GENERAL, Page.INBOX, Page.READING, Page.NOTIFICATIONS),
    R.string.settings_group_areas to AreaSettings.entries,
    R.string.settings_group_app to listOf(Page.DATA, Page.ACCOUNT, Page.ABOUT),
)

/** e.g. "appearance#textScale" */
private fun parse(key: String): Pair<Page, String?> {
    val page = Page.entries.firstOrNull { it.key == key.substringBefore('#') } ?: Page.APPEARANCE
    return page to key.substringAfter('#', "").ifEmpty { null }
}

/** list and page side by side */
@Composable
private fun settingsWide(): Boolean = LocalWindowShape.current.width >= Tabs.TWO_PANE

@Composable
fun SettingsScreen(main: MainViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    val wide = settingsWide()
    // turned to narrow: the page that was next to the list stays on screen
    var wasWide by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(wide) {
        val open = main.settingsPage
        if (wasWide && !wide && open != null) main.navigate(Route.SettingsPage(open))
        wasWide = wide
    }
    val chosen = main.settingsPage ?: Page.APPEARANCE.key
    ScreenScaffold(stringResource(R.string.tab_settings), main) { padding ->
        Box(Modifier.fillMaxSize().underBars(padding)) {
            val open: (Page, String?) -> Unit = { page, focus ->
                val key = page.key + (focus?.let { "#$it" } ?: "")
                if (wide) main.settingsPage = key else main.navigate(Route.SettingsPage(key))
            }
            if (!wide) {
                Overview(query, { query = it }, selected = null, open = open, main = main, modifier = Modifier.fillMaxSize())
            } else {
                Row(Modifier.fillMaxSize()) {
                    val list = (LocalWindowShape.current.width * 2 / 5).coerceIn(280, 380).dp
                    Overview(query, { query = it }, parse(chosen).first, open, main, Modifier.width(list).fillMaxHeight())
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier.weight(1f).fillMaxHeight().padding(end = 16.dp, bottom = LocalCoveredEnd.current + 16.dp),
                    ) {
                        val motion = MaterialTheme.motionScheme
                        AnimatedContent(
                            targetState = chosen,
                            transitionSpec = {
                                fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
                            },
                            label = "settingsPage",
                        ) { key ->
                            val (page, focus) = parse(key)
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                                Text(
                                    stringResource(page.title), style = MaterialTheme.typography.headlineSmall,
                                    modifier = Modifier.padding(start = 28.dp, top = 20.dp),
                                )
                                CompositionLocalProvider(LocalSettingFocus provides focus) { PageContent(page, main) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Overview(
    query: String,
    onQuery: (String) -> Unit,
    selected: Page?,
    open: (Page, String?) -> Unit,
    main: MainViewModel,
    modifier: Modifier,
) {
    Column(modifier) {
        PillField(
            value = query, onValueChange = onQuery,
            placeholder = stringResource(R.string.settings_search),
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) { Icon(Icons.Outlined.Close, stringResource(R.string.settings_search_clear)) }
                }
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        val motion = MaterialTheme.motionScheme
        AnimatedContent(
            targetState = query.isBlank(),
            transitionSpec = {
                fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
            },
            label = "settingsSearch",
        ) { empty ->
            val scroll = rememberScrollState()
            Box {
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = LocalCoveredEnd.current + 24.dp)) {
                    if (empty) Categories(selected, open, main) else Results(query, open, main)
                }
                // slides out below the search field like below any bar
                BarFade(PaddingValues(0.dp)) { (scroll.value / 40f).coerceAtMost(1f) }
            }
        }
    }
}

@Composable
private fun Categories(selected: Page?, open: (Page, String?) -> Unit, main: MainViewModel) {
    val context = LocalContext.current
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    if (session == Session.Kind.ACCOUNT || session == Session.Kind.DEMO) RecapCard(stays = true) { main.navigate(PeopleFeature.screen("recap")) }
    if (remember { Updates.supported(context) }) {
        val newest by Updates.newest.collectAsStateWithLifecycle()
        SettingsGroup {
            row {
                NavRow(
                    stringResource(Page.UPDATES.title), newest?.let { stringResource(R.string.update_title, it) } ?: stringResource(R.string.update_from, BuildConfig.VERSION_NAME),
                    Page.UPDATES.icon(), Page.UPDATES.ordinal, tone = 0, selected = selected == Page.UPDATES,
                ) { open(Page.UPDATES, null) }
            }
        }
    }
    var badge = 0
    GROUPS.forEachIndexed { section, (heading, entries) ->
        val start = badge
        badge += entries.size
        SettingsGroup(title = stringResource(heading)) {
            entries.forEachIndexed { i, entry ->
                row {
                    when (entry) {
                        is Page -> NavRow(
                            stringResource(entry.title), stringResource(entry.summary), entry.icon(), start + i, tone = section, selected = entry == selected,
                        ) { open(entry, null) }
                        is AreaSettings -> NavRow(
                            stringResource(entry.title), stringResource(entry.summary), entry.icon(), start + i, tone = section,
                        ) { main.navigate(entry.route) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Results(query: String, open: (Page, String?) -> Unit, main: MainViewModel) {
    val context = LocalContext.current
    val entries = remember(context) { searchEntries(context) }
    val found = remember(entries, query) { SettingsSearch.search(entries.map { it.entry }, query) }
    if (found.isEmpty()) {
        Box(Modifier.fillMaxWidth().padding(32.dp)) {
            EmptyState(Icons.Outlined.Search, stringResource(R.string.settings_search_none), stringResource(R.string.settings_search_none_text))
        }
        return
    }
    val byId = remember(entries) { entries.associateBy { it.entry.id } }
    SettingsGroup(title = stringResource(R.string.settings_search_results)) {
        found.take(40).forEach { entry ->
            val target = byId.getValue(entry.id)
            row {
                NavRow(entry.title, entry.where, target.icon, target.badge, tone = GROUPS.indexOfFirst { target.target in it.second }.coerceAtLeast(0)) {
                    when (val to = target.target) {
                        is Page -> open(to, target.key)
                        is AreaSettings -> main.navigate(to.route)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}

/** shared by single page and the wide-screen right pane */
@Composable
internal fun PageContent(page: Page, main: MainViewModel) {
    when (page) {
        Page.APPEARANCE -> AppearancePage()
        Page.TEXT -> TextPage()
        Page.WINTER -> WinterPage(main)
        Page.GENERAL -> GeneralPage(main)
        Page.INBOX -> InboxPage()
        Page.READING -> ReadingPage()
        Page.NOTIFICATIONS -> NotificationsPage()
        Page.WIDGETS -> WidgetsPage()
        Page.DATA -> DataPage()
        Page.ACCOUNT -> AccountPage(main)
        Page.ABOUT -> AboutPage(main)
        Page.UPDATES -> UpdatesPage(main)
    }
}

@Composable
fun SettingsPageScreen(main: MainViewModel, key: String) {
    val (page, focus) = parse(key)
    // turned to wide: back to the list, with this page next to it
    val wide = settingsWide()
    LaunchedEffect(wide) {
        if (wide && main.stack.size > 1 && main.stack[main.stack.size - 2] == Route.Settings && main.stack.last() == Route.SettingsPage(key)) {
            main.settingsPage = key
            main.back()
        }
    }
    ScreenScaffold(stringResource(page.title), main) { padding ->
        Column(Modifier.fillMaxSize().underBars(padding).verticalScroll(rememberScrollState()).padding(bottom = LocalCoveredEnd.current + 32.dp)) {
            CompositionLocalProvider(LocalSettingFocus provides focus) { PageContent(page, main) }
        }
    }
}
