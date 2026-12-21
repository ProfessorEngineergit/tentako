package io.github.professorengineergit.tentako.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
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
import androidx.core.net.toUri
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
import io.github.professorengineergit.tentako.data.StartTab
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
    SettingsGroup(title = stringResource(R.string.settings_header_theme)) {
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
            Column(Modifier.horizontalScroll(scroll).padding(horizontal = 14.dp, vertical = 6.dp)) {
                listOf(0, 1).forEach { row ->
                    Row {
                        palettes.filterIndexed { i, _ -> i % 2 == row }.forEach { palette ->
                            val scheme = paletteScheme(palette, dark)
                            Swatch(listOf(scheme.primary, scheme.secondaryContainer, scheme.tertiary), stringResource(paletteText(palette)), palette == s.palette, width = 84.dp) { onSelect(palette) }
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
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp)) {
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
        row("layout") {
            NavRow(stringResource(R.string.layout_title), stringResource(R.string.set_layout_summary)) { main.layoutSheet = true }
        }
        row("startTab") {
            SegmentRow(stringResource(R.string.set_start), null, s.startTab, StartTab.entries, {
                stringResource(if (it == StartTab.WORK) R.string.tab_work else R.string.tab_inbox)
            }) { v -> set { it.copy(startTab = v) } }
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
            ) { v -> if (available) set { it.copy(appLock = v) } }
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
    SettingsGroup(title = stringResource(R.string.header_behaviour)) {
        row("undo") { UndoRow(s, set) }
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
                NavRow(stringResource(R.string.set_open_by_default), stringResource(R.string.set_open_by_default_summary)) {
                    context.startActivity(Intent(AndroidSettings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, "package:${context.packageName}".toUri()))
                }
            }
        }
    }
}

@Composable
internal fun NotificationsPage() {
    val (s, set) = settingsState()
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Snacks.show(Snack(R.string.permission_denied))
    }
    // re-read when coming back from system settings
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { resumed++; onPauseOrDispose {} }
    val canPost = remember(resumed) { Notifier(context).canPost() }
    val batteryFree = remember(resumed) { context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true }
    val lastCheck = remember(resumed) { BackgroundState(context).lastCheck }
    SettingsGroup(title = stringResource(R.string.settings_header_status)) {
        row("status_permission") {
            if (canPost) InfoRow(stringResource(R.string.set_status_allowed), stringResource(R.string.set_status_allowed_text))
            else NavRow(stringResource(R.string.set_status_blocked), stringResource(R.string.set_status_blocked_text)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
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
        if (!batteryFree && s.backgroundMinutes > 0) row("status_battery") {
            NavRow(stringResource(R.string.set_status_battery), stringResource(R.string.set_status_battery_text)) {
                io.github.professorengineergit.tentako.background.Battery.ask(context)
            }
        }
        row("status_check") {
            NavRow(stringResource(R.string.set_status_check), stringResource(R.string.set_status_check_text)) {
                BackgroundSync.checkNow(context)
                Snacks.show(Snack(R.string.set_status_checking))
            }
        }
        row("status_test") {
            NavRow(stringResource(R.string.set_status_test), null) {
                if (canPost) Notifier(context).test() else Snacks.show(Snack(R.string.set_status_blocked))
            }
        }
    }
    SettingsGroup(title = stringResource(R.string.settings_header_checking)) {
        row("interval") {
            ChoiceRow(stringResource(R.string.set_interval), s.backgroundMinutes, listOf(0, 15, 30, 60, 180), {
                if (it == 0) stringResource(R.string.interval_off) else pluralStringResource(R.plurals.interval_minutes, it, it)
            }) { v ->
                set { it.copy(backgroundMinutes = v) }
                if (v > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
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
    SettingsGroup(title = stringResource(R.string.settings_header_quiet)) {
        val hours = (0..23).toList()
        row("quietFrom") { ChoiceRow(stringResource(R.string.set_quiet_from), s.quietFrom, hours, { "%02d:00".format(it) }) { v -> set { it.copy(quietFrom = v) } } }
        row("quietUntil") { ChoiceRow(stringResource(R.string.set_quiet_until), s.quietUntil, hours, { "%02d:00".format(it) }) { v -> set { it.copy(quietUntil = v) } } }
    }
    SettingsGroup(title = stringResource(R.string.settings_header_channels)) {
        ReasonGroup.entries.forEach { group ->
            row("channel_${group.name}") {
                NavRow(stringResource(channelText(group)), stringResource(R.string.set_channel_summary)) { openChannel(context, group) }
            }
        }
        row("systemNotifications") {
            NavRow(stringResource(R.string.set_system_notifications), stringResource(R.string.set_system_notifications_summary)) {
                context.startActivity(appNotificationSettings(context))
            }
        }
    }
}

/** channels only exist after the first notification, falls back to the app's notification page */
private fun openChannel(context: android.content.Context, group: ReasonGroup) {
    val id = "threads_" + group.name.lowercase() // same ids as background/Notifier.kt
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
