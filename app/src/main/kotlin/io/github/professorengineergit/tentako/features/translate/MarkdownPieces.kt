package io.github.professorengineergit.tentako.features.translate

import io.github.professorengineergit.tentako.features.people.markdown.Fences
import io.github.professorengineergit.tentako.features.people.markdown.indentedCode

/** a Markdown text taken apart: what can be translated, and everything around it that has to stay as it is */
internal class MarkdownPieces private constructor(private val parts: List<Part>) {
    private sealed interface Part
    private class Fixed(val text: String) : Part
    private class Words(val sentence: Sentence, val cell: Boolean) : Part

    private val sentences = parts.filterIsInstance<Words>()

    /** one line each */
    val texts: List<String> get() = sentences.map { it.sentence.marked }

    /** the translator lost a mark in these, they are asked for again bit by bit: index of the text to its bits */
    fun broken(translated: List<String>): Map<Int, List<String>> =
        sentences.indices.filter { sentences[it].sentence.fill(translated[it]) == null }.associateWith { sentences[it].sentence.bits }

    fun build(translated: List<String>, bits: Map<Int, List<String>> = emptyMap()): String {
        var n = 0
        return buildString {
            parts.forEach { part ->
                when (part) {
                    is Fixed -> append(part.text)
                    is Words -> {
                        val i = n++
                        val text = part.sentence.fill(translated[i]) ?: bits[i]?.let(part.sentence::fillBits) ?: part.sentence.original
                        append(if (part.cell && '|' !in part.sentence.original) text.replace("|", "\\|") else text)
                    }
                }
            }
        }
    }

    companion object {
        // list marks, quotes, headings and footnotes in front of a line
        private val lead = Regex("""^(?:\s*(?:>|[-*+](?=\s)(?:\s+\[[ xX]](?=\s))?|\d{1,9}[.)](?=\s)|#{1,6}(?=\s)|\[\^[^\]\s]+]:))*\s*""")
        private val rule = Regex("""^\s*>?\s*\|?\s*:?-+:?\s*(?:\|\s*:?-+:?\s*)*\|?\s*$""")
        private val definition = Regex("""^\s{0,3}\[[^\]^][^\]]*]:\s*\S+.*$""")
        private val alert = Regex("""^\s*>\s*\[!\w+]\s*$""")
        private val underline = Regex("""^\s{0,3}(?:=+|-+)\s*$""")

        /** [breaks] = every line stands for itself, as in comments. In files a paragraph runs over several lines */
        fun of(markdown: String, breaks: Boolean): MarkdownPieces {
            val lines = markdown.split('\n')
            val indented = indentedCode(lines)
            val tables = tables(lines)
            val fences = Fences()
            val parts = mutableListOf<Part>()
            val fixed = StringBuilder()
            // inside a tag or comment that runs over several lines, or a <pre>
            var until: String? = null

            fun fix() { if (fixed.isNotEmpty()) { parts += Fixed(fixed.toString()); fixed.clear() } }
            fun words(text: String, cell: Boolean = false) {
                val sentence = Sentence.of(text)
                if (sentence == null) { fixed.append(text); return }
                fixed.append(sentence.before)
                fix()
                parts += Words(sentence, cell)
                fixed.append(sentence.after)
            }

            var i = 0
            while (i < lines.size) {
                if (i > 0) fixed.append('\n')
                val line = lines[i]
                val end = until
                if (end != null) {
                    fixed.append(line)
                    if (line.contains(end, ignoreCase = true)) until = null
                    i++
                    continue
                }
                if (fences.take(line) || indented[i] || line.isBlank() || line.none(Char::isLetter) || definition.matches(line) || alert.matches(line)) {
                    fixed.append(line)
                    i++
                    continue
                }
                val open = openEnd(line)
                if (open != null) {
                    until = open
                    fixed.append(line)
                    i++
                    continue
                }
                if (tables[i]) {
                    cells(line).forEachIndexed { n, cell ->
                        if (n > 0) fixed.append('|')
                        words(cell, cell = true)
                    }
                    i++
                    continue
                }
                val mark = lead.find(line)?.value.orEmpty()
                fixed.append(mark)
                var text = line.substring(mark.length)
                // "# Ink" on top of a README is a name
                if (!breaks && parts.isEmpty() && mark.trim() == "#" && text.trim().none(Char::isWhitespace)) {
                    fixed.append(text)
                    i++
                    continue
                }
                if (!breaks && !mark.contains('#')) {
                    while (i + 1 < lines.size && joins(text, lines[i + 1]) && !tables[i + 1] && Fences.start(lines[i + 1]) == null && !(i + 2 < lines.size && underline.matches(lines[i + 2]))) {
                        text = text.trimEnd() + " " + lines[++i].trim()
                    }
                }
                words(text)
                i++
            }
            fix()
            return MarkdownPieces(parts)
        }

        private fun joins(text: String, next: String): Boolean =
            next.isNotBlank() && !text.endsWith("  ") && !text.endsWith("\\") && !text.trimEnd().endsWith(">") && !next.trimStart().startsWith("<") && lead.find(next)?.value.isNullOrBlank() &&
                !underline.matches(next) && !definition.matches(next) && openEnd(next) == null

        /** what ends the comment, tag or code that starts in this line and doesn't end in it */
        private fun openEnd(line: String): String? {
            val comment = line.lastIndexOf("<!--")
            if (comment >= 0 && line.indexOf("-->", comment) < 0) return "-->"
            for (tag in listOf("pre", "svg", "style", "script")) {
                val at = line.lastIndexOf("<$tag", ignoreCase = true)
                if (at >= 0 && line.indexOf("</$tag", at, ignoreCase = true) < 0) return "</$tag"
            }
            val tag = line.lastIndexOf('<')
            return if (tag >= 0 && line.getOrNull(tag + 1)?.isLetter() == true && line.indexOf('>', tag) < 0 && unclosedTag.containsMatchIn(line.substring(tag))) ">" else null
        }

        private val unclosedTag = Regex("""^<[a-zA-Z][\w-]*(?:\s+[\w-]+=.*)?\s*$""")

        private fun tables(lines: List<String>): BooleanArray {
            val table = BooleanArray(lines.size)
            for (i in 1 until lines.size) {
                if ('|' !in lines[i] || '|' !in lines[i - 1] || !rule.matches(lines[i])) continue
                table[i - 1] = true
                var k = i
                while (k < lines.size && lines[k].isNotBlank() && '|' in lines[k]) table[k++] = true
            }
            return table
        }

        private fun cells(line: String): List<String> {
            val cells = mutableListOf<String>()
            val cell = StringBuilder()
            var code = false
            line.forEachIndexed { i, c ->
                if (c == '`') code = !code
                if (c == '|' && line.getOrNull(i - 1) != '\\' && !(code && line.indexOf('`', i) >= 0)) { cells += cell.toString(); cell.clear() } else cell.append(c)
            }
            return cells + cell.toString()
        }
    }
}

/**
 * A line without what a translator must not touch: code, links, tags and names became `{0}`, `{1}`.
 * [before] and [after] are what stood at its edges
 */
internal class Sentence private constructor(
    val before: String, val after: String, val original: String, val marked: String,
    private val kept: List<String>, private val pairs: List<Pair<Int, Int>>,
) {
    /** the words between the marks */
    val bits: List<String> get() = marked.split(mark).filter { it.any(Char::isLetter) }.map { it.trim() }

    /** null when a mark is missing, doubled, or a link closes before it opens */
    fun fill(translated: String): String? {
        val found = mark.findAll(translated).map { it.groupValues[1].toIntOrNull() ?: -1 }.toList()
        if (found.size != kept.size || found.toSet() != kept.indices.toSet()) return null
        if (pairs.any { (open, close) -> found.indexOf(open) > found.indexOf(close) }) return null
        val text = mark.replace(emphasis(translated.replace('\n', ' ').trim())) { Regex.escapeReplacement(kept[it.groupValues[1].toInt()]) }
        // "[ docs ](…)" for "[docs](…)"
        return if (pairs.isEmpty()) text else text.replace(Regex("""(?<!\w)\[\s+"""), "[").replace(Regex("""\s+]\("""), "](")
    }

    fun fillBits(bits: List<String>): String {
        var n = 0
        val out = StringBuilder()
        var at = 0
        fun words(text: String) {
            if (text.none(Char::isLetter)) { out.append(text); return }
            val bit = bits.getOrNull(n++)?.replace(mark, "")?.trim() ?: text.trim()
            out.append(text.takeWhile(Char::isWhitespace)).append(emphasis(bit, text)).append(text.takeLastWhile(Char::isWhitespace))
        }
        mark.findAll(marked).forEach {
            words(marked.substring(at, it.range.first))
            out.append(kept[it.groupValues[1].toInt()])
            at = it.range.last + 1
        }
        words(marked.substring(at))
        return out.toString()
    }

    /** stars that came back apart from their word, or not at all, would show up as stars */
    private fun emphasis(text: String, from: String = marked): String {
        var t = text
        for (sign in listOf("**", "__", "~~")) {
            val had = from.split(sign).size - 1
            if (had == 0) continue
            val has = t.split(sign).size - 1
            t = if (has != had || has % 2 != 0) t.replace(sign, "") else Regex(Regex.escape(sign) + """\s*(.+?)\s*""" + Regex.escape(sign)).replace(t) { sign + it.groupValues[1] + sign }
        }
        return t
    }

    companion object {
        private val mark = Regex("""\{\s?(\d{1,3})\s?\}""")

        private val untouched = Regex(
            listOf(
                """(`+)(?!`).*?(?<!`)\1(?!`)""", // code
                """<!--.*?-->""", """</?[a-zA-Z][^<>]*>""", """<https?://[^>\s]+>""",
                """!\[[^\]]*]\((?:[^()\s]|\([^()]*\))*(?:\s+"[^"]*")?\)""", """!\[[^\]]*]\[[^\]]*]""", // pictures
                """]\((?:[^()\s]|\([^()]*\))*(?:\s+(?:"[^"]*"|'[^']*'))?\)""", """](?:\[[^\]]*])""", // the end of a link
                """\[\^[^\]]+]""", """\$\$.+?\$\$""", """\$(?=\S)[^$]*[^\s$]\$(?!\d)""",
                """\b(?:https?://|www\.)[^\s<>()]+(?:\([^\s<>()]*\)[^\s<>()]*)*""", """[\w.+-]+@[\w-]+\.[\w.-]+\w""",
                """(?<![\w/])@[A-Za-z\d][\w-]*(?:/[\w.-]+)?""", """(?<![\w/])(?:[\w.-]+/[\w.-]+)?#\d+\b""", """(?<!\w):[a-z\d_+-]+:(?!\w)""",
                """[\p{L}\p{N}]+(?:_+[\p{L}\p{N}]+)+""", """\{\s?\d{1,3}\s?\}""", """&[a-zA-Z]+;|&#\d+;""",
            ).joinToString("|"),
        )

        /** null when there are no words in it */
        fun of(line: String): Sentence? {
            class Span(val from: Int, val to: Int)

            val spans = untouched.findAll(line).map { Span(it.range.first, it.range.last + 1) }.toMutableList()
            // the [ that belongs to each ](…)
            val links = mutableListOf<Pair<Span, Span>>()
            spans.toList().filter { line[it.from] == ']' }.forEach { close ->
                val open = (close.from - 1 downTo 0).firstOrNull { at -> line[at] == '[' && spans.none { at in it.from until it.to } } ?: return@forEach
                links += Span(open, open + 1).also { spans += it } to close
            }
            spans.sortBy { it.from }
            // neighbours share one mark
            val marks = mutableListOf<Span>()
            spans.forEach { s ->
                val last = marks.lastOrNull()
                if (last != null && last.to == s.from) marks[marks.lastIndex] = Span(last.from, s.to) else marks += s
            }
            fun markOf(s: Span) = marks.indexOfFirst { s.from >= it.from && s.to <= it.to }
            val pairs = links.map { (a, b) -> markOf(a) to markOf(b) }.filter { it.first != it.second }

            // what stands at the edges stays there. Half a link can only go together with its other half
            var from = 0
            var to = line.length
            var first = 0
            var last = marks.size
            while (true) {
                while (from < to && line[from].isWhitespace()) from++
                while (to > from && line[to - 1].isWhitespace()) to--
                val head = marks.getOrNull(first)?.takeIf { first < last && it.from == from }
                val tail = marks.getOrNull(last - 1)?.takeIf { first < last && it.to == to }
                val headPairs = pairs.filter { it.first == first || it.second == first }
                val tailPairs = pairs.filter { it.first == last - 1 || it.second == last - 1 }
                when {
                    head != null && headPairs.isEmpty() -> { from = head.to; first++ }
                    tail != null && tailPairs.isEmpty() -> { to = tail.from; last-- }
                    head != null && tail != null && first < last - 1 && headPairs == listOf(first to last - 1) && tailPairs == headPairs -> { from = head.to; to = tail.from; first++; last-- }
                    else -> break
                }
            }
            if (from >= to) return null
            val inner = marks.subList(first, last)
            val text = StringBuilder()
            var at = from
            inner.forEachIndexed { n, s ->
                text.append(line, at, s.from).append("{$n}")
                at = s.to
            }
            text.append(line, at, to)
            if (text.replace(mark, "").count(Char::isLetter) < 2 && text.none { Character.isIdeographic(it.code) }) return null
            return Sentence(
                line.substring(0, from), line.substring(to), line.substring(from, to), text.toString(), inner.map { line.substring(it.from, it.to) },
                pairs.map { it.first - first to it.second - first }.filter { it.first >= 0 && it.second < inner.size },
            )
        }
    }
}
