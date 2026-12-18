package io.github.professorengineergit.tentako.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.background.ReasonGroup
import io.github.professorengineergit.tentako.core.Reason

/** A search result and where tapping it leads: a [Page] (with the row [key]) or an [AreaSettings] page. */
internal class Findable(val entry: SettingsSearch.Entry, val target: Any, val key: String?, val icon: ImageVector, val badge: Int)

private class Spot(val key: String, @StringRes val title: Int, @StringRes val terms: Int? = null)

/** What each app page contains, by row key. Keep in step with the rows in SettingsPages.kt. */
private fun spots(page: Page): List<Spot> = when (page) {
    Page.APPEARANCE -> listOf(
        Spot("theme", R.string.set_theme, R.string.search_terms_theme),
        Spot("palette", R.string.set_palette, R.string.search_terms_palette),
        Spot("accent", R.string.set_accent, R.string.set_accent_summary),
        Spot("pureBlack", R.string.set_pure_black, R.string.set_pure_black_summary),
        Spot("corners", R.string.set_corners, R.string.search_terms_corners),
        Spot("density", R.string.set_density, R.string.set_density_summary),
        Spot("dates", R.string.set_dates, R.string.search_terms_dates),
    )
    Page.TEXT -> listOf(
        Spot("textScale", R.string.set_text_scale, R.string.search_terms_text),
        Spot("motion", R.string.set_motion, R.string.search_terms_motion),
        Spot("haptics", R.string.set_haptics, R.string.set_haptics_summary),
    )
    Page.GENERAL -> listOf(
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
    )
    Page.READING -> listOf(
        Spot("images", R.string.set_images, R.string.set_images_note),
        Spot("linksInApp", R.string.set_links_in_app, R.string.set_links_in_app_summary),
        Spot("web", R.string.set_web, R.string.web_browser),
        Spot("openByDefault", R.string.set_open_by_default, R.string.set_open_by_default_summary),
    )
    Page.NOTIFICATIONS -> listOf(
        Spot("interval", R.string.set_interval, R.string.set_interval_note),
        Spot("unmetered", R.string.set_unmetered, R.string.set_unmetered_summary),
        Spot("quietFrom", R.string.set_quiet_from, R.string.settings_header_quiet),
        Spot("quietUntil", R.string.set_quiet_until, R.string.settings_header_quiet),
        Spot("systemNotifications", R.string.set_system_notifications, R.string.set_system_notifications_summary),
    ) + Reason.entries.map { Spot("reason_${it.name}", reasonText(it), R.string.header_notify_about) } +
        ReasonGroup.entries.map { Spot("channel_${it.name}", channelText(it), R.string.settings_header_channels) }
    Page.DATA -> listOf(
        Spot("cache", R.string.set_cache, R.string.search_terms_cache),
        Spot("export", R.string.backup_export, R.string.backup_export_summary),
        Spot("import", R.string.backup_import, R.string.backup_import_summary),
        Spot("pending", R.string.header_pending),
        Spot("limits", R.string.header_rate_limits, R.string.rate_note),
    )
    Page.ACCOUNT -> listOf(
        Spot("signOut", R.string.sign_out, R.string.leave_demo),
    )
    Page.ABOUT -> listOf(
        Spot("version", R.string.search_version),
        Spot("source", R.string.about_source),
        Spot("report", R.string.about_report, R.string.about_report_summary),
        Spot("license", R.string.about_license, R.string.about_license_summary),
    )
}

/** Settings of the areas that search should find; they open the area's settings page. */
private fun areaSpots(area: AreaSettings): List<Int> = when (area) {
    AreaSettings.ISSUES -> listOf(
        R.string.issues_settings_default_list, R.string.issues_settings_triage_label, R.string.issues_settings_recent_events,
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
        R.string.repos_set_theme, R.string.repos_set_default_scope, R.string.repos_set_history,
    )
    AreaSettings.PEOPLE -> listOf(
        R.string.people_set_mermaid, R.string.people_set_math, R.string.people_set_readme, R.string.people_set_contributions,
        R.string.people_set_smart, R.string.people_set_wrap, R.string.people_set_diagrams_on_tap,
    )
}

/** Every findable setting, in the user's language. Pages themselves are findable too. */
internal fun searchEntries(context: Context): List<Findable> {
    val list = mutableListOf<Findable>()
    Page.entries.forEachIndexed { index, page ->
        val where = context.getString(page.title)
        list += Findable(SettingsSearch.Entry("page:${page.key}", where, context.getString(page.summary)), page, null, page.icon(), index)
        spots(page).forEach { spot ->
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
