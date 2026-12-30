package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.data.WinterEffect
import io.github.professorengineergit.tentako.data.quietHours
import io.github.professorengineergit.tentako.data.Updates
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.background.ReleaseWatch
import io.github.professorengineergit.tentako.background.Battery
import android.os.Build
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.background.ReasonGroup
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.widget.WidgetKind
import io.github.professorengineergit.tentako.widget.kindName
import io.github.professorengineergit.tentako.widget.kindText

/** target: a [Page] (with row [key]) or an [AreaSettings] page */
internal class Findable(val entry: SettingsSearch.Entry, val target: Any, val key: String?, val icon: ImageVector, val badge: Int)

internal class Spot(val key: String, @StringRes val title: Int, @StringRes val terms: Int? = null)

/** by row key; a test compares them with the rows on the pages */
internal fun spots(page: Page): List<Spot> = when (page) {
    Page.APPEARANCE -> listOf(
        Spot("theme", R.string.set_theme, R.string.search_terms_theme),
        Spot("palette", R.string.set_palette, R.string.search_terms_palette),
        Spot("accent", R.string.set_accent, R.string.set_accent_summary),
        Spot("pureBlack", R.string.set_pure_black, R.string.set_pure_black_summary),
        Spot("corners", R.string.set_corners, R.string.search_terms_corners),
        Spot("density", R.string.set_density, R.string.set_density_summary),
        Spot("dates", R.string.set_dates, R.string.search_terms_dates),
        Spot("language", R.string.set_language, R.string.search_terms_language),
    )
    Page.TEXT -> listOf(
        Spot("textScale", R.string.set_text_scale, R.string.search_terms_text),
        Spot("motion", R.string.set_motion, R.string.search_terms_motion),
        Spot("haptics", R.string.set_haptics, R.string.set_haptics_summary),
    )
    Page.WINTER -> listOf(
        Spot("winterMode", R.string.winter_mode, R.string.search_terms_winter),
        Spot("winterAmount", R.string.winter_amount, R.string.set_winter),
        Spot("winterSeason", R.string.winter_season, R.string.set_winter),
        Spot("winterFilm", R.string.winter_film, R.string.winter_film_text),
        Spot("winterNewYear", R.string.winter_new_year, R.string.winter_new_year_summary),
        Spot("winterNewYearWatch", R.string.winter_new_year_watch, R.string.winter_new_year_watch_text),
        Spot("winterNewYearFlight", R.string.winter_new_year_flight, R.string.winter_new_year_flight_text),
        Spot("winterRecap", R.string.recap_channel, R.string.recap_card_text),
    ) + WinterEffect.entries.map { Spot("winter_${it.name}", it.title(), it.summary()) }
    Page.GENERAL -> listOf(
        Spot("view", R.string.set_view, R.string.search_terms_view),
        Spot("layout", R.string.layout_title, R.string.set_layout_summary),
        Spot("startTab", R.string.set_start, R.string.search_terms_start),
        Spot("confirmBulk", R.string.set_confirm_bulk, R.string.set_confirm_bulk_summary),
        Spot("confirmSend", R.string.set_confirm_send, R.string.set_confirm_send_summary),
        Spot("undo", R.string.set_undo, R.string.set_undo_summary),
        Spot("appLock", R.string.set_app_lock, R.string.set_app_lock_summary),
        Spot("copilot", R.string.set_copilot, R.string.set_copilot_summary),
    )
    Page.INBOX -> listOf(
        Spot("showRead", R.string.set_show_read, R.string.set_show_read_summary),
        Spot("grouping", R.string.set_grouping),
        Spot("openMarksRead", R.string.set_open_marks_read),
        Spot("combinedInbox", R.string.set_combined_inbox),
        Spot("swipeRight", R.string.set_swipe_right, R.string.header_swipe),
        Spot("swipeLeft", R.string.set_swipe_left, R.string.header_swipe),
        Spot("swipeLook", R.string.header_swipe_look, R.string.header_swipe_look),
        Spot("swipeCrumble", R.string.set_swipe_crumble, R.string.header_swipe_look),
        Spot("swipeBlend", R.string.set_swipe_blend, R.string.header_swipe_look),
        Spot("swipeReach", R.string.set_swipe_reach, R.string.header_swipe_look),
        Spot("swipeSway", R.string.set_swipe_sway, R.string.header_swipe_look),
    )
    Page.READING -> listOf(
        Spot("images", R.string.set_images, R.string.set_images_note),
        Spot("toTop", R.string.set_to_top, R.string.set_to_top_summary),
        Spot("translate", R.string.set_translate, R.string.set_translate_summary),
        Spot("linksInApp", R.string.set_links_in_app, R.string.set_links_in_app_summary),
        Spot("web", R.string.set_web, R.string.web_browser),
        Spot("openByDefault", R.string.set_open_by_default, R.string.links_free),
    )
    Page.NOTIFICATIONS -> listOf(
        Spot("status_last", R.string.set_status_last, R.string.settings_header_status),
        Spot("status_battery", R.string.set_status_battery, R.string.set_status_battery_text),
        Spot("status_check", R.string.set_status_check, R.string.set_status_check_text),
        Spot("status_test", R.string.set_status_test, R.string.settings_header_status),
        Spot("interval", R.string.set_interval, R.string.set_interval_note),
        Spot("unmetered", R.string.set_unmetered, R.string.set_unmetered_summary),
        Spot("quietHours", R.string.settings_header_quiet, R.string.set_quiet_hours_summary),
        Spot("quietFrom", R.string.set_quiet_from, R.string.settings_header_quiet),
        Spot("quietUntil", R.string.set_quiet_until, R.string.settings_header_quiet),
        Spot("systemNotifications", R.string.set_system_notifications, R.string.set_system_notifications_summary),
        Spot("releases", R.string.rel_starred, R.string.rel_header),
        Spot("releases_pre", R.string.rel_pre, R.string.rel_header),
        Spot("releases_hours", R.string.rel_hours, R.string.rel_header),
        Spot("channel_releases", R.string.rel_channel, R.string.settings_header_channels),
        Spot("notifyOwnRepos", R.string.set_own_repos, R.string.set_own_repos_summary),
        Spot("quietBots", R.string.set_quiet_bots, R.string.set_quiet_bots_summary),
    ) + Reason.entries.map { Spot("reason_${it.name}", reasonText(it), R.string.header_notify_about) } +
        ReasonGroup.entries.map { Spot("channel_${it.name}", channelText(it), R.string.settings_header_channels) }
    Page.WIDGETS -> WidgetKind.entries.map { Spot("widget_${it.name}", kindName(it), kindText(it)) }
    Page.DATA -> listOf(
        Spot("cache", R.string.set_cache, R.string.search_terms_cache),
        Spot("preload", R.string.set_preload, R.string.set_preload_smart_text),
        Spot("drafts", R.string.set_drafts, R.string.set_drafts_summary),
        Spot("export", R.string.backup_export, R.string.backup_export_summary),
        Spot("autobackup", R.string.backup_auto, R.string.backup_auto_summary),
        Spot("import", R.string.backup_import, R.string.backup_import_summary),
        Spot("pending", R.string.header_pending),
        Spot("limits", R.string.header_rate_limits, R.string.rate_note),
    )
    Page.ACCOUNT -> listOf(
        Spot("accounts", R.string.accounts_title, R.string.search_terms_account),
        Spot("addAccount", R.string.accounts_add, R.string.sign_in),
        Spot("signOut", R.string.sign_out, R.string.leave_demo),
    )
    Page.UPDATES -> listOf(
        Spot("updates", R.string.update_check),
        Spot("updates_auto", R.string.update_auto, R.string.update_auto_summary),
        Spot("updates_notes", R.string.update_notes, R.string.update_notes_summary),
    )
    Page.ABOUT -> listOf(
        Spot("version", R.string.search_version),
        Spot("news", R.string.about_news, R.string.about_news_summary),
        Spot("source", R.string.about_source),
        Spot("status", R.string.more_status, R.string.about_status_summary),
        Spot("report", R.string.about_report, R.string.about_report_summary),
        Spot("privacy", R.string.settings_header_privacy, R.string.about_privacy_summary),
        Spot("license", R.string.about_license, R.string.about_license_summary),
    )
}

private fun areaSpots(area: AreaSettings): List<Int> = when (area) {
    AreaSettings.ISSUES -> listOf(
        R.string.issues_settings_default_list, R.string.issues_settings_triage_label, R.string.issues_settings_recent_events,
        R.string.issues_settings_triage_unlabeled, R.string.issues_settings_triage_unassigned, R.string.issues_show_minor,
        R.string.issues_snippets, R.string.issues_settings_swipe_left, R.string.issues_settings_swipe_right,
    )
    AreaSettings.PULLS -> listOf(
        R.string.pulls_settings_diff, R.string.pulls_settings_font_size, R.string.pulls_settings_tab_width, R.string.pulls_settings_wrap,
        R.string.pulls_settings_whitespace, R.string.pulls_settings_merge_method, R.string.pulls_settings_delete_branch, R.string.pulls_settings_sync_viewed,
    )
    AreaSettings.ACTIONS -> listOf(
        R.string.actions_set_font, R.string.actions_set_wrap, R.string.actions_set_timestamps, R.string.actions_set_refresh,
        R.string.actions_set_confirm_rerun, R.string.actions_set_log_size,
    )
    AreaSettings.REPOS -> listOf(
        R.string.repos_set_font, R.string.repos_set_tab, R.string.repos_wrap, R.string.repos_line_numbers, R.string.repos_set_highlight,
        R.string.repos_set_theme, R.string.repos_set_default_scope, R.string.repos_set_history, R.string.repos_set_double_tap,
        R.string.repos_set_arrow, R.string.repos_set_section_bar, R.string.repos_clear_history, R.string.repos_clear_pins,
    )
    AreaSettings.PEOPLE -> listOf(
        R.string.people_set_mermaid, R.string.people_set_math, R.string.people_set_readme, R.string.people_set_contributions,
        R.string.feed_finds, R.string.people_set_smart, R.string.people_set_wrap, R.string.people_set_diagrams_on_tap,
    )
}

/** rows that some phones, builds or settings don't have */
private fun present(context: Context, key: String): Boolean = when (key) {
    "openByDefault" -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    "releases_pre", "releases_hours" -> ReleaseWatch.state.value.active
    "accounts" -> AppGraph.session.state.value == Session.Kind.ACCOUNT
    "signOut" -> AppGraph.session.state.value.let { it == Session.Kind.ACCOUNT || it == Session.Kind.DEMO }
    "layout", "startTab" -> !AppGraph.settings.value.simple
    "quietFrom", "quietUntil" -> AppGraph.settings.value.quietHours
    "status_battery" -> !Battery.free(context) && AppGraph.settings.value.backgroundMinutes > 0 && AppGraph.session.state.value == Session.Kind.ACCOUNT
    else -> true
}

/** pages themselves are findable too */
internal fun searchEntries(context: Context): List<Findable> {
    val list = mutableListOf<Findable>()
    Page.entries.forEachIndexed { index, page ->
        if (page == Page.UPDATES && !Updates.supported(context)) return@forEachIndexed
        val where = context.getString(page.title)
        list += Findable(SettingsSearch.Entry("page:${page.key}", where, context.getString(page.summary)), page, null, page.icon(), index)
        spots(page).filter { present(context, it.key) }.forEach { spot ->
            val entry = SettingsSearch.Entry("${page.key}#${spot.key}", context.getString(spot.title), where, spot.terms?.let(context::getString).orEmpty())
            list += Findable(entry, page, spot.key, page.icon(), index)
        }
    }
    AreaSettings.entries.forEachIndexed { index, area ->
        val where = context.getString(area.title)
        val badge = Page.entries.size + index
        list += Findable(SettingsSearch.Entry("area:${area.feature}", where, context.getString(area.summary)), area, null, area.icon(), badge)
        areaSpots(area).forEach { title ->
            list += Findable(SettingsSearch.Entry("area:${area.feature}:$title", context.getString(title), where), area, null, area.icon(), badge)
        }
    }
    return list
}
