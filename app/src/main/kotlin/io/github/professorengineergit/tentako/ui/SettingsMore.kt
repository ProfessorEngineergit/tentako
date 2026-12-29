package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.features.repos.repos
import androidx.compose.material3.Button
import io.github.professorengineergit.tentako.data.Updates
import io.github.professorengineergit.tentako.features.issues.IssuesFeature
import io.github.professorengineergit.tentako.features.more.MoreFeature
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import io.github.professorengineergit.tentako.core.Hosts
import android.net.Uri
import io.github.professorengineergit.tentako.background.BackupEvery
import io.github.professorengineergit.tentako.background.AutoBackup
import androidx.compose.runtime.saveable.rememberSaveable
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.BuildConfig
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.background.ReasonGroup
import io.github.professorengineergit.tentako.data.Accent
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.PreloadMode
import io.github.professorengineergit.tentako.data.CornerStyle
import io.github.professorengineergit.tentako.data.DateStyle
import io.github.professorengineergit.tentako.data.Grouping
import io.github.professorengineergit.tentako.data.ImageMode
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.Palette
import io.github.professorengineergit.tentako.data.RowDensity
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.Settings
import io.github.professorengineergit.tentako.data.SettingsBackup
import io.github.professorengineergit.tentako.data.SettingsJson
import io.github.professorengineergit.tentako.data.SwipeAction
import io.github.professorengineergit.tentako.data.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

// Previews

// fake row showing colours, corners, density, dates as currently set
@Composable
internal fun AppearancePreview(s: Settings) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val compact = s.density == RowDensity.COMPACT
    val time = formatTime(context, System.currentTimeMillis() - 2 * 60 * 60 * 1000L, s.dates)
    Surface(
        color = colors.surfaceContainerHigh, shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.preview_label), style = MaterialTheme.typography.labelLarge, color = colors.primary)
            Spacer(Modifier.size(10.dp))
            Surface(color = colors.surface, shape = MaterialTheme.shapes.large) {
                // like a row of the inbox
                Row(
                    Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = if (compact) 8.dp else 14.dp, bottom = if (compact) 8.dp else 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(3.dp).height(if (compact) 28.dp else 40.dp).background(colors.primary, CircleShape))
                    Spacer(Modifier.width(9.dp))
                    Box(Modifier.size(if (compact) 32.dp else 40.dp).background(colors.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(TentakoIcons.PullRequest, null, Modifier.size(20.dp), tint = colors.primary)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.preview_repo), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                            )
                            Text(time, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                        Text(
                            stringResource(R.string.preview_title), fontWeight = FontWeight.SemiBold,
                            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                            maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis,
                        )
                        if (!compact) Text(stringResource(R.string.reason_review), style = MaterialTheme.typography.labelSmall, color = colors.tertiary)
                    }
                }
            }
            Spacer(Modifier.size(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(color = colors.primary, shape = MaterialTheme.shapes.medium) {
                    Text(stringResource(R.string.preview_button), color = colors.onPrimary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
                Surface(color = colors.tertiaryContainer, shape = MaterialTheme.shapes.medium) {
                    Text(stringResource(R.string.preview_label_chip), color = colors.onTertiaryContainer, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
        }
    }
}

// sample text at the app's sizes
@Composable
internal fun TextPreview() {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(stringResource(R.string.preview_label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.preview_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            Text(stringResource(R.string.preview_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// Data, account, about

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DataPage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val limits by AppGraph.limits.state.collectAsStateWithLifecycle()
    val outbox by AppGraph.outbox.state.collectAsStateWithLifecycle()
    var size by remember { mutableStateOf<Long?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDrafts by remember { mutableStateOf(false) }
    val draftBumps by AppGraph.drafts.changes.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { size = withContext(Dispatchers.IO) { AppGraph.cacheBytes() } }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val result = runCatching { SettingsBackup.export(context, uri) }
            busy = false
            result.onSuccess { Snacks.show(Snack(R.string.backup_exported, listOf(it))) }
                .onFailure { Snacks.show(Snack(R.string.backup_export_failed)) }
        }
    }
    val import = settingsImport()
    val auto by AutoBackup.state.collectAsStateWithLifecycle()
    // kept over the file picker, which can push the app out of memory
    var wanted by rememberSaveable { mutableStateOf(BackupEvery.DAY) }
    val autoFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) AppGraph.scope.launch { AutoBackup.use(context.applicationContext, uri, wanted) }
    }
    fun chooseFile(every: BackupEvery) {
        wanted = every
        autoFile.launch("tentako-backup.json")
    }

    SettingsGroup(title = stringResource(R.string.settings_header_storage)) {
        row("cache") {
            NavRow(
                stringResource(R.string.set_cache),
                size?.let { stringResource(R.string.set_cache_summary, Formatter.formatShortFileSize(context, it)) } ?: stringResource(R.string.set_cache_measuring),
                trailing = if (size == null) {
                    { LoadingIndicator(Modifier.size(32.dp)) }
                } else null,
            ) { if (size != null) confirmClear = true }
        }
        row("preload") {
            val settings = LocalSettings.current
            SegmentRow(stringResource(R.string.set_preload), stringResource(when (settings.preload) {
                PreloadMode.SMART -> R.string.set_preload_smart_text
                PreloadMode.WIFI -> R.string.set_preload_wifi_text
                PreloadMode.OFF -> R.string.set_preload_off_text
            }), settings.preload, PreloadMode.entries, {
                stringResource(when (it) {
                    PreloadMode.SMART -> R.string.set_preload_smart
                    PreloadMode.WIFI -> R.string.set_preload_wifi
                    PreloadMode.OFF -> R.string.set_preload_off
                })
            }) { v -> AppGraph.settings.update { it.copy(preload = v) } }
        }
        row("drafts") {
            val any = remember(draftBumps) { AppGraph.drafts.any() }
            NavRow(stringResource(R.string.set_drafts), stringResource(if (any) R.string.set_drafts_summary else R.string.set_drafts_none), trailing = null) { if (any) confirmDrafts = true }
        }
    }
    SettingsGroup(title = stringResource(R.string.settings_header_backup)) {
        row("export") {
            NavRow(stringResource(R.string.backup_export), stringResource(R.string.backup_export_summary), trailing = null) {
                exporter.launch("tentako-settings-${LocalDate.now()}.json")
            }
        }
        row("autobackup") {
            SegmentRow(stringResource(R.string.backup_auto), stringResource(R.string.backup_auto_summary), auto.every, BackupEvery.entries, {
                stringResource(when (it) {
                    BackupEvery.OFF -> R.string.backup_auto_off
                    BackupEvery.DAY -> R.string.backup_auto_day
                    BackupEvery.WEEK -> R.string.backup_auto_week
                    BackupEvery.MONTH -> R.string.backup_auto_month
                })
            }) { v -> if (v == BackupEvery.OFF || auto.file != null) AutoBackup.setEvery(context, v) else chooseFile(v) }
        }
        if (auto.every != BackupEvery.OFF) row {
            NavRow(
                auto.name ?: stringResource(R.string.backup_auto_file),
                if (auto.failed || auto.savedAt == 0L) stringResource(R.string.backup_auto_failed)
                else stringResource(R.string.backup_auto_saved, DateUtils.formatDateTime(context, auto.savedAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)),
                trailing = null,
            ) { chooseFile(auto.every) }
        }
        row("import") {
            NavRow(stringResource(R.string.backup_import), stringResource(R.string.backup_import_summary), trailing = null, onClick = import.pick)
        }
        if (busy || import.busy) row { Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { LoadingIndicator() } }
    }
    SettingsNote(stringResource(R.string.backup_note))
    SettingsGroup(title = stringResource(R.string.header_pending)) {
        val failed = outbox.count { it.error != null }
        row("pending") { InfoRow(if (outbox.isEmpty()) stringResource(R.string.outbox_nothing) else listOfNotNull(
            (outbox.size - failed).takeIf { it > 0 }?.let { pluralStringResource(R.plurals.pending_waiting, it, it) },
            failed.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.pending_refused, it, it) },
        ).joinToString(" · ")) }
        outbox.forEach { item -> row { PendingRow(item) } }
        if (outbox.size > failed) row { NavRow(stringResource(R.string.send_now), null, trailing = null) { AppGraph.scope.launch { AppGraph.outbox.reconnected() } } }
    }
    SettingsGroup(title = stringResource(R.string.header_rate_limits)) {
        if (limits.isEmpty()) row("limits") { InfoRow(stringResource(R.string.rate_unknown)) }
        limits.values.sortedBy { it.resource }.forEach {
            row { InfoRow(it.resource, stringResource(R.string.rate_line, it.remaining, it.limit, clock(context, it.resetAt))) }
        }
    }
    SettingsNote(stringResource(R.string.rate_note))

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.clear_cache_title)) },
            text = { Text(stringResource(R.string.clear_cache_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    size = null
                    scope.launch { size = withContext(Dispatchers.IO) { AppGraph.clearCache(); AppGraph.cacheBytes() } }
                }) { Text(stringResource(R.string.clear)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmDrafts) {
        AlertDialog(
            onDismissRequest = { confirmDrafts = false },
            title = { Text(stringResource(R.string.set_drafts_title)) },
            text = { Text(stringResource(R.string.set_drafts_text)) },
            confirmButton = { TextButton(onClick = { confirmDrafts = false; AppGraph.drafts.clearMine() }) { Text(stringResource(R.string.set_drafts_delete)) } },
            dismissButton = { TextButton(onClick = { confirmDrafts = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

internal class SettingsImport(val busy: Boolean, val pick: () -> Unit)

/** asks for the file and once more before it replaces anything */
@Composable
internal fun settingsImport(): SettingsImport {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var incoming by remember { mutableStateOf<Map<String, Map<String, Any>>?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val result = runCatching { SettingsBackup.read(context, uri) }
            busy = false
            result.onSuccess { files ->
                if (files.isEmpty()) Snacks.show(Snack(R.string.backup_empty)) else incoming = files
            }.onFailure {
                Snacks.show(Snack(if (it is SettingsJson.BadFile) R.string.backup_not_ours else R.string.backup_import_failed))
            }
        }
    }
    incoming?.let { files ->
        val count = files.values.sumOf { it.size }
        AlertDialog(
            onDismissRequest = { incoming = null },
            title = { Text(stringResource(R.string.backup_import_title)) },
            text = { Text(pluralStringResource(R.plurals.backup_import_text, count, count)) },
            confirmButton = {
                TextButton(onClick = {
                    incoming = null
                    SettingsBackup.apply(context, files, AppGraph.settings)
                    Snacks.show(Snack(R.string.backup_imported))
                }) { Text(stringResource(R.string.backup_import_confirm)) }
            },
            dismissButton = { TextButton(onClick = { incoming = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    return SettingsImport(busy) { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
}

@Composable
internal fun AccountPage(main: MainViewModel) {
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    val active by AppGraph.session.active.collectAsStateWithLifecycle()
    val accounts by AppGraph.session.accounts.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf(false) }
    val signedIn = session == Session.Kind.ACCOUNT
    SettingsGroup {
        if (signedIn) row("accounts") { Column { accounts.forEach { AccountRow(main, it, active) } } }
        else row("account") { InfoRow(stringResource(if (session == Session.Kind.DEMO) R.string.account_demo else R.string.account_guest)) }
        row("addAccount") { AddAccountRow(main, first = !signedIn) }
    }
    if (signedIn) SettingsNote(stringResource(R.string.accounts_note))
    if (session == Session.Kind.ACCOUNT || session == Session.Kind.DEMO) {
        androidx.compose.material3.OutlinedButton(
            onClick = { confirm = true },
            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) { Text(stringResource(if (session == Session.Kind.DEMO) R.string.leave_demo else R.string.sign_out)) }
    }
    if (session == Session.Kind.ACCOUNT) SettingsNote(stringResource(R.string.account_note))
    if (confirm) SignOutDialog(main) { confirm = false }
}

@Composable
internal fun SignOutDialog(main: MainViewModel, onDismiss: () -> Unit) {
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    val active by AppGraph.session.active.collectAsStateWithLifecycle()
    val unsent = AppGraph.outbox.state.collectAsStateWithLifecycle().value.count { it.account == null || it.account == active }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (session == Session.Kind.DEMO) R.string.leave_demo_title else R.string.sign_out_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (unsent > 0) Text(pluralStringResource(R.plurals.sign_out_unsent, unsent, unsent), color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.sign_out_drafts))
                if (session == Session.Kind.ACCOUNT) {
                    Text(stringResource(R.string.sign_out_token))
                    TextButton(onClick = { main.webLink = "${Hosts.web}/settings/tokens" }) { Text(stringResource(R.string.sign_out_revoke)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onDismiss(); main.signOut() }) { Text(stringResource(if (session == Session.Kind.DEMO) R.string.leave_demo else R.string.sign_out)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun AboutPage(main: MainViewModel) {
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    SettingsGroup {
        row("version") { InfoRow(stringResource(R.string.about_version, BuildConfig.VERSION_NAME)) }
        row("news") { NavRow(stringResource(R.string.about_news), stringResource(R.string.about_news_summary)) { Onboarding.showNews() } }
        row("source") { NavRow(stringResource(R.string.about_source), REPO.removePrefix("https://"), trailing = { if (!main.opensHere(REPO)) LeavesApp() }) { main.openLink(REPO) } }
        row("status") { NavRow(stringResource(R.string.more_status), stringResource(R.string.about_status_summary)) { main.navigate(MoreFeature.screen("status")) } }
        // written in the app where it can be, with version and phone filled in
        if (session == Session.Kind.ACCOUNT && !Hosts.enterprise) row("report") {
            NavRow(stringResource(R.string.about_report), stringResource(R.string.about_report_in_app)) {
                main.navigate(IssuesFeature.screen(REPO.removePrefix("${Hosts.DOTCOM_WEB}/"), "new", "version=${reportedVersion()}"))
            }
        } else row("report") { NavRow(stringResource(R.string.about_report), stringResource(R.string.about_report_summary), trailing = { LeavesApp() }) { main.webLink = "$REPO/issues/new/choose" } }
        row("privacy") { NavRow(stringResource(R.string.settings_header_privacy), stringResource(R.string.about_privacy_summary), trailing = { LeavesApp() }) { main.webLink = PRIVACY } }
        row("license") { NavRow(stringResource(R.string.about_license), stringResource(R.string.about_license_summary), trailing = { if (!main.opensHere(LICENSE)) LeavesApp() }) { main.openLink(LICENSE) } }
    }
    SettingsNote(stringResource(R.string.about_privacy))
}

@Composable
private fun LeavesApp() = Icon(TentakoIcons.OpenInNew, null, Modifier.padding(start = 12.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)

/** goes into the field `version` of .github/ISSUE_TEMPLATE/bug.yml */
private fun reportedVersion() = "${BuildConfig.VERSION_NAME}, ${android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}"

private const val REPO = "https://github.com/ProfessorEngineergit/tentako"
private const val LICENSE = "$REPO/blob/main/LICENSE"
private const val PRIVACY = "https://tentako.org/privacy/"

// Labels

@StringRes internal fun themeShort(t: ThemeMode) = when (t) {
    ThemeMode.SYSTEM -> R.string.theme_system_short
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
}

@StringRes internal fun paletteText(p: Palette) = when (p) {
    Palette.WALLPAPER -> R.string.palette_wallpaper_short
    Palette.GITHUB -> R.string.palette_github
    Palette.TENTAKO -> R.string.palette_tentako
    Palette.GITHUB_DIMMED -> R.string.palette_github_dimmed
    Palette.GITHUB_CONTRAST -> R.string.palette_github_contrast
    Palette.GITHUB_COLORBLIND -> R.string.palette_github_colorblind
    Palette.GITHUB_TRITANOPIA -> R.string.palette_github_tritanopia
    Palette.DRACULA -> R.string.palette_dracula
    Palette.CATPPUCCIN -> R.string.palette_catppuccin
    Palette.CATPPUCCIN_MACCHIATO -> R.string.palette_catppuccin_macchiato
    Palette.CATPPUCCIN_FRAPPE -> R.string.palette_catppuccin_frappe
    Palette.NORD -> R.string.palette_nord
    Palette.GRUVBOX -> R.string.palette_gruvbox
    Palette.SOLARIZED -> R.string.palette_solarized
    Palette.TOKYO_NIGHT -> R.string.palette_tokyo_night
    Palette.ROSE_PINE -> R.string.palette_rose_pine
    Palette.ONE -> R.string.palette_one
    Palette.MONOKAI -> R.string.palette_monokai
}

@StringRes internal fun accentText(a: Accent) = when (a) {
    Accent.PALETTE -> R.string.accent_palette
    Accent.BLUE -> R.string.accent_blue
    Accent.GREEN -> R.string.accent_green
    Accent.PURPLE -> R.string.accent_purple
    Accent.ORANGE -> R.string.accent_orange
    Accent.PINK -> R.string.accent_pink
    Accent.TEAL -> R.string.accent_teal
}

@StringRes internal fun cornerText(c: CornerStyle) = when (c) {
    CornerStyle.SHARP -> R.string.corners_sharp
    CornerStyle.MEDIUM -> R.string.corners_medium
    CornerStyle.ROUND -> R.string.corners_round
}

@StringRes internal fun motionText(m: MotionLevel) = when (m) {
    MotionLevel.FULL -> R.string.motion_full
    MotionLevel.REDUCED -> R.string.motion_reduced
    MotionLevel.OFF -> R.string.motion_off
}

@StringRes internal fun dateShort(d: DateStyle) = when (d) {
    DateStyle.RELATIVE -> R.string.dates_relative_short
    DateStyle.EXACT -> R.string.dates_exact_short
    DateStyle.BOTH -> R.string.dates_both
}

@StringRes internal fun dateLong(d: DateStyle) = when (d) {
    DateStyle.RELATIVE -> R.string.dates_relative
    DateStyle.EXACT -> R.string.dates_exact
    DateStyle.BOTH -> R.string.dates_both
}

@StringRes internal fun groupingText(g: Grouping) = when (g) {
    Grouping.NEEDS_YOU -> R.string.grouping_needs_you
    Grouping.REPOSITORY -> R.string.grouping_repository
    Grouping.NONE -> R.string.grouping_none
}

@StringRes internal fun swipeText(a: SwipeAction) = when (a) {
    SwipeAction.DONE -> R.string.action_done
    SwipeAction.READ -> R.string.action_read
    SwipeAction.SNOOZE -> R.string.action_snooze
    SwipeAction.NONE -> R.string.action_none
}

@StringRes internal fun imageText(m: ImageMode) = when (m) {
    ImageMode.ALWAYS -> R.string.images_always
    ImageMode.UNMETERED -> R.string.images_unmetered
    ImageMode.NEVER -> R.string.images_never
}

@StringRes internal fun channelText(g: ReasonGroup) = when (g) {
    ReasonGroup.REVIEWS -> R.string.bg_channel_reviews
    ReasonGroup.MENTIONS -> R.string.bg_channel_mentions
    ReasonGroup.ASSIGNED -> R.string.bg_channel_assigned
    ReasonGroup.CHECKS -> R.string.bg_channel_checks
    ReasonGroup.YOURS -> R.string.bg_channel_yours
    ReasonGroup.WATCHING -> R.string.bg_channel_watching
}

@Composable
internal fun UpdatesPage(main: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var auto by remember { mutableStateOf(Updates.auto(context)) }
    var checking by remember { mutableStateOf(false) }
    val newest by Updates.newest.collectAsStateWithLifecycle()
    SettingsGroup {
        row("updates") {
            NavRow(
                newest?.let { stringResource(R.string.update_title, it) } ?: stringResource(R.string.update_check),
                stringResource(R.string.update_from, BuildConfig.VERSION_NAME),
                trailing = {
                    Button(enabled = !checking, onClick = {
                        checking = true
                        scope.launch { askForUpdate(context); checking = false }
                    }) { Text(stringResource(if (checking) R.string.update_checking else if (newest != null) R.string.update_install else R.string.update_look)) }
                },
            ) {
                if (!checking) { checking = true; scope.launch { askForUpdate(context); checking = false } }
            }
        }
        row("updates_auto") {
            ToggleRow(stringResource(R.string.update_auto), stringResource(R.string.update_auto_summary), auto) { v ->
                auto = v
                Updates.setAuto(context, v)
            }
        }
        row("updates_notes") { NavRow(stringResource(R.string.update_notes), stringResource(R.string.update_notes_summary)) { main.repos(listOf(Updates.REPO, "releases")) } }
    }
}
