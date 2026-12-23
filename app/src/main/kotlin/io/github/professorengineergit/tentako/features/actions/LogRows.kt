package io.github.professorengineergit.tentako.features.actions

/** depends on which steps and groups are open */
sealed interface LogRow {
    val key: String

    data class Section(val section: LogSection, val open: Boolean) : LogRow {
        override val key get() = "s${section.id}"
    }

    data class GroupHeader(val group: LogBlock.Group, val open: Boolean) : LogRow {
        override val key get() = "g${group.id}"
    }

    data class Line(val line: LogLine, val inGroup: Boolean) : LogRow {
        override val key get() = "l${line.number}"
    }
}

/** so search and "first error" can expand what hides it */
data class LinePlace(val section: Int, val group: Int?)

object LogRows {
    /** logs without steps show flat */
    fun hasSections(log: ParsedLog) = log.sections.any { it.name != null }

    fun visible(log: ParsedLog, openSections: Set<Int>, openGroups: Set<Int>): List<LogRow> {
        val sections = hasSections(log)
        val rows = ArrayList<LogRow>(log.lineCount + log.sections.size)
        for (section in log.sections) {
            val open = !sections || section.id in openSections
            if (sections) rows += LogRow.Section(section, open)
            if (!open) continue
            for (block in section.blocks) {
                when (block) {
                    is LogBlock.Line -> rows += LogRow.Line(block.line, false)
                    is LogBlock.Group -> {
                        val groupOpen = block.id in openGroups
                        rows += LogRow.GroupHeader(block, groupOpen)
                        if (groupOpen) block.lines.forEach { rows += LogRow.Line(it, true) }
                    }
                }
            }
        }
        return rows
    }

    fun places(log: ParsedLog): Map<Int, LinePlace> {
        val out = HashMap<Int, LinePlace>()
        for (section in log.sections) {
            for (block in section.blocks) {
                when (block) {
                    is LogBlock.Line -> out[block.line.number] = LinePlace(section.id, null)
                    is LogBlock.Group -> {
                        out[block.header.number] = LinePlace(section.id, null)
                        block.lines.forEach { out[it.number] = LinePlace(section.id, block.id) }
                    }
                }
            }
        }
        return out
    }

    /** case-insensitive */
    fun search(log: ParsedLog, query: String): List<Int> {
        if (query.isBlank()) return emptyList()
        return log.allLines.filter { it.text.contains(query, ignoreCase = true) }.map { it.number }
    }

    /** the end of the log as text, whole lines, and whether something is missing */
    fun tail(log: ParsedLog, limit: Int): Pair<String, Boolean> {
        val lines = log.allLines
        var from = lines.size
        var length = 0
        while (from > 0 && length + lines[from - 1].text.length + 1 <= limit) {
            from--
            length += lines[from].text.length + 1
        }
        if (from == lines.size && lines.isNotEmpty()) return lines.last().text.takeLast(limit) to true
        return lines.subList(from, lines.size).joinToString("\n") { it.text } to (from > 0)
    }

    /** in a step that failed, if there is one: others may complain and go on */
    fun firstError(log: ParsedLog): Int? =
        (log.sections.filter { it.state?.isFailure == true }.flatMap { it.lines }.firstOrNull { it.kind == LineKind.ERROR } ?: log.allLines.firstOrNull { it.kind == LineKind.ERROR })?.number

    /** null for a step that wrote nothing */
    fun sectionOf(log: ParsedLog, step: Int): Int? = log.sections.firstOrNull { it.stepNumber == step }?.id

    fun indexOfSection(rows: List<LogRow>, section: Int): Int = rows.indexOfFirst { it is LogRow.Section && it.section.id == section }

    /** the lines between two taps as they are on screen, what is folded away stays out */
    fun picked(rows: List<LogRow>, from: Int, to: Int): List<LogLine> {
        val range = minOf(from, to)..maxOf(from, to)
        return rows.mapNotNull { row ->
            when (row) {
                is LogRow.Line -> row.line
                is LogRow.GroupHeader -> row.group.header
                is LogRow.Section -> null
            }?.takeIf { it.number in range }
        }
    }

    /** failed steps, or all if nothing failed and there are few */
    fun initiallyOpen(log: ParsedLog): Set<Int> {
        val failed = log.sections.filter { it.state?.isFailure == true }.map { it.id }.toSet()
        return failed.ifEmpty { if (log.sections.size <= 1) log.sections.map { it.id }.toSet() else emptySet() }
    }

    /** -1 if not found */
    fun indexOf(rows: List<LogRow>, line: Int): Int = rows.indexOfFirst {
        (it is LogRow.Line && it.line.number == line) || (it is LogRow.GroupHeader && it.group.header.number == line)
    }
}
