package io.github.professorengineergit.tentako.data

/** The overall arrangement of the app. */
enum class LayoutMode {
    /** Bottom bar on phones, a rail on wide screens and in landscape. */
    DEFAULT,
    /** A scrollable row of tabs at the top instead of the bottom bar. */
    TOP_TABS,
    /** Starts on a triage dashboard: reviews, assignments, mentions, failing checks, new issues. */
    MAINTAINER,
    /** One feed; the other tabs wait in a drawer. */
    MINIMAL,
}

/** When tab labels are shown under their icons. */
enum class TabLabels { ALWAYS, SELECTED, NEVER }

/** A main tab. [choosable] tabs can be picked and ordered by the user. */
enum class TabId(val choosable: Boolean = true) {
    INBOX, WORK, EXPLORE, YOU, PULLS, ACTIONS, FEED,
    /** The start screen of the maintainer layout; added by the layout, not chosen. */
    DASHBOARD(choosable = false),
}

/** What holds the tabs on screen. */
enum class NavKind { BAR, RAIL, TOP_TABS, DRAWER }

/** Pure rules for tabs and layouts, kept apart from Compose so they can be tested. */
object Tabs {
    val DEFAULT = listOf(TabId.INBOX, TabId.WORK, TabId.EXPLORE, TabId.YOU)
    val CHOOSABLE = TabId.entries.filter { it.choosable }

    /** Reads a saved order. Unknown and repeated names are skipped; nothing usable means the default. */
    fun decode(saved: String?): List<TabId> {
        val tabs = saved.orEmpty().split(',').map { it.trim() }
            .mapNotNull { name -> TabId.entries.firstOrNull { it.name == name && it.choosable } }
            .distinct()
        return tabs.ifEmpty { DEFAULT }
    }

    fun encode(tabs: List<TabId>): String = tabs.filter { it.choosable }.distinct().joinToString(",") { it.name }

    /** Moves [tab] by [by] places (negative is towards the start), staying inside the list. */
    fun move(tabs: List<TabId>, tab: TabId, by: Int): List<TabId> {
        val from = tabs.indexOf(tab)
        if (from < 0) return tabs
        val to = (from + by).coerceIn(0, tabs.lastIndex)
        if (to == from) return tabs
        return tabs.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** Puts [tab] at [index] (clamped), taking it out of its old place first. Adds it if it was off. */
    fun place(tabs: List<TabId>, tab: TabId, index: Int): List<TabId> {
        if (!tab.choosable) return tabs
        val rest = tabs - tab
        return rest.toMutableList().apply { add(index.coerceIn(0, rest.size), tab) }
    }

    /** The slot under [x] in a bar of [count] equal slots that starts at [left] and is [width] wide. */
    fun slotAt(x: Float, left: Float, width: Float, count: Int): Int {
        if (count <= 0 || width <= 0f) return 0
        return ((x - left) / (width / count)).toInt().coerceIn(0, count - 1)
    }

    /** Shows or hides [tab]; the last tab cannot be hidden. New tabs go to the end. */
    fun toggle(tabs: List<TabId>, tab: TabId): List<TabId> = when {
        !tab.choosable -> tabs
        tab in tabs -> if (tabs.size > 1) tabs - tab else tabs
        else -> tabs + tab
    }

    /** The tabs a layout shows: the maintainer layout puts its dashboard first. */
    fun visible(layout: LayoutMode, chosen: List<TabId>): List<TabId> {
        val tabs = chosen.filter { it.choosable }.distinct().ifEmpty { DEFAULT }
        return if (layout == LayoutMode.MAINTAINER) listOf(TabId.DASHBOARD) + tabs else tabs
    }

    /** Where the app opens. */
    fun start(layout: LayoutMode, chosen: List<TabId>, startTab: StartTab): TabId {
        val tabs = visible(layout, chosen)
        if (layout == LayoutMode.MAINTAINER) return TabId.DASHBOARD
        if (layout == LayoutMode.MINIMAL) return TabId.INBOX
        val preferred = if (startTab == StartTab.WORK) TabId.WORK else TabId.INBOX
        return if (preferred in tabs) preferred else tabs.first()
    }

    /**
     * What holds the tabs for a window of [widthDp] by [heightDp]. Wide windows and phones in
     * landscape get a rail, so the bar does not eat the little height there is.
     */
    fun navigation(layout: LayoutMode, widthDp: Int, heightDp: Int): NavKind = when {
        layout == LayoutMode.MINIMAL -> NavKind.DRAWER
        widthDp >= WIDE || (widthDp > heightDp && heightDp < WIDE) -> NavKind.RAIL
        layout == LayoutMode.TOP_TABS -> NavKind.TOP_TABS
        else -> NavKind.BAR
    }

    /** List and detail side by side once there is room for both. */
    fun twoPane(widthDp: Int): Boolean = widthDp >= TWO_PANE

    const val WIDE = 600
    const val TWO_PANE = 700
}
