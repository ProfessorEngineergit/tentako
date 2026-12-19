package io.github.professorengineergit.tentako.features.pulls

/** [NOTE] is git's "\ No newline at end of file" */
enum class LineKind { CONTEXT, ADDED, DELETED, NOTE }

enum class Side { LEFT, RIGHT }

/** [index] counts across the whole file, hunk headers excluded. Numbers null where the line doesn't exist on that side */
data class DiffLine(
    val kind: LineKind,
    val text: String,
    val oldNumber: Int?,
    val newNumber: Int?,
    val index: Int,
    val hunk: Int,
) {
    /** removed lines go left, everything else right */
    val side: Side get() = if (kind == LineKind.DELETED) Side.LEFT else Side.RIGHT

    val number: Int? get() = if (kind == LineKind.DELETED) oldNumber else newNumber

    val commentable: Boolean get() = kind != LineKind.NOTE && number != null
}

data class Hunk(
    val header: String,
    val oldStart: Int,
    val oldCount: Int,
    val newStart: Int,
    val newCount: Int,
    /** function/section name git prints after the second @@ */
    val section: String,
    val lines: List<DiffLine>,
) {
    /** whitespace-only change */
    val whitespaceOnly: Boolean
        get() {
            val removed = lines.filter { it.kind == LineKind.DELETED }
            val added = lines.filter { it.kind == LineKind.ADDED }
            if (removed.isEmpty() && added.isEmpty()) return false
            return squash(removed) == squash(added)
        }

    private fun squash(lines: List<DiffLine>) = lines.joinToString("") { line -> line.text.filterNot { it.isWhitespace() } }
}

data class SplitRow(val left: DiffLine?, val right: DiffLine?)

data class CommentAnchor(val line: Int, val side: Side, val startLine: Int? = null, val startSide: Side? = null) {
    val isRange: Boolean get() = startLine != null
}

/** parses the per-file `patch` field */
object Diff {
    private val header = Regex("""^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@ ?(.*)$""")

    fun parse(patch: String?): List<Hunk> {
        if (patch.isNullOrEmpty()) return emptyList()
        val raw = patch.replace("\r\n", "\n").split('\n')
        // trailing newline leaves an empty last element
        val rows = if (raw.isNotEmpty() && raw.last().isEmpty()) raw.dropLast(1) else raw
        val hunks = mutableListOf<Hunk>()
        var lines = mutableListOf<DiffLine>()
        var current: MatchResult? = null
        var old = 0
        var new = 0
        var index = 0

        fun close() {
            val match = current ?: return
            val (oldStart, oldCount, newStart, newCount, section) = match.destructured
            hunks += Hunk(
                header = match.value,
                oldStart = oldStart.toInt(), oldCount = oldCount.ifEmpty { "1" }.toInt(),
                newStart = newStart.toInt(), newCount = newCount.ifEmpty { "1" }.toInt(),
                section = section.trim(), lines = lines,
            )
            lines = mutableListOf()
        }

        for (row in rows) {
            val match = header.matchEntire(row)
            if (match != null) {
                close()
                current = match
                old = match.groupValues[1].toInt()
                new = match.groupValues[3].toInt()
                continue
            }
            if (current == null) continue // "diff --git", "index", "---", "+++" before the first hunk
            val hunk = hunks.size
            val line = when (row.firstOrNull()) {
                '+' -> DiffLine(LineKind.ADDED, row.substring(1), null, new++, index, hunk)
                '-' -> DiffLine(LineKind.DELETED, row.substring(1), old++, null, index, hunk)
                '\\' -> DiffLine(LineKind.NOTE, row.substring(1).trim(), null, null, index, hunk)
                ' ' -> DiffLine(LineKind.CONTEXT, row.substring(1), old++, new++, index, hunk)
                // some tools strip the single space of an empty context line
                null -> DiffLine(LineKind.CONTEXT, "", old++, new++, index, hunk)
                else -> DiffLine(LineKind.CONTEXT, row, old++, new++, index, hunk)
            }
            lines += line
            index++
        }
        close()
        return hunks
    }

    fun split(hunk: Hunk): List<SplitRow> {
        val rows = mutableListOf<SplitRow>()
        val removed = mutableListOf<DiffLine>()
        val added = mutableListOf<DiffLine>()
        fun flush() {
            for (i in 0 until maxOf(removed.size, added.size)) rows += SplitRow(removed.getOrNull(i), added.getOrNull(i))
            removed.clear()
            added.clear()
        }
        for (line in hunk.lines) {
            when (line.kind) {
                LineKind.DELETED -> {
                    if (added.isNotEmpty()) flush()
                    removed += line
                }
                LineKind.ADDED -> added += line
                LineKind.CONTEXT -> {
                    flush()
                    rows += SplitRow(line, line)
                }
                LineKind.NOTE -> Unit
            }
        }
        flush()
        return rows
    }

    /** GitHub only takes ranges inside one hunk, so null across hunks */
    fun anchor(first: DiffLine, last: DiffLine): CommentAnchor? {
        if (!first.commentable || !last.commentable || first.hunk != last.hunk) return null
        val (start, end) = if (first.index <= last.index) first to last else last to first
        if (start.index == end.index) return CommentAnchor(end.number!!, end.side)
        return CommentAnchor(end.number!!, end.side, start.number!!, start.side)
    }

    fun place(hunks: List<Hunk>, side: Side, line: Int): DiffLine? {
        val all = hunks.asSequence().flatMap { it.lines }
        return when (side) {
            Side.RIGHT -> all.firstOrNull { it.kind != LineKind.DELETED && it.newNumber == line }
            Side.LEFT -> all.firstOrNull { it.kind == LineKind.DELETED && it.oldNumber == line }
                ?: all.firstOrNull { it.kind == LineKind.CONTEXT && it.oldNumber == line }
        }
    }

    fun covered(hunks: List<Hunk>, anchor: CommentAnchor): List<DiffLine> {
        val end = place(hunks, anchor.side, anchor.line) ?: return emptyList()
        val start = if (anchor.startLine != null) place(hunks, anchor.startSide ?: anchor.side, anchor.startLine) ?: end else end
        return hunks[end.hunk].lines.filter { it.index in start.index..end.index && it.kind != LineKind.NOTE }
    }

    /** ```suggestion prefilled with the current text, like GitHub. New-side lines only */
    fun suggestion(lines: List<DiffLine>): String? {
        val kept = lines.filter { it.kind != LineKind.DELETED }
        if (kept.isEmpty()) return null
        return "```suggestion\n" + kept.joinToString("\n") { it.text } + "\n```"
    }

    /** changed span (between common prefix and suffix) of each paired removed/added line, by index */
    fun changes(hunks: List<Hunk>): Map<Int, IntRange> {
        val out = HashMap<Int, IntRange>()
        for (hunk in hunks) for (row in split(hunk)) {
            val old = row.left ?: continue
            val new = row.right ?: continue
            if (old.kind != LineKind.DELETED || new.kind != LineKind.ADDED) continue
            val a = old.text
            val b = new.text
            var start = 0
            while (start < a.length && start < b.length && a[start] == b[start]) start++
            var end = 0
            while (end < a.length - start && end < b.length - start && a[a.length - 1 - end] == b[b.length - 1 - end]) end++
            // mostly different lines read better without a highlight
            val changedA = a.length - start - end
            val changedB = b.length - start - end
            if (start + end < 3) continue
            if (changedA > 0) out[old.index] = start until a.length - end
            if (changedB > 0) out[new.index] = start until b.length - end
        }
        return out
    }

    fun expandTabs(text: String, width: Int): String {
        if ('\t' !in text) return text
        val out = StringBuilder()
        for (c in text) {
            if (c == '\t') {
                val spaces = width - out.length % width
                repeat(spaces) { out.append(' ') }
            } else {
                out.append(c)
            }
        }
        return out.toString()
    }
}
