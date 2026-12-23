package io.github.professorengineergit.tentako.features.people.markdown

// scanners that pass over the text once: comments can hold 65,000 characters, and patterns that look for a
// missing end from every start would freeze the phone

/** follows ``` and ~~~ blocks line by line, also inside list items and quotes */
internal class Fences {
    private var marker: String? = null
    private var quoted = false

    /** true while the line belongs to a code block, its first and last line included */
    fun take(line: String): Boolean {
        val open = marker
        if (open == null) {
            val start = start(line) ?: return false
            marker = start.marker
            quoted = start.quoted
            return true
        }
        // the quote is over, and the code with it
        if (quoted && !line.trimStart().startsWith(">")) {
            marker = null
            return take(line)
        }
        if (closes(line, open)) marker = null
        return true
    }

    class Start(val marker: String, val language: String, val quoted: Boolean, val plain: Boolean)

    companion object {
        /** [Start.plain]: at most three spaces in front, so the block stands on its own */
        fun start(line: String): Start? {
            var i = 0
            var quoted = false
            var plain = true
            while (i < line.length) {
                val c = line[i]
                val next = line.getOrNull(i + 1)
                when {
                    c == ' ' -> i++
                    c == '\t' -> { plain = false; i++ }
                    c == '>' -> { quoted = true; plain = false; i++ }
                    (c == '-' || c == '*' || c == '+') && next == ' ' -> { plain = false; i++ }
                    c.isDigit() -> {
                        var k = i
                        while (k < line.length && k - i < 9 && line[k].isDigit()) k++
                        if ((line.getOrNull(k) != '.' && line.getOrNull(k) != ')') || line.getOrNull(k + 1) != ' ') return null
                        plain = false
                        i = k + 1
                    }
                    else -> break
                }
            }
            val mark = line.getOrNull(i)?.takeIf { it == '`' || it == '~' } ?: return null
            if (i > 3) plain = false
            var end = i
            while (end < line.length && line[end] == mark) end++
            if (end - i < 3) return null
            val info = line.substring(end)
            if ('`' in info && mark == '`') return null
            return Start(line.substring(i, end), info.trim().substringBefore(' ').substringBefore('{').lowercase(), quoted, plain)
        }

        fun closes(line: String, marker: String): Boolean {
            val t = line.trimStart(' ', '\t', '>').trimEnd()
            return t.length >= marker.length && t.all { it == marker[0] }
        }
    }
}

private val listMarker = Regex("^\\s*([-*+]|\\d{1,9}[.)])\\s")

/** which lines are code because of their indentation. inside a list the same indentation is plain text */
internal fun indentedCode(lines: List<String>): BooleanArray {
    val code = BooleanArray(lines.size)
    var list = false
    var blank = true
    var before = false
    lines.forEachIndexed { i, line ->
        if (line.isBlank()) { blank = true; return@forEachIndexed }
        var width = 0
        for (c in line) { if (c == ' ') width++ else if (c == '\t') width += 4 else break }
        val deep = width >= if (list) 8 else 4
        if (deep && (blank || before)) {
            code[i] = true
        } else if (width < 4) {
            list = listMarker.containsMatchIn(line) || (list && (width >= 2 || !blank))
        }
        before = code[i]
        blank = false
    }
    return code
}

/** calls [code] for every `code span`, [comment] for every HTML comment and copies the rest */
internal fun mapSpans(text: String, comment: (String) -> String, code: (String) -> String): String {
    if ('`' !in text && "<!--" !in text) return text
    class Run(val at: Int, val length: Int)
    val runs = ArrayList<Run>()
    var i = 0
    while (i < text.length) {
        if (text[i] != '`') { i++; continue }
        val start = i
        while (i < text.length && text[i] == '`') i++
        runs += Run(start, i - start)
    }
    // the next run of the same length ends a span, unless a blank line comes first
    val partner = IntArray(runs.size) { -1 }
    val latest = HashMap<Int, Int>()
    for (r in runs.indices.reversed()) {
        partner[r] = latest[runs[r].length] ?: -1
        latest[runs[r].length] = r
    }
    val out = StringBuilder(text.length)
    var at = 0
    var run = 0
    var comments = true
    while (at < text.length) {
        while (run < runs.size && runs[run].at < at) run++
        val nextRun = runs.getOrNull(run)?.at ?: text.length
        val nextComment = if (comments) text.indexOf("<!--", at).let { if (it < 0) { comments = false; text.length } else it } else text.length
        if (nextRun == text.length && nextComment == text.length) break
        if (nextComment < nextRun) {
            val end = text.indexOf("-->", nextComment + 4)
            if (end < 0) { comments = false; continue }
            out.append(text, at, nextComment).append(comment(text.substring(nextComment, end + 3)))
            at = end + 3
            continue
        }
        val open = runs[run]
        val close = partner[run].takeIf { it >= 0 }?.let { runs[it] }
        val blankLine = if (close == null) -1 else blankLineBefore(text, open.at, close.at)
        if (close == null || blankLine >= 0) {
            out.append(text, at, open.at + open.length)
            at = open.at + open.length
        } else {
            out.append(text, at, open.at).append(code(text.substring(open.at, close.at + close.length)))
            at = close.at + close.length
        }
    }
    return out.append(text, at, text.length).toString()
}

private fun blankLineBefore(text: String, from: Int, to: Int): Int {
    var line = text.indexOf('\n', from)
    while (line in 0 until to) {
        var k = line + 1
        while (k < to && (text[k] == ' ' || text[k] == '\t')) k++
        if (k < to && text[k] == '\n') return line
        line = text.indexOf('\n', line + 1)
    }
    return -1
}

/**
 * replaces `open … close`. an opening tag without an end stays, and a missing end is looked for only once.
 * [change] gets the tag, what is inside and the character after the end
 */
internal inline fun replacePairs(text: String, open: Regex, close: (MatchResult) -> String, change: (MatchResult, String, Char?) -> String): String {
    val missing = HashSet<String>()
    val out = StringBuilder()
    var at = 0
    var from = 0
    while (from <= text.length) {
        val m = open.find(text, from) ?: break
        val tag = close(m)
        val end = if (tag in missing) -1 else text.indexOf(tag, m.range.last + 1, ignoreCase = true)
        if (end < 0) {
            missing += tag
            from = m.range.last + 1
            continue
        }
        out.append(text, at, m.range.first).append(change(m, text.substring(m.range.last + 1, end), text.getOrNull(end + tag.length)))
        at = end + tag.length
        from = at
    }
    return if (at == 0) text else out.append(text, at, text.length).toString()
}
