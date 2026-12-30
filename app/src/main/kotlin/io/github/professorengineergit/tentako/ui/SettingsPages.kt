package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale
import io.github.professorengineergit.tentako.features.translate.Translators
import io.github.professorengineergit.tentako.data.withQuietHours
import io.github.professorengineergit.tentako.data.quietHours
import io.github.professorengineergit.tentako.data.Tabs
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.LayoutMode
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import io.github.professorengineergit.tentako.features.repos.StarsSource
import io.github.professorengineergit.tentako.features.repos.StarList
import io.github.professorengineergit.tentako.background.StarredReleases
import io.github.professorengineergit.tentako.background.ReleaseWatch
import io.github.professorengineergit.tentako.background.ReleaseSettings
import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.background.BackgroundState
import io.github.professorengineergit.tentako.background.BackgroundSync
import io.github.professorengineergit.tentako.background.Notifier
import io.github.professorengineergit.tentako.background.ReasonGroup
import io.github.professorengineergit.tentako.background.checkNow
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.data.Accent
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.CornerStyle
import io.github.professorengineergit.tentako.data.DateStyle
import io.github.professorengineergit.tentako.data.Grouping
import io.github.professorengineergit.tentako.data.ImageMode
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.Palette
import io.github.professorengineergit.tentako.data.RowDensity
import io.github.professorengineergit.tentako.data.Settings
import io.github.professorengineergit.tentako.data.SwipeAction
import io.github.professorengineergit.tentako.data.TEXT_SCALES
import io.github.professorengineergit.tentako.data.TEXT_SCALE_STEP
import io.github.professorengineergit.tentako.data.ThemeMode
import io.github.professorengineergit.tentako.data.WebMode
import io.github.professorengineergit.tentako.data.snapTextScale
import kotlin.math.roundToInt

@Composable
private fun settingsState(): Pair<Settings, ((Settings) -> Settings) -> Unit> {
    val settings by AppGraph.settings.state.collectAsStateWithLifecycle()
    return settings to AppGraph.settings::update
}

@Composable
internal fun AppearancePage() {
    val (s, set) = settingsState()
    AppearancePreview(s)
    SettingsGroup {
        row("theme") {
            SegmentRow(stringResource(R.string.set_theme), null, s.theme, ThemeMode.entries, { stringResource(themeShort(it)) }) { v -> set { it.copy(theme = v) } }
        }
        row("palette") { PalettePicker(s) { v -> set { it.copy(palette = v) } } }
        row("accent") { AccentPicker(s) { v -> set { it.copy(accent = v) } } }
        row("pureBlack") {
            ToggleRow(stringResource(R.string.set_pure_black), stringResource(R.string.set_pure_black_summary), s.pureBlack) { v -> set { it.copy(pureBlack = v) } }
        }
    }
    SettingsGroup(title = stringResource(R.string.settings_header_layout)) {
        row("corners") {
            SegmentRow(stringResource(R.string.set_corners), null, s.corners, CornerStyle.entries, { stringResource(cornerText(it)) }) { v -> set { it.copy(corners = v) } }
        }
        row("density") {
            SegmentRow(stringResource(R.string.set_density), stringResource(R.string.set_density_summary), s.density, RowDensity.entries, {
                stringResource(if (it == RowDensity.COMPACT) R.string.density_compact else R.string.density_comfortable)
            }) { v -> set { it.copy(density = v) } }
        }
        row("dates") {
            SegmentRow(stringResource(R.string.set_dates), stringResource(dateLong(s.dates)), s.dates, DateStyle.entries, { stringResource(dateShort(it)) }) { v -> set { it.copy(dates = v) } }
        }
        row("language") { LanguageRow() }
    }
}

@Composable
private fun LanguageRow() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as? android.app.Activity ?: return
    val current = remember { io.github.professorengineergit.tentako.data.AppLanguage.current(context) }
    val system = stringResource(R.string.set_language_system)
    ChoiceRow(
        stringResource(R.string.set_language), current, io.github.professorengineergit.tentako.data.AppLanguage.options.map { it.first },
        { tag -> io.github.professorengineergit.tentako.data.AppLanguage.options.first { it.first == tag }.second.ifEmpty { system } },
    ) { tag -> if (tag != current) io.github.professorengineergit.tentako.data.AppLanguage.set(activity, tag) }
}

@Composable
private fun PalettePicker(s: Settings, onSelect: (Palette) -> Unit) {
    val dark = isDark(s, isSystemInDarkTheme())
    val palettes = Palette.entries.filter { it != Palette.WALLPAPER || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }
    androidx.compose.foundation.layout.Column(Modifier.padding(vertical = 12.dp)) {
        Text(stringResource(R.string.set_palette), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp))
        // two rows, the most popular first. a thin bar shows up when something lies beyond the edge
        val scroll = rememberScrollState()
        var viewport by remember { mutableIntStateOf(0) }
        Column(Modifier.fillMaxWidth().onSizeChanged { viewport = it.width }) {
            Column(Modifier.fadingEdges(scroll).horizontalScroll(scroll).padding(horizontal = 14.dp, vertical = 6.dp)) {
                listOf(0, 1).forEach { row ->
                    Row {
                        palettes.filterIndexed { i, _ -> i % 2 == row }.forEach { palette ->
                            val scheme = paletteScheme(palette, dark)
                            Swatch(listOf(scheme.primary, scheme.secondaryContainer, scheme.tertiary), stringResource(paletteText(palette)), palette == s.shownPalette, width = 84.dp) { onSelect(palette) }
                        }
                    }
                }
            }
            if (scroll.maxValue > 0 && viewport > 0) {
                val track = viewport - with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
                val thumb = track * viewport / (viewport + scroll.maxValue)
                val offset = (track - thumb) * scroll.value / scroll.maxValue
                val density = androidx.compose.ui.platform.LocalDensity.current
                androidx.compose.foundation.layout.Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(4.dp).clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    androidx.compose.foundation.layout.Box(
                        Modifier.offset(x = with(density) { offset.toDp() }).width(with(density) { thumb.toDp() }).fillMaxHeight()
                            .clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
    }
}

@Composable
private fun AccentPicker(s: Settings, onSelect: (Accent) -> Unit) {
    val dark = isDark(s, isSystemInDarkTheme())
    val base = paletteScheme(s.palette, dark)
    androidx.compose.foundation.layout.Column(Modifier.padding(vertical = 12.dp)) {
        Text(stringResource(R.string.set_accent), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp))
        Text(
            stringResource(R.string.set_accent_summary), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp),
        )
        val scroll = rememberScrollState()
        Row(Modifier.fadingEdges(scroll).horizontalScroll(scroll).padding(horizontal = 14.dp, vertical = 6.dp)) {
            Accent.entries.forEach { accent ->
                val color = if (accent == Accent.PALETTE) base.primary else androidx.compose.ui.graphics.Color(if (dark) accent.dark else accent.light)
                Swatch(listOf(color), stringResource(accentText(accent)), accent == s.accent) { onSelect(accent) }
            }
        }
    }
}

@Composable
internal fun TextPage() {
    val (s, set) = settingsState()
    val systemOff = systemAnimatorScale() <= 0f
    TextPreview()
    SettingsGroup(title = stringResource(R.string.settings_header_text)) {
        row("textScale") {
            val steps = ((TEXT_SCALES.endInclusive - TEXT_SCALES.start) / TEXT_SCALE_STEP).roundToInt() - 1
            SliderRow(
                stringResource(R.string.set_text_scale), stringResource(R.string.percent, (s.textScale * 100).roundToInt()),
                s.textScale, TEXT_SCALES, steps,
            ) { v -> set { it.copy(textScale = snapTextScale(v)) } }
        }
        if (s.textScale != 1f) {
            row { NavRow(stringResource(R.string.set_text_scale_reset), null, trailing = null) { set { it.copy(textScale = 1f) } } }
        }
    }
    SettingsNote(stringResource(R.string.set_text_scale_note))
    SettingsGroup(title = stringResource(R.string.settings_header_motion)) {
        row("motion") {
            SegmentRow(
                stringResource(R.string.set_motion), stringResource(if (systemOff) R.string.set_motion_system_off else R.string.set_motion_summary),
                s.motion, MotionLevel.entries, { stringResource(motionText(it)) },
            ) { v -> set { it.copy(motion = v) } }
        }
        row("haptics") {
            ToggleRow(stringResource(R.string.set_haptics), stringResource(R.string.set_haptics_summary), s.haptics) { v -> set { it.copy(haptics = v) } }
        }
    }
}

@Composable
internal fun GeneralPage(main: MainViewModel) {
    val (s, set) = settingsState()
    SettingsGroup(title = stringResource(R.string.settings_header_start)) {
        row("view") {
            SegmentRow(
                stringResource(R.string.set_view), stringResource(if (s.simple) R.string.view_simple_text else R.string.view_all_text), s.simple, listOf(true, false),
                { stringResource(if (it) R.string.view_simple else R.string.view_all) },
            ) { main.setSimple(it) }
        }
        if (!s.simple) row("layout") {
            val tabs = Tabs.visible(s.layout, s.tabs).map { stringResource(tabLabel(it)) }
            NavRow(stringResource(R.string.layout_title), stringResource(R.string.set_layout_now, stringResource(layoutName(s.layout)), tabs.joinToString(stringResource(R.string.set_layout_comma)))) { main.layoutSheet = true }
        }
        if (!s.simple) row("startTab") {
            // this layout has a start of its own
            if (s.layout == LayoutMode.MAINTAINER) NavRow(stringResource(R.string.set_start), stringResource(R.string.set_start_fixed), trailing = null) { main.layoutSheet = true }
            else ChoiceRow(stringResource(R.string.set_start), Tabs.start(s.layout, s.tabs, s.startTab), Tabs.visible(s.layout, s.tabs), { stringResource(tabLabel(it)) }) { v ->
                set { it.copy(startTab = v) }
            }
        }
    }
    SettingsGroup(title = stringResource(R.string.settings_header_confirm)) {
        row("confirmBulk") {
            ToggleRow(stringResource(R.string.set_confirm_bulk), stringResource(R.string.set_confirm_bulk_summary), s.confirmBulk) { v -> set { it.copy(confirmBulk = v) } }
        }
        row("confirmSend") {
            ToggleRow(stringResource(R.string.set_confirm_send), stringResource(R.string.set_confirm_send_summary), s.confirmSend) { v -> set { it.copy(confirmSend = v) } }
        }
        row("undo") { UndoRow(s, set) }
    }
    SettingsGroup(title = stringResource(R.string.settings_header_privacy)) {
        row("appLock") {
            val context = androidx.compose.ui.platform.LocalContext.current
            val available = androidx.compose.runtime.remember { AppLock.available(context) }
            ToggleRow(
                stringResource(R.string.set_app_lock),
                stringResource(if (available) R.string.set_app_lock_summary else R.string.set_app_lock_unavailable),
                s.appLock && available,
            ) { v ->
                if (available) {
                    if (v) AppLock.switchedOn()
                    set { it.copy(appLock = v) }
                }
            }
        }
    }
    SettingsNote(stringResource(R.string.set_confirm_note))
    SettingsGroup(title = stringResource(R.string.settings_header_copilot)) {
        row("copilot") {
            ToggleRow(stringResource(R.string.set_copilot), stringResource(R.string.set_copilot_summary), s.copilot) { v -> set { it.copy(copilot = v) } }
        }
    }
}

@Composable
private fun UndoRow(s: Settings, set: ((Settings) -> Settings) -> Unit) =
    SegmentRow(stringResource(R.string.set_undo), stringResource(R.string.set_undo_summary), s.undoSeconds, listOf(0, 5, 10, 20), {
        if (it == 0) stringResource(R.string.undo_off_short) else stringResource(R.string.seconds_short, it)
    }) { v -> set { it.copy(undoSeconds = v) } }

@Composable
internal fun InboxPage() {
    val (s, set) = settingsState()
    SettingsGroup(title = stringResource(R.string.settings_header_list)) {
        row("showRead") {
            ToggleRow(stringResource(R.string.set_show_read), stringResource(R.string.set_show_read_summary), s.showRead) { v -> set { it.copy(showRead = v) } }
        }
        row("grouping") {
            ChoiceRow(stringResource(R.string.set_grouping), s.grouping, Grouping.entries, { stringResource(groupingText(it)) }) { v -> set { it.copy(grouping = v) } }
        }
        row("openMarksRead") {
            ToggleRow(stringResource(R.string.set_open_marks_read), null, s.openMarksRead) { v -> set { it.copy(openMarksRead = v) } }
        }
        row("combinedInbox") {
            ToggleRow(stringResource(R.string.set_combined_inbox), stringResource(R.string.set_combined_inbox_summary), s.combinedInbox) { v -> set { it.copy(combinedInbox = v) } }
        }
    }
    SettingsGroup(title = stringResource(R.string.header_swipe)) {
        row("swipeRight") {
            SegmentRow(stringResource(R.string.set_swipe_right), null, s.swipeRight, SwipeAction.entries, { stringResource(swipeText(it)) }) { v -> set { it.copy(swipeRight = v) } }
        }
        row("swipeLeft") {
            SegmentRow(stringResource(R.string.set_swipe_left), null, s.swipeLeft, SwipeAction.entries, { stringResource(swipeText(it)) }) { v -> set { it.copy(swipeLeft = v) } }
        }
    }
    SettingsGroup(title = stringResource(R.string.header_swipe_look)) {
        row("swipeLook") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                SwipePreview(SwipePalettes[s.swipeLeft] ?: SwipePalettes.getValue(SwipeAction.READ))
                Text(
                    stringResource(R.string.set_swipe_preview_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        row("swipeCrumble") {
            SliderRow(stringResource(R.string.set_swipe_crumble), percent(s.swipeCrumble), s.swipeCrumble, 0f..1f, 0) { v -> set { it.copy(swipeCrumble = v) } }
        }
        row("swipeBlend") {
            SliderRow(stringResource(R.string.set_swipe_blend), percent(s.swipeBlend), s.swipeBlend, 0f..1f, 0) { v -> set { it.copy(swipeBlend = v) } }
        }
        row("swipeReach") {
            SliderRow(stringResource(R.string.set_swipe_reach), percent(s.swipeReach), s.swipeReach, 0f..1f, 0) { v -> set { it.copy(swipeReach = v) } }
        }
        row("swipeSway") {
            SliderRow(stringResource(R.string.set_swipe_sway), percent(s.swipeSway), s.swipeSway, 0f..1f, 0) { v -> set { it.copy(swipeSway = v) } }
        }
        row("swipeLookReset") {
            val d = io.github.professorengineergit.tentako.data.Settings()
            androidx.compose.material3.TextButton(
                { set { it.copy(swipeCrumble = d.swipeCrumble, swipeBlend = d.swipeBlend, swipeReach = d.swipeReach, swipeSway = d.swipeSway) } },
                Modifier.padding(horizontal = 8.dp),
            ) { Text(stringResource(R.string.set_swipe_look_reset)) }
        }
    }
}

@Composable
internal fun ReadingPage() {
    val (s, set) = settingsState()
    val context = LocalContext.current
    SettingsGroup(title = stringResource(R.string.settings_header_images)) {
        row("images") {
            ChoiceRow(stringResource(R.string.set_images), s.images, ImageMode.entries, { stringResource(imageText(it)) }) { v -> set { it.copy(images = v) } }
        }
    }
    SettingsNote(stringResource(R.string.set_images_note))
    SettingsGroup {
        row("toTop") {
            ToggleRow(stringResource(R.string.set_to_top), stringResource(R.string.set_to_top_summary), s.toTop) { v -> set { it.copy(toTop = v) } }
        }
    }
    TranslateSettings(s, set)
    SettingsGroup(title = stringResource(R.string.header_links)) {
        row("linksInApp") {
            ToggleRow(stringResource(R.string.set_links_in_app), stringResource(R.string.set_links_in_app_summary), s.linksInApp) { v -> set { it.copy(linksInApp = v) } }
        }
        row("web") {
            ChoiceRow(stringResource(R.string.set_web), s.web, WebMode.entries, {
                stringResource(if (it == WebMode.BROWSER) R.string.web_browser else R.string.web_in_app)
            }) { v -> set { it.copy(web = v) } }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            row("openByDefault") {
                val owner = rememberLinkOwner()
                NavRow(
                    stringResource(R.string.set_open_by_default),
                    stringResource(when (owner) { LinkOwner.TENTAKO -> R.string.links_on; LinkOwner.GITHUB_APP -> R.string.links_theirs; LinkOwner.NOBODY -> R.string.links_free }),
                ) { LinkDefault.openSettings(context, owner) }
            }
        }
    }
    SettingsNote(stringResource(R.string.links_two_factor))
}

@Composable
private fun TranslateSettings(s: Settings, set: ((Settings) -> Settings) -> Unit) {
    val context = LocalContext.current
    // read again on the way back from the store
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { resumed++; onPauseOrDispose {} }
    val apps = remember(resumed) { Translators.installed(context) }
    val app = Translators.choose(apps, s.translateWith)
    val links = androidx.compose.ui.platform.LocalUriHandler.current
    SettingsGroup(title = stringResource(R.string.settings_header_translate)) {
        row("translate") {
            ToggleRow(stringResource(R.string.set_translate), stringResource(R.string.set_translate_summary), s.translate) { v -> set { it.copy(translate = v) } }
        }
        if (s.translate && apps.isNotEmpty()) row("translateWith") {
            ChoiceRow(stringResource(R.string.set_translate_with), app, apps, { it?.label ?: stringResource(R.string.set_translate_none) }) { v -> set { it.copy(translateWith = v?.packageName.orEmpty()) } }
        }
        if (s.translate && app?.inPlace == true) row("translateInto") {
            val here = LocalConfiguration.current.locales[0]
            val names = remember(here) { Translators.languages.sortedBy { Locale.forLanguageTag(it).getDisplayLanguage(here).lowercase(here) } }
            ChoiceRow(stringResource(R.string.set_translate_into), s.translateInto, listOf("") + names, {
                if (it.isEmpty()) stringResource(R.string.set_translate_into_app) else Locale.forLanguageTag(it).getDisplayLanguage(here).replaceFirstChar { c -> c.titlecase(here) }
            }) { v -> set { it.copy(translateInto = v) } }
        }
        if (s.translate && apps.none { it.inPlace }) row("translateGet") {
            NavRow(stringResource(R.string.translate_get), stringResource(R.string.translate_get_text)) { links.openUri(Translators.OFFLINE_PAGE) }
        }
    }
    if (s.translate) SettingsNote(stringResource(if (app == null || app.inPlace) R.string.translate_note_offline else R.string.translate_note_other, app?.label.orEmpty()))
}

@Composable
internal fun NotificationsPage() {
    val (s, set) = settingsState()
    val context = LocalContext.current
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    val accounts by AppGraph.session.accounts.collectAsStateWithLifecycle()
    // android stops asking after two refusals and answers no by itself, then only its own page helps
    val mayExplain = { (context as? android.app.Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true }
    var explained by rememberSaveable { mutableStateOf(false) }
    var tapped by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) {
            if (tapped && !explained && !mayExplain()) context.startActivity(appNotificationSettings(context))
            else Snacks.show(Snack(R.string.permission_denied))
        }
    }
    val ask = { byRow: Boolean ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            explained = mayExplain(); tapped = byRow
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    // re-read when coming back from system settings
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { resumed++; onPauseOrDispose {} }
    val canPost = remember(resumed) { Notifier(context).canPost() }
    val batteryFree = remember(resumed) { context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true }
    val lastCheck = remember(resumed, accounts) { accounts.maxOfOrNull { BackgroundState(context, it).lastCheck } ?: 0 }
    SettingsGroup(title = stringResource(R.string.settings_header_status)) {
        row("status_permission") {
            if (canPost) NavRow(stringResource(R.string.set_status_allowed), stringResource(R.string.set_status_allowed_text)) { context.startActivity(appNotificationSettings(context)) }
            else NavRow(stringResource(R.string.set_status_blocked), stringResource(R.string.set_status_blocked_text)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ask(true)
                else context.startActivity(appNotificationSettings(context))
            }
        }
        row("status_last") {
            InfoRow(
                stringResource(R.string.set_status_last),
                when {
                    s.backgroundMinutes <= 0 -> stringResource(R.string.set_status_off)
                    lastCheck <= 0 -> stringResource(R.string.set_status_never)
                    else -> timeText(lastCheck)
                },
            )
        }
        if (!batteryFree && s.backgroundMinutes > 0 && session == Session.Kind.ACCOUNT) row("status_battery") {
            NavRow(stringResource(R.string.set_status_battery), stringResource(R.string.set_status_battery_text)) {
                io.github.professorengineergit.tentako.background.Battery.ask(context)
            }
        }
        row("status_check") {
            NavRow(stringResource(R.string.set_status_check), stringResource(R.string.set_status_check_text), trailing = null) {
                BackgroundSync.checkNow(context)
                Snacks.show(Snack(R.string.set_status_checking))
            }
        }
        row("status_test") {
            NavRow(stringResource(R.string.set_status_test), null, trailing = null) {
                if (canPost) Notifier(context).test() else Snacks.show(Snack(R.string.set_status_blocked))
            }
        }
    }
    SettingsGroup(title = stringResource(R.string.settings_header_checking)) {
        row("interval") {
            ChoiceRow(stringResource(R.string.set_interval), s.backgroundMinutes, listOf(0, 5, 15, 30, 60, 180), {
                if (it == 0) stringResource(R.string.interval_off) else pluralStringResource(R.plurals.interval_minutes, it, it)
            }) { v ->
                set { it.copy(backgroundMinutes = v) }
                if (asksForNotifications(v, AppGraph.session.demo, AppGraph.session.guest, canPost)) ask(false)
            }
        }
        row("unmetered") {
            ToggleRow(stringResource(R.string.set_unmetered), stringResource(R.string.set_unmetered_summary), s.onlyUnmetered) { v -> set { it.copy(onlyUnmetered = v) } }
        }
    }
    SettingsNote(stringResource(R.string.set_interval_note))
    SettingsGroup(title = stringResource(R.string.header_notify_about)) {
        Reason.entries.forEach { reason ->
            row("reason_${reason.name}") {
                ToggleRow(stringResource(reasonText(reason)), null, reason in s.notifyReasons) { on ->
                    set { it.copy(notifyReasons = if (on) it.notifyReasons + reason else it.notifyReasons - reason) }
                }
            }
        }
        row("notifyOwnRepos") {
            ToggleRow(stringResource(R.string.set_own_repos), stringResource(R.string.set_own_repos_summary), s.notifyOwnRepos) { v -> set { it.copy(notifyOwnRepos = v) } }
        }
        row("quietBots") {
            ToggleRow(stringResource(R.string.set_quiet_bots), stringResource(R.string.set_quiet_bots_summary), s.quietBots) { v -> set { it.copy(quietBots = v) } }
        }
    }
    ReleaseGroup { if (!canPost) ask(false) }
    SettingsGroup(title = stringResource(R.string.settings_header_quiet)) {
        row("quietHours") {
            ToggleRow(stringResource(R.string.settings_header_quiet), stringResource(R.string.set_quiet_hours_summary), s.quietHours) { v -> set { it.withQuietHours(v) } }
        }
        if (s.quietHours) {
            // the same hour twice would switch them off
            val hours = (0..23).toList()
            row("quietFrom") { ChoiceRow(stringResource(R.string.set_quiet_from), s.quietFrom, hours - s.quietUntil, { "%02d:00".format(it) }) { v -> set { it.copy(quietFrom = v) } } }
            row("quietUntil") { ChoiceRow(stringResource(R.string.set_quiet_until), s.quietUntil, hours - s.quietFrom, { "%02d:00".format(it) }) { v -> set { it.copy(quietUntil = v) } } }
        }
    }
    SettingsGroup(title = stringResource(R.string.settings_header_channels)) {
        ReasonGroup.entries.forEach { group ->
            row("channel_${group.name}") {
                NavRow(stringResource(channelText(group)), stringResource(R.string.set_channel_summary)) { openChannel(context, "threads_" + group.name.lowercase()) }
            }
        }
        row("channel_releases") {
            NavRow(stringResource(R.string.rel_channel), stringResource(R.string.set_channel_summary)) { openChannel(context, Notifier.RELEASE_CHANNEL) }
        }
        row("systemNotifications") {
            NavRow(stringResource(R.string.set_system_notifications), stringResource(R.string.set_system_notifications_summary)) {
                context.startActivity(appNotificationSettings(context))
            }
        }
    }
}

/** releases of starred and picked repositories */
@Composable
private fun ReleaseGroup(askPermission: () -> Unit) {
    val watch by ReleaseWatch.state.collectAsStateWithLifecycle()
    var lists by remember { mutableStateOf<List<StarList>?>(null) }
    LaunchedEffect(watch.starred) { if (watch.starred == StarredReleases.LISTS) lists = StarsSource.lists() }
    SettingsGroup(title = stringResource(R.string.rel_header)) {
        row("releases") {
            ChoiceRow(stringResource(R.string.rel_starred), watch.starred, StarredReleases.entries, {
                stringResource(
                    when (it) {
                        StarredReleases.OFF -> R.string.rel_starred_off
                        StarredReleases.ALL -> R.string.rel_starred_all
                        StarredReleases.LISTS -> R.string.rel_starred_lists
                    },
                )
            }) { v ->
                ReleaseWatch.update { it.copy(starred = v) }
                if (v != StarredReleases.OFF) askPermission()
            }
        }
        if (watch.starred == StarredReleases.LISTS) {
            if (lists?.isEmpty() == true) row("releases_none") { InfoRow(stringResource(R.string.rel_lists_none)) }
            lists?.forEach { l ->
                row("releases_list_${l.id}") {
                    ToggleRow(l.name, null, l.id in watch.lists) { on -> ReleaseWatch.update { it.copy(lists = if (on) it.lists + l.id else it.lists - l.id) } }
                }
            }
        }
        watch.repos.sorted().forEach { repo ->
            row("releases_repo_$repo") {
                NavRow(repo, stringResource(R.string.rel_repo_remove), trailing = null) {
                    ReleaseWatch.toggle(repo)
                    Snacks.show(Snack(R.string.rel_off, listOf(repo), R.string.undo) { ReleaseWatch.toggle(repo) })
                }
            }
        }
        if (watch.active) {
            row("releases_pre") { ToggleRow(stringResource(R.string.rel_pre), null, watch.preReleases) { v -> ReleaseWatch.update { it.copy(preReleases = v) } } }
            row("releases_hours") {
                ChoiceRow(stringResource(R.string.rel_hours), watch.hours, ReleaseSettings.HOURS, { pluralStringResource(R.plurals.rel_hours_n, it, it) }) { v -> ReleaseWatch.update { it.copy(hours = v) } }
            }
        }
    }
    SettingsNote(stringResource(R.string.rel_note))
}

/** channels only exist after the first notification, falls back to the app's notification page */
private fun openChannel(context: android.content.Context, id: String) { // same ids as background/Notifier.kt
    val exists = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && NotificationManagerCompat.from(context).getNotificationChannelCompat(id) != null
    val intent = if (exists) {
        Intent(AndroidSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(AndroidSettings.EXTRA_CHANNEL_ID, id)
    } else {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Snacks.show(Snack(R.string.set_channel_missing))
        appNotificationSettings(context)
    }
    context.startActivity(intent)
}

// notification settings page is API 26+; Android 7 gets the app info page
private fun appNotificationSettings(context: android.content.Context): Intent =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))
    }

private fun percent(v: Float) = "${(v * 100).toInt()} %"
