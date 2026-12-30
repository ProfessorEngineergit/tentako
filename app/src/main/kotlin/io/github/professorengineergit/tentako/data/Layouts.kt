package io.github.professorengineergit.tentako.data

enum class LayoutMode {
    /** bottom bar on phones, rail on wide screens / landscape */
    DEFAULT,
    /** scrollable, replaces the bottom bar */
    TOP_TABS,
    /** opens on a triage dashboard */
    MAINTAINER,
    /** single feed, other tabs in a drawer */
    MINIMAL,
}

enum class TabLabels { ALWAYS, SELECTED, NEVER }

/** [choosable] = user can pick and reorder it */
enum class TabId(val choosable: Boolean = true) {
    INBOX, WORK, EXPLORE, YOU, PULLS, ACTIONS, FEED, STARRED, APPS,
    /** added by the maintainer layout, never chosen */
    DASHBOARD(choosable = false),
}

enum class NavKind { BAR, RAIL, TOP_TABS, DRAWER }

/**
 * What a screen has to work with, in dp: the window without system bars and cutout. The keyboard doesn't count,
 * the layout would jump while typing.
 */
data class WindowShape(val width: Int, val height: Int) {
    /** a phone on its side or a short split: height is scarce, large titles and fixed rows go */
    val low: Boolean get() = height < 480

    /** a tablet on its side: room for a second column, and for everything to be larger */
    val wide: Boolean get() = width >= 860 && height >= 560 && width > height
}

/** no Compose in here, so it's testable */
object Tabs {
    val DEFAULT = listOf(TabId.INBOX, TabId.WORK, TabId.EXPLORE, TabId.YOU)
    val CHOOSABLE = TabId.entries.filter { it.choosable }

    /** the simple view has the same tabs for everybody. Without an account there is nobody to follow, so no feed */
    fun simple(guest: Boolean): List<TabId> = if (guest) listOf(TabId.APPS, TabId.WORK, TabId.EXPLORE) else listOf(TabId.APPS, TabId.FEED, TabId.WORK, TabId.EXPLORE)

    /** skips unknown/duplicate names, falls back to the default */
    fun decode(saved: String?): List<TabId> {
        val tabs = saved.orEmpty().split(',').map { it.trim() }
            .mapNotNull { name -> TabId.entries.firstOrNull { it.name == name && it.choosable } }
            .distinct()
        return tabs.ifEmpty { DEFAULT }
    }

    fun encode(tabs: List<TabId>): String = tabs.filter { it.choosable }.distinct().joinToString(",") { it.name }

    /** negative = towards the start */
    fun move(tabs: List<TabId>, tab: TabId, by: Int): List<TabId> {
        val from = tabs.indexOf(tab)
        if (from < 0) return tabs
        val to = (from + by).coerceIn(0, tabs.lastIndex)
        if (to == from) return tabs
        return tabs.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** index clamped; adds the tab if it was hidden */
    fun place(tabs: List<TabId>, tab: TabId, index: Int): List<TabId> {
        if (!tab.choosable) return tabs
        val rest = tabs - tab
        return rest.toMutableList().apply { add(index.coerceIn(0, rest.size), tab) }
    }

    fun slotAt(x: Float, left: Float, width: Float, count: Int): Int {
        if (count <= 0 || width <= 0f) return 0
        return ((x - left) / (width / count)).toInt().coerceIn(0, count - 1)
    }

    /** last tab can't be hidden; new tabs go at the end, while there is room */
    fun toggle(tabs: List<TabId>, tab: TabId): List<TabId> = when {
        !tab.choosable -> tabs
        tab in tabs -> if (tabs.size > 1) tabs - tab else tabs
        tabs.size >= MAX -> tabs
        else -> tabs + tab
    }

    fun visible(layout: LayoutMode, chosen: List<TabId>): List<TabId> {
        val tabs = chosen.filter { it.choosable }.distinct().ifEmpty { DEFAULT }
        return if (layout == LayoutMode.MAINTAINER) listOf(TabId.DASHBOARD) + tabs else tabs
    }

    fun start(layout: LayoutMode, chosen: List<TabId>, startTab: TabId): TabId {
        val tabs = visible(layout, chosen)
        if (layout == LayoutMode.MAINTAINER) return TabId.DASHBOARD
        return if (startTab in tabs) startTab else tabs.first()
    }

    /** rail for wide windows and phones on their side, where a bar would eat what little height there is */
    fun navigation(layout: LayoutMode, window: WindowShape): NavKind = when {
        layout == LayoutMode.MINIMAL -> NavKind.DRAWER
        window.width >= WIDE || (window.low && window.width >= WIDE_LOW) -> NavKind.RAIL
        layout == LayoutMode.TOP_TABS -> NavKind.TOP_TABS
        else -> NavKind.BAR
    }

    /** a tablet is held further away than a phone */
    fun zoom(window: WindowShape): Float = if (window.wide && window.width >= 1000) 1.15f else 1f

    /** [room]: what is left beside the rail */
    fun twoPane(room: Int): Boolean = room >= TWO_PANE

    /** the detail always gets the larger part */
    fun listPane(room: Int): Int = (room * 2 / 5).coerceIn(300, 440)

    const val WIDE = 600
    const val WIDE_LOW = 520
    const val TWO_PANE = 720
    const val RAIL = 80
    /** more than this can't be hit in the bar */
    const val MAX = 6
}
