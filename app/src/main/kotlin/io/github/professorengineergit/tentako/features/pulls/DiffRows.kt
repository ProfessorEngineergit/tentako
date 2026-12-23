package io.github.professorengineergit.tentako.features.pulls

class FileView(val file: FileChange) {
    val hunks: List<Hunk> = Diff.parse(file.patch)
    val splitRows: List<List<SplitRow>> = hunks.map(Diff::split)
    val changes: Map<Int, IntRange> = Diff.changes(hunks)
    val lineCount: Int = hunks.sumOf { it.lines.size }
    // so all lines of a file scroll sideways together
    val columns: Int = hunks.maxOfOrNull { h -> h.lines.maxOfOrNull { Diff.columns(Diff.shown(it.text, 8)) } ?: 0 } ?: 0
    val maxNumber: Int = hunks.maxOfOrNull { maxOf(it.nextOld, it.nextNew) } ?: 0
    val path: String get() = file.filename
    // big diffs wait for a tap
    val large: Boolean get() = lineCount > LARGE_LINES

    fun line(index: Int): DiffLine? = hunks.firstNotNullOfOrNull { h -> h.lines.firstOrNull { it.index == index } }

    companion object {
        const val LARGE_LINES = 400
    }
}

// stable keys so the list animates and keeps position
sealed interface DiffRow {
    val key: String
    val file: Int

    data class Header(override val file: Int) : DiffRow { override val key get() = "f$file" }
    /** no patch (binary/too large) or large diff not loaded yet */
    data class Notice(override val file: Int, val large: Boolean) : DiffRow { override val key get() = "n$file" }
    data class Outdated(override val file: Int) : DiffRow { override val key get() = "o$file" }
    data class OnFile(override val file: Int) : DiffRow { override val key get() = "a$file" }
    data class HunkHeader(override val file: Int, val hunk: Int) : DiffRow { override val key get() = "h$file:$hunk" }
    data class Whitespace(override val file: Int, val hunk: Int) : DiffRow { override val key get() = "w$file:$hunk" }
    data class Unified(override val file: Int, val line: DiffLine) : DiffRow { override val key get() = "l$file:${line.index}" }
    data class Split(override val file: Int, val hunk: Int, val row: Int, val pair: SplitRow) : DiffRow { override val key get() = "s$file:$hunk:$row" }
    data class Comments(override val file: Int, val line: Int) : DiffRow { override val key get() = "c$file:$line" }
    data class End(override val file: Int) : DiffRow { override val key get() = "e$file" }
    /** gap before [hunk]; `hunks.size` = after the last one */
    data class Expand(override val file: Int, val hunk: Int, val remaining: Int?) : DiffRow { override val key get() = "x$file:$hunk" }
    data class Extra(override val file: Int, val line: DiffLine) : DiffRow { override val key get() = "xl$file:${line.newNumber}" }
}

data class Expansion(val lines: List<String>?, val revealed: Map<Int, Int>)

/** in new-file line numbers */
internal data class Gap(val first: Int, val last: Int?, val oldOffset: Int)

internal object Gaps {
    const val STEP = 20

    /** [h] == `hunks.size` means after the last hunk */
    fun of(hunks: List<Hunk>, h: Int, total: Int?): Gap? {
        if (hunks.isEmpty()) return null
        return if (h < hunks.size) {
            val hunk = hunks[h]
            Gap(if (h == 0) 1 else hunks[h - 1].nextNew, hunk.firstNew - 1, hunk.firstOld - hunk.firstNew)
        } else {
            val prev = hunks.last()
            Gap(prev.nextNew, total, prev.nextOld - prev.nextNew)
        }
    }

    /** above a hunk they grow upwards, after the last one downwards, like GitHub */
    fun revealed(gap: Gap, h: Int, hunks: Int, count: Int, lines: List<String>?, file: Int): Pair<List<DiffLine>, Int?> {
        val last = gap.last
        if (lines == null) return emptyList<DiffLine>() to null
        val end = (last ?: lines.size).coerceAtMost(lines.size)
        val size = (end - gap.first + 1).coerceAtLeast(0)
        val shown = count.coerceAtMost(size)
        val range = if (h < hunks) (end - shown + 1)..end else gap.first until gap.first + shown
        val out = range.map { n ->
            // negative indexes so they never clash with diff lines, comments or word changes
            DiffLine(LineKind.CONTEXT, lines[n - 1], n + gap.oldOffset, n, -n - 1, -1)
        }
        return out to (size - shown)
    }
}

/** rows and the files their numbers mean, always from the same moment */
class DiffContent(val views: List<FileView>, val rows: List<DiffRow>) {
    /** index of each file's header in [rows] */
    val starts: IntArray = IntArray(views.size).also { out -> rows.forEachIndexed { i, row -> if (row is DiffRow.Header) out[row.file] = i } }

    fun end(file: Int): Int = if (file + 1 < starts.size) starts[file + 1] else rows.size
}

object DiffRows {
    /** [anchored]: per path, line indexes with comments below them */
    fun build(
        files: List<FileView>,
        collapsed: Set<String>,
        loadedLarge: Set<String>,
        split: Boolean,
        showWhitespace: Boolean,
        anchored: (String) -> Set<Int>,
        hasOutdated: (String) -> Boolean,
        hasOnFile: (String) -> Boolean = { false },
        expansion: ((FileView) -> Expansion?)? = null,
    ): List<DiffRow> {
        val rows = ArrayList<DiffRow>()
        files.forEachIndexed { f, view ->
            rows += DiffRow.Header(f)
            if (view.path in collapsed) return@forEachIndexed
            if (hasOnFile(view.path)) rows += DiffRow.OnFile(f)
            if (hasOutdated(view.path)) rows += DiffRow.Outdated(f)
            if (view.hunks.isEmpty() || (view.large && view.path !in loadedLarge)) {
                rows += DiffRow.Notice(f, large = view.hunks.isNotEmpty())
                rows += DiffRow.End(f)
                return@forEachIndexed
            }
            val marks = anchored(view.path)
            // nothing around the hunks of a file that is all new or all gone
            val more = if (view.file.status == FileStatus.REMOVED || view.file.status == FileStatus.ADDED) null else expansion?.invoke(view)
            fun gap(h: Int) {
                more ?: return
                val gap = Gaps.of(view.hunks, h, more.lines?.size) ?: return
                if (gap.last != null && gap.last < gap.first) return
                val (lines, remaining) = Gaps.revealed(gap, h, view.hunks.size, more.revealed[h] ?: 0, more.lines, f)
                val expand = if (remaining == null || remaining > 0) DiffRow.Expand(f, h, remaining) else null
                if (h < view.hunks.size) {
                    expand?.let { rows += it }
                    lines.forEach { rows += DiffRow.Extra(f, it) }
                } else {
                    lines.forEach { rows += DiffRow.Extra(f, it) }
                    expand?.let { rows += it }
                }
            }
            view.hunks.forEachIndexed { h, hunk ->
                gap(h)
                rows += DiffRow.HunkHeader(f, h)
                if (!showWhitespace && hunk.whitespaceOnly && hunk.lines.none { it.index in marks }) {
                    rows += DiffRow.Whitespace(f, h)
                    return@forEachIndexed
                }
                if (split) {
                    view.splitRows[h].forEachIndexed { r, pair ->
                        rows += DiffRow.Split(f, h, r, pair)
                        val left = pair.left?.index
                        val right = pair.right?.index
                        if (left != null && left in marks) rows += DiffRow.Comments(f, left)
                        if (right != null && right != left && right in marks) rows += DiffRow.Comments(f, right)
                    }
                } else {
                    hunk.lines.forEach { line ->
                        rows += DiffRow.Unified(f, line)
                        if (line.index in marks) rows += DiffRow.Comments(f, line.index)
                    }
                }
            }
            gap(view.hunks.size)
            rows += DiffRow.End(f)
        }
        return rows
    }
}
