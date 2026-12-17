package io.github.professorengineergit.tentako.widget

import kotlin.math.floor
import kotlin.math.max

/** How a list widget arranges itself at a given size. */
enum class ListLayout {
    /** About one cell: an icon and a number. */
    BADGE,
    /** Short and wide: the header with its count, nothing else. */
    STRIP,
    /** Narrow and tall: a big number and what it counts. */
    COUNT,
    /** Room for rows. */
    LIST,
}

/** Pure layout decisions, kept apart from Glance so they can be tested. */
object WidgetLayout {
    fun listLayout(widthDp: Float, heightDp: Float): ListLayout = when {
        widthDp < 100 && heightDp < 100 -> ListLayout.BADGE
        heightDp < 100 -> ListLayout.STRIP
        widthDp < 150 -> ListLayout.COUNT
        else -> ListLayout.LIST
    }

    /** Vertical padding of a row, by density. */
    fun rowPadding(density: Density): Float = when (density) {
        Density.COMPACT -> 4f
        Density.COMFORTABLE -> 8f
        Density.SPACIOUS -> 12f
    }

    /** Space between rows, by density. */
    fun rowGap(density: Density): Float = when (density) {
        Density.COMPACT -> 2f
        Density.COMFORTABLE -> 4f
        Density.SPACIOUS -> 6f
    }

    /** Roughly how tall one row is: a title line or two, and a line of details if any are shown. */
    fun rowHeight(style: WidgetStyle, fields: Set<Field>, titleLines: Int = 1): Float {
        val title = 19f * style.textScale * titleLines
        val meta = if (fields.any { it != Field.LABELS }) 16f * style.textScale else 0f
        val labels = if (Field.LABELS in fields) 16f * style.textScale else 0f
        return title + meta + labels * 0.5f + 2 * rowPadding(style.density) + rowGap(style.density)
    }

    /** Rows that fit into [availableDp], at least one, capped by the setting (0 = no cap). */
    fun rowsThatFit(availableDp: Float, rowHeightDp: Float, setting: Int): Int {
        val fit = max(1, floor(availableDp / rowHeightDp).toInt())
        return if (setting > 0) minOf(fit, setting) else fit
    }

    /** Header height including its gap below, scaled with the text. */
    fun headerHeight(style: WidgetStyle): Float = if (style.showHeader) 30f * style.textScale + 6f else 0f

    /** Quick action buttons: columns and rows for [count] buttons in the space given. */
    fun actionGrid(widthDp: Float, heightDp: Float, count: Int): Pair<Int, Int> {
        if (count <= 0) return 1 to 1
        val maxColumns = max(1, (widthDp / 56f).toInt())
        val maxRows = max(1, (heightDp / 56f).toInt())
        // As few rows as fit, then as few columns as those rows need, so that four
        // buttons in two rows are two and two rather than three and one.
        val rows = minOf(maxRows, (count + maxColumns - 1) / maxColumns)
        val columns = minOf(count, maxColumns, (count + rows - 1) / rows)
        return columns to rows
    }

    /** Buttons get labels under their icons when there is room for them. */
    fun actionLabels(widthDp: Float, heightDp: Float, columns: Int, rows: Int): Boolean =
        widthDp / columns >= 64f && heightDp / rows >= 64f

    /** Age of something for a row: a unit and a number, formatted by the caller. */
    enum class AgeUnit { NOW, MINUTES, HOURS, DAYS, WEEKS, YEARS }

    fun age(now: Long, then: Long): Pair<AgeUnit, Long> {
        val minutes = (now - then).coerceAtLeast(0) / 60_000
        return when {
            minutes < 1 -> AgeUnit.NOW to 0
            minutes < 60 -> AgeUnit.MINUTES to minutes
            minutes < 24 * 60 -> AgeUnit.HOURS to minutes / 60
            minutes < 14 * 24 * 60 -> AgeUnit.DAYS to minutes / (24 * 60)
            minutes < 365 * 24 * 60 -> AgeUnit.WEEKS to minutes / (7 * 24 * 60)
            else -> AgeUnit.YEARS to minutes / (365 * 24 * 60)
        }
    }

    /** The inbox rows a widget shows: unread only or all, limited to its reasons, "needs you" first. */
    fun inboxRows(entry: InboxEntry, config: WidgetConfig, readBefore: Long): List<InboxItem> {
        val reasons = config.filters.map { it.reason }.toSet()
        return entry.items
            .map { if (it.unread && it.updatedAt <= readBefore) it.copy(unread = false) else it }
            .filter { !config.unreadOnly || it.unread }
            .filter { reasons.isEmpty() || it.reason in reasons }
            .sortedWith(compareByDescending<InboxItem> { it.unread }.thenByDescending { it.reason.needsYou }.thenByDescending { it.updatedAt })
    }

    /** Unread threads left after a "mark all as read", for the count in headers and badges. */
    fun unreadCount(entry: InboxEntry, readBefore: Long, config: WidgetConfig? = null): Int {
        if (readBefore <= 0 && (config == null || config.filters.isEmpty())) return entry.unread
        val reasons = config?.filters?.map { it.reason }?.toSet().orEmpty()
        return entry.items.count { it.unread && it.updatedAt > readBefore && (reasons.isEmpty() || it.reason in reasons) }
    }

    /**
     * The details line of a row, with only the chosen fields: "owner/repo #12 · @author · 3 h".
     * [age] formats a time; [state] is a word like "Draft", shown when the state field is on.
     */
    fun metaLine(
        fields: Set<Field>,
        repository: String?,
        number: Int?,
        author: String? = null,
        time: Long = 0,
        state: String? = null,
        age: (Long) -> String,
    ): String? {
        val parts = buildList {
            val repo = repository?.takeIf { Field.REPO in fields && it.isNotEmpty() }
            val num = number?.takeIf { Field.NUMBER in fields }?.let { "#$it" }
            listOfNotNull(repo, num).joinToString(" ").takeIf { it.isNotEmpty() }?.let(::add)
            if (Field.AUTHOR in fields && !author.isNullOrEmpty()) add("@$author")
            if (Field.TIME in fields && time > 0) add(age(time))
            if (Field.STATE in fields && state != null) add(state)
        }
        return parts.joinToString(" · ").ifEmpty { null }
    }

    /** How often the shared refresh runs: as often as the most eager widget wants, but not below Android's limit. */
    fun refreshMinutes(settings: Collection<WidgetConfig>): Long =
        (settings.minOfOrNull { it.refreshMinutes } ?: 60).coerceAtLeast(15).toLong()
}
