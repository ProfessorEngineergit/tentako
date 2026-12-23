package io.github.professorengineergit.tentako.widget

import kotlin.math.floor
import kotlin.math.max

enum class ListLayout {
    /** ~1 cell: icon + number */
    BADGE,
    /** short and wide: header with count only */
    STRIP,
    /** narrow and tall: big number */
    COUNT,
    LIST,
}

/** no Glance in here, so it's testable */
object WidgetLayout {
    fun listLayout(widthDp: Float, heightDp: Float): ListLayout = when {
        widthDp < 100 && heightDp < 100 -> ListLayout.BADGE
        heightDp < 100 -> ListLayout.STRIP
        widthDp < 150 -> ListLayout.COUNT
        else -> ListLayout.LIST
    }

    fun rowPadding(density: Density): Float = when (density) {
        Density.COMPACT -> 4f
        Density.COMFORTABLE -> 8f
        Density.SPACIOUS -> 12f
    }

    fun rowGap(density: Density): Float = when (density) {
        Density.COMPACT -> 2f
        Density.COMFORTABLE -> 4f
        Density.SPACIOUS -> 6f
    }

    /** roughly, launchers don't let a widget measure. [zoom]: the widget's text size times the phone's */
    fun textWidth(text: String, sp: Float, zoom: Float): Float =
        text.sumOf(::letterWidth).toFloat() * sp * zoom

    /** in the system font, as a share of the text size */
    private fun letterWidth(c: Char): Double = when {
        c.code >= 0x2E80 -> 1.0
        c in "iljI|.,:;'! -()" -> 0.27
        c in "frt" -> 0.35
        c in "mwMW@" -> 0.85
        c.isUpperCase() -> 0.65
        else -> 0.55
    }

    /** [sp], or less if [text] has a word that doesn't fit into [widthDp] */
    fun fittingSize(text: String, sp: Float, zoom: Float, widthDp: Float): Float {
        val longest = text.split(' ').maxOf { textWidth(it, sp, zoom) }
        return if (longest <= widthDp) sp else sp * widthDp / longest
    }

    /** with the gap below it */
    fun rowHeight(style: WidgetStyle, zoom: Float, title: String, titleWidthDp: Float, meta: Boolean, labels: Boolean): Float {
        val lines = if (style.density == Density.COMPACT || textWidth(title, 14f, zoom) <= titleWidthDp) 1 else 2
        return 19f * zoom * lines + (if (meta) 16f * zoom else 0f) + (if (labels) 16f * zoom + 3f else 0f) + 2 * rowPadding(style.density) + rowGap(style.density)
    }

    /** at least one */
    fun rowsThatFit(availableDp: Float, heights: List<Float>): Int {
        var left = availableDp
        return max(1, heights.takeWhile { left -= it; left >= 0 }.size)
    }

    /** what a header has room for: [pill], [title] or neither */
    data class HeaderParts(val pill: Boolean, val title: Boolean)

    fun headerParts(widthDp: Float, zoom: Float, title: String, pill: String?, buttons: Int): HeaderParts {
        val room = widthDp - HEADER_ICON - buttons * BUTTON
        val pillWidth = if (pill == null) 0f else textWidth(pill, 13f, zoom) + 26f
        val showPill = pill != null && pillWidth <= room
        // a cut title still helps with a few letters, not with one
        return HeaderParts(showPill, room - (if (showPill) pillWidth else 0f) >= textWidth(title.take(5), 15f, zoom))
    }

    private const val HEADER_ICON = 32f

    /** a button in it is a full touch target high */
    fun headerHeight(style: WidgetStyle, buttons: Boolean, zoom: Float = style.textScale): Float = when {
        !style.showHeader -> 0f
        buttons -> max(BUTTON, 24f * zoom)
        else -> 24f * zoom + 10f
    }

    const val BUTTON = 48f

    fun actionGrid(widthDp: Float, heightDp: Float, count: Int): Pair<Int, Int> {
        if (count <= 0) return 1 to 1
        val maxColumns = max(1, (widthDp / 56f).toInt())
        val maxRows = max(1, (heightDp / 56f).toInt())
        fun columns(rows: Int) = minOf(count, maxColumns, (count + rows - 1) / rows)
        // fewest rows first, then fewest columns: 4 buttons go 2+2, not 3+1
        val rows = minOf(maxRows, (count + maxColumns - 1) / maxColumns)
        // more rows rather than tall, narrow buttons, best without a hole in the last one
        fun tall(rows: Int) = heightDp / rows > 1.6f * widthDp / columns(rows)
        if (!tall(rows)) return columns(rows) to rows
        val better = (rows + 1..minOf(maxRows, count)).filter { !tall(it) }
        val best = better.firstOrNull { it * columns(it) == count } ?: better.firstOrNull() ?: rows
        return columns(best) to best
    }

    /** lines the names get, 0 = icons only */
    fun actionLabelLines(widthDp: Float, heightDp: Float, columns: Int, rows: Int, names: List<String>, zoom: Float): Int {
        val width = widthDp / columns - 14f
        val height = heightDp / rows - 14f - 26f
        val oneLine = names.all { textWidth(it, 11f, zoom) <= width }
        val lines = if (oneLine) 1 else if (names.all { n -> n.split(' ').all { textWidth(it, 11f, zoom) <= width } }) 2 else 0
        return if (lines * 14f * zoom <= height) lines else 0
    }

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

    /** "needs you" first */
    fun inboxRows(entry: InboxEntry, config: WidgetConfig, readBefore: Long): List<InboxItem> {
        val reasons = config.filters.map { it.reason }.toSet()
        return entry.items
            .map { if (it.unread && it.updatedAt <= readBefore) it.copy(unread = false) else it }
            .filter { !config.unreadOnly || it.unread }
            .filter { reasons.isEmpty() || it.reason in reasons }
            .sortedWith(compareByDescending<InboxItem> { it.unread }.thenBy { it.tier }.thenByDescending { it.updatedAt })
    }

    /** unread left after "mark all as read" */
    fun unreadCount(entry: InboxEntry, readBefore: Long, config: WidgetConfig? = null): Int {
        val reasons = config?.filters?.map { it.reason }?.toSet().orEmpty()
        if (readBefore <= 0 && reasons.isEmpty()) return entry.unread
        if (readBefore <= 0 && entry.reasons.isNotEmpty()) return reasons.sumOf { entry.reasons[it] ?: 0 }
        return entry.items.count { it.unread && it.updatedAt > readBefore && (reasons.isEmpty() || it.reason in reasons) }
    }

    /** null = nothing known. "+" when GitHub has more than were loaded */
    fun unreadText(entry: InboxEntry?, readBefore: Long, config: WidgetConfig): String? {
        if (entry == null || entry.problem != null) return null
        val count = unreadCount(entry, readBefore, config)
        return if (entry.more && readBefore <= 0 && config.filters.isEmpty()) "$count+" else "$count"
    }

    /** e.g. "owner/repo #12 · @author · 3 h" */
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

    /** most eager widget wins, floored at Android's minimum */
    fun refreshMinutes(settings: Collection<WidgetConfig>): Long =
        (settings.minOfOrNull { it.refreshMinutes } ?: 60).coerceAtLeast(15).toLong()
}
