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
    INBOX, WORK, EXPLORE, YOU, PULLS, ACTIONS, FEED,
    /** added by the maintainer layout, never chosen */
    DASHBOARD(choosable = false),
}

enum class NavKind { BAR, RAIL, TOP_TABS, DRAWER }

/** no Compose in here, so it's testable */
object Tabs {
    val DEFAULT = listOf(TabId.INBOX, TabId.WORK, TabId.EXPLORE, TabId.YOU)
    val CHOOSABLE = TabId.entries.filter { it.choosable }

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

    /** last tab can't be hidden; new tabs go at the end */
    fun toggle(tabs: List<TabId>, tab: TabId): List<TabId> = when {
        !tab.choosable -> tabs
        tab in tabs -> if (tabs.size > 1) tabs - tab else tabs
        else -> tabs + tab
    }

    fun visible(layout: LayoutMode, chosen: List<TabId>): List<TabId> {
        val tabs = chosen.filter { it.choosable }.distinct().ifEmpty { DEFAULT }
        return if (layout == LayoutMode.MAINTAINER) listOf(TabId.DASHBOARD) + tabs else tabs
    }

    fun start(layout: LayoutMode, chosen: List<TabId>, startTab: StartTab): TabId {
        val tabs = visible(layout, chosen)
        if (layout == LayoutMode.MAINTAINER) return TabId.DASHBOARD
        if (layout == LayoutMode.MINIMAL) return TabId.INBOX
        val preferred = if (startTab == StartTab.WORK) TabId.WORK else TabId.INBOX
        return if (preferred in tabs) preferred else tabs.first()
    }

    /** rail for wide windows and landscape phones, where a bar would eat what little height there is */
    fun navigation(layout: LayoutMode, widthDp: Int, heightDp: Int): NavKind = when {
        layout == LayoutMode.MINIMAL -> NavKind.DRAWER
        widthDp >= WIDE || (widthDp > heightDp && heightDp < WIDE) -> NavKind.RAIL
        layout == LayoutMode.TOP_TABS -> NavKind.TOP_TABS
        else -> NavKind.BAR
    }

    fun twoPane(widthDp: Int): Boolean = widthDp >= TWO_PANE

    const val WIDE = 600
    const val TWO_PANE = 700
}
