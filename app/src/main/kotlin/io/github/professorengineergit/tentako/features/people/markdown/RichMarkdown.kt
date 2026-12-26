package io.github.professorengineergit.tentako.features.people.markdown

import io.github.professorengineergit.tentako.features.issues.TaskList
import io.github.professorengineergit.tentako.core.Hosts

enum class AlertKind { NOTE, TIP, IMPORTANT, WARNING, CAUTION }

sealed interface MdBlock {
    /** [anchor] = id of the heading the block starts with, [ids] = other names links can jump to, [box] = number of its first task */
    data class Text(val markdown: String, val anchor: String? = null, val center: Boolean = false, val ids: List<String> = emptyList(), val box: Int = 0) : MdBlock
    data class Mermaid(val source: String) : MdBlock
    data class Math(val tex: String) : MdBlock
    data class Alert(val kind: AlertKind, val blocks: List<MdBlock>) : MdBlock
    data class Details(val summary: String, val blocks: List<MdBlock>, val open: Boolean) : MdBlock
    data class Footnotes(val notes: List<Pair<String, String>>) : MdBlock
    // profile README banners, badges, stats cards
    data class Images(val items: List<MdImage>, val center: Boolean) : MdBlock
    data class Code(val language: String, val code: String) : MdBlock
    /** cells are inline markdown. align: 'l', 'c', 'r' */
    data class Table(val header: List<String>, val rows: List<List<String>>, val align: List<Char>) : MdBlock
}

/** sizes as written: CSS px or share of width */
data class MdImage(val src: String, val alt: String, val link: String?, val width: Int?, val height: Int?, val widthShare: Float?)

/** size of a picture inside a text. Markdown has no place for it, so it travels in the address */
data class InlineSize(val width: Int?, val height: Int?, val share: Float?) {
    val none get() = width == null && height == null && share == null

    /** counters and spacers: there, but not to be seen */
    val hidden get() = width == 0 || height == 0 || (width == 1 && (height ?: 1) == 1)

    fun on(url: String): String = if (none) url else "$url#size=${share?.let { "${Math.round(it * 100)}%" } ?: width ?: ""}x${height ?: ""}"

    companion object {
        private val suffix = Regex("#size=(\\d*)(%?)x(\\d*)$")

        /** address without the size, and the size */
        fun split(url: String): Pair<String, InlineSize> {
            val m = (if ("#size=" in url) suffix.find(url) else null) ?: return url to InlineSize(null, null, null)
            val number = m.groupValues[1].toIntOrNull()
            val percent = m.groupValues[2].isNotEmpty()
            return url.substring(0, m.range.first) to InlineSize(number.takeIf { !percent }, m.groupValues[3].toIntOrNull(), number?.takeIf { percent }?.div(100f))
        }

        fun of(width: String?, height: String?): InlineSize {
            fun clean(v: String?) = v?.trim()?.trimEnd(';')?.trim()
            fun px(v: String?) = clean(v)?.takeIf { !it.endsWith("%") }?.removeSuffix("px")?.trim()?.toFloatOrNull()?.takeIf { it >= 0f }?.coerceAtMost(4000f)?.toInt()
            val share = clean(width)?.takeIf { it.endsWith("%") }?.removeSuffix("%")?.toFloatOrNull()?.div(100f)
            return if (share == 0f) InlineSize(0, 0, null) else InlineSize(px(width), px(height), share?.coerceIn(0.05f, 1f))
        }
    }
}

/** [repository] = "owner/repo", needed for `#123` links */
data class MdOptions(
    val repository: String? = null,
    val dark: Boolean = false,
    val mermaid: Boolean = true,
    val math: Boolean = true,
    val smart: Boolean = true,
)

/** GFM -> blocks, plus the GitHub extras the md lib doesn't know (alerts, details, mermaid, math, footnotes, refs...) */
object RichMarkdown {
    private val alertStart = Regex("^ {0,3}>\\s*\\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)]\\s*$", RegexOption.IGNORE_CASE)
    private val footnoteDef = Regex("^ {0,3}\\[\\^([^\\]\\s]+)]:\\s?(.*)$")
    private val footnoteRef = Regex("\\[\\^([^\\]\\s]{1,200}+)](?!:)")
    private val openDetails = Regex("<details\\b", RegexOption.IGNORE_CASE)
    private val closeDetails = Regex("</details>", RegexOption.IGNORE_CASE)
    private val controls = Regex("[\u0000-\u0003]")

    /** deeper nesting than anybody writes stays text */
    private const val MAX_DEPTH = 10

    private class State(val options: MdOptions, val repository: String?) {
        val notes = mutableListOf<Pair<String, String>>()
        val slugs = HashMap<String, Int>()
    }

    fun parse(markdown: String, options: MdOptions = MdOptions()): List<MdBlock> {
        val clean = controls.replace(markdown, "").replace("\r\n", "\n").replace('\r', '\n')
        val state = State(options, options.repository)
        val blocks = numberTasks(blocks(resolveReferences(html(clean, options.dark)).split('\n'), state, 0, false))
        return if (state.notes.isEmpty()) blocks else numberFootnotes(blocks, state.notes) + MdBlock.Footnotes(state.notes)
    }

    private fun numberTasks(blocks: List<MdBlock>): List<MdBlock> {
        var next = 0
        fun number(all: List<MdBlock>): List<MdBlock> = all.map { b ->
            when (b) {
                is MdBlock.Text -> TaskList.of(b.markdown).size.let { if (it == 0) b else b.copy(box = next).also { _ -> next += it } }
                is MdBlock.Alert -> b.copy(blocks = number(b.blocks))
                is MdBlock.Details -> b.copy(blocks = number(b.blocks))
                else -> b
            }
        }
        return number(blocks)
    }

    private val referenceDef = Regex("^ {0,3}\\[([^\\]^][^\\]]*)]:\\s*<?([^\\s>]+)>?(\\s+[\"'(].*)?\\s*$")
    private val imageRef = Regex("!\\[([^\\[\\]]{0,500}+)](?:\\[([^\\[\\]]{0,200}+)])?(?![(:])")
    private val linkRef = Regex("(?<![!\\]\\\\])\\[((?:!\\[[^\\[\\]]{0,500}+]\\([^()\\s]{0,2000}+\\)|[^\\[\\]]){1,500}+)](?:\\[([^\\[\\]]{0,200}+)])?(?![(:])")

    /** `[text][label]` -> `[text](address)`, so the definitions need not follow every block, cell and alert around */
    private fun resolveReferences(text: String): String {
        if ("]:" !in text) return text
        val addresses = HashMap<String, String>()
        val lines = text.split('\n')
        val fences = Fences()
        val kept = lines.filter { line ->
            if (fences.take(line)) return@filter true
            val m = (if ("]:" in line) referenceDef.matchEntire(line) else null) ?: return@filter true
            addresses.putIfAbsent(label(m.groupValues[1]), m.groupValues[2])
            false
        }
        if (addresses.isEmpty()) return text
        fun address(shown: String, label: String) = addresses[label(label.ifEmpty { shown })]
        return outsideCode(kept) { chunk ->
            if ('[' !in chunk) return@outsideCode chunk
            val pictures = imageRef.replace(chunk) { m -> address(m.groupValues[1], m.groupValues[2])?.let { "![${m.groupValues[1]}]($it)" } ?: m.value }
            linkRef.replace(pictures) { m -> address(m.groupValues[1], m.groupValues[2])?.let { "[${m.groupValues[1]}]($it)" } ?: m.value }
        }
    }

    private fun label(text: String) = text.trim().lowercase().replace(Regex("\\s+"), " ")

    /** [change] sees everything but code: fenced, indented or `inline` */
    private fun outsideCode(lines: List<String>, change: (String) -> String): String {
        val out = StringBuilder()
        val prose = ArrayList<String>()
        fun flush() {
            if (prose.isEmpty()) return
            val code = ArrayList<String>()
            out.append(restore(change(shield(prose, code)), code)).append('\n')
            prose.clear()
        }
        val fences = Fences()
        for (line in lines) if (fences.take(line)) { flush(); out.append(line).append('\n') } else prose += line
        flush()
        return out.toString().removeSuffix("\n")
    }

    private val shielded = Regex("\u0003(\\d{1,7})\u0003")
    private fun hide(text: String, code: MutableList<String>): String { code += text; return "\u0003${code.size - 1}\u0003" }
    private fun restore(text: String, code: List<String>): String = if (code.isEmpty()) text else shielded.replace(text) { code[it.groupValues[1].toInt()] }

    /** takes code out of the text and drops comments */
    private fun shield(lines: List<String>, code: MutableList<String>): String {
        val indented = indentedCode(lines)
        val text = lines.indices.joinToString("\n") { if (indented[it]) hide(lines[it], code) else lines[it] }
        return mapSpans(text, comment = { "" }, code = { hide(it.replace('\n', ' '), code) })
    }

    // fast path for short comments
    private const val TITLE = """(?:\s+"[^"]{0,500}")?"""
    private const val URL = """<?([^)\s>]{1,2000}+)>?"""
    private val linkedImage = Regex("""\[!\[([^\]]{0,500}+)]\(\s*$URL$TITLE\s*\)]\(\s*$URL$TITLE\s*\)""")
    private val bareImage = Regex("""!\[([^\]]{0,500}+)]\(\s*$URL$TITLE\s*\)""")
    private val imageToken = Regex("""${linkedImage.pattern}|${bareImage.pattern}""")

    // image-only line
    internal fun imageLine(line: String): MdBlock.Images? {
        if ("![" !in line) return null
        val items = mutableListOf<MdImage>()
        val rest = StringBuilder()
        var at = 0
        for (m in imageToken.findAll(line)) {
            rest.append(line, at, m.range.first)
            at = m.range.last + 1
            val linked = m.groupValues[2].isNotEmpty()
            val (src, size) = InlineSize.split(m.groupValues[if (linked) 2 else 5])
            items += MdImage(src, m.groupValues[if (linked) 1 else 4], if (linked) m.groupValues[3] else null, size.width, size.height, size.share)
        }
        rest.append(line, at, line.length)
        if (items.isEmpty() || rest.toString().replace("&nbsp;", " ").isNotBlank()) return null
        return MdBlock.Images(items, center = false)
    }

    /** what a `code span` says, its backticks taken off */
    fun codeSpanText(span: String): String {
        val ticks = span.length - span.trimStart('`').length
        val inner = if (span.length > 2 * ticks) span.substring(ticks, span.length - ticks) else span
        val flat = inner.replace('\n', ' ')
        return if (flat.isNotBlank() && flat.length > 2 && flat.first() == ' ' && flat.last() == ' ') flat.substring(1, flat.length - 1) else flat
    }

    /** for readers who do not want pictures loaded */
    fun imagesAsLinks(markdown: String): String = if ("![" !in markdown) markdown else outsideCode(markdown.split('\n')) { chunk ->
        fun name(alt: String, src: String) = alt.ifBlank { InlineSize.split(src).first.substringBefore('?').substringAfterLast('/').ifEmpty { "…" } }
        val linked = linkedImage.replace(chunk) { m -> "[${name(m.groupValues[1], m.groupValues[2])}](${m.groupValues[3]})" }
        bareImage.replace(linked) { m -> if (InlineMath.isFormula(m.groupValues[2])) m.value else "[${name(m.groupValues[1], m.groupValues[2])}](${InlineSize.split(m.groupValues[2]).first})" }
    }

    /** text of a `# heading`, null for other lines */
    private fun headingText(line: String): String? {
        val start = line.trimStart(' ')
        if (line.length - start.length > 3 || !start.startsWith('#')) return null
        val rest = start.trimStart('#')
        if (start.length - rest.length > 6 || (!rest.startsWith(' ') && !rest.startsWith('\t'))) return null
        val text = rest.trim()
        return text.trimEnd('#').let { if (it != text && it.isNotEmpty() && it.last() != ' ') text else it.trimEnd() }.ifEmpty { null }
    }
    private val mdLink = Regex("""!?\[([^\]]{0,500}+)]\([^)]{0,2000}+\)""")

    // same ids github.com gives headings: spaces around a removed emoji stay as hyphens
    fun slug(title: String): String = title
        .replace(mdLink) { it.groupValues[1] }
        .replace(anyTag, "")
        .replace("`", "").replace("*", "")
        .trim()
        .lowercase()
        .filter { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' || (it.category == CharCategory.NON_SPACING_MARK && it !in '\uFE00'..'\uFE0F') || it.category == CharCategory.COMBINING_SPACING_MARK }
        .replace(' ', '-')

    /** what a tapped `#link` means, whatever way it is written */
    fun fragment(link: String): String = runCatching { java.net.URLDecoder.decode(link.removePrefix("#").replace("+", "%2B"), "UTF-8") }.getOrDefault(link)
        .removePrefix("user-content-").lowercase().filter { it !in '\uFE00'..'\uFE0F' }

    private val anyTag = Regex("<[^<>]+>")

    // src -> href
    fun imageLinks(markdown: String): Map<String, String> =
        if (!markdown.contains("[![")) emptyMap() else linkedImage.findAll(markdown).associate { it.groupValues[2] to it.groupValues[3] }

    fun isPlain(markdown: String): Boolean =
        markdown.none { it == '$' || it == '<' || it == '@' || it == '#' || it == ':' || it == '[' || it == '`' || it == '~' || it == '|' }

    private fun blocks(lines: List<String>, state: State, depth: Int, centered: Boolean): List<MdBlock> {
        val options = state.options
        val out = mutableListOf<MdBlock>()
        val text = StringBuilder()
        val indented = indentedCode(lines)
        var anchor: String? = null
        val ids = mutableListOf<String>()
        var centers = if (centered) 1 else 0
        // a line of pictures right below another one continues it, as in any paragraph
        var pictures = -1
        fun flush() {
            if (text.isNotBlank()) {
                out += MdBlock.Text(text.toString().trim('\n'), anchor, centers > 0, ids.toList())
                anchor = null
                ids.clear()
            }
            text.clear()
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val fence = Fences.start(line)
            if (fence != null && !indented[i]) {
                val fences = Fences()
                var end = i
                while (end < lines.size && fences.take(lines[end]) && (end == i || !Fences.closes(lines[end], fence.marker))) end++
                val closed = end < lines.size && Fences.closes(lines[end], fence.marker) && end > i
                val next = if (closed) end + 1 else end
                if (!fence.plain || (line.startsWith(" ") && text.isNotBlank())) {
                    // part of a list item or quote, stays with it as it is
                    for (k in i until next) text.append(lines[k]).append('\n')
                } else {
                    val body = lines.subList(i + 1, end).joinToString("\n")
                    flush()
                    out += when {
                        fence.language == "mermaid" && options.mermaid -> MdBlock.Mermaid(body)
                        fence.language == "math" && options.math -> MdBlock.Math(body.trim())
                        else -> MdBlock.Code(fence.language, body)
                    }
                }
                i = next
                continue
            }
            if (line.startsWith(MARK)) {
                when {
                    line == CENTER_ON -> { flush(); centers++ }
                    line == CENTER_OFF -> { flush(); if (centers > 0) centers-- }
                    line.startsWith(ID) -> { flush(); ids += line.removePrefix(ID) }
                    line.startsWith(IMAGES) -> { flush(); decodeImages(line)?.let { out += it.copy(center = it.center || centers > 0) } }
                }
                i++
                continue
            }
            if (indented[i]) {
                text.append(line).append('\n')
                i++
                continue
            }
            // badge lines get their own row so every link is tappable, other pictures only when nothing else is in the paragraph
            val row = imageLine(line)
            if (row != null && (row.items.any { it.link != null } || (text.isBlankEnd() && (i + 1 >= lines.size || lines[i + 1].isBlank() || lines[i + 1].startsWith(MARK) || imageLine(lines[i + 1]) != null)))) {
                flush()
                val last = out.lastOrNull()
                if (pictures == i - 1 && last is MdBlock.Images) out[out.lastIndex] = last.copy(items = last.items + row.items)
                else out += row.copy(center = centers > 0)
                pictures = i
                i++
                continue
            }
            // split at headings for #anchor links
            val heading = headingText(line)
            if (heading != null) {
                flush()
                val base = slug(heading)
                val n = state.slugs.merge(base, 1, Int::plus)!! - 1
                anchor = if (n == 0) base else "$base-$n"
            }
            if ('|' in line && i + 1 < lines.size && lines[i + 1].length < 5000 && tableRule.matches(lines[i + 1]) && cells(line).size == cells(lines[i + 1]).size) {
                val header = cells(line)
                val align = cells(lines[i + 1]).map { c -> val t = c.trim(); when { t.startsWith(':') && t.endsWith(':') -> 'c'; t.endsWith(':') -> 'r'; else -> 'l' } }
                var end = i + 2
                val rows = mutableListOf<List<String>>()
                while (end < lines.size && lines[end].isNotBlank() && '|' in lines[end]) {
                    val r = cells(lines[end])
                    rows += (r + List((header.size - r.size).coerceAtLeast(0)) { "" }).take(header.size)
                    end++
                }
                flush()
                out += MdBlock.Table(header.map { inline(it.trim(), options) }, rows.map { r -> r.map { inline(it.trim(), options) } }, align)
                i = end
                continue
            }
            val trimmed = line.trim()
            if (options.math && trimmed.startsWith("$$")) {
                val rest = trimmed.removePrefix("$$")
                if (rest.endsWith("$$") && rest.length > 2) {
                    flush(); out += MdBlock.Math(rest.removeSuffix("$$").trim()); i++; continue
                }
                // a formula ends in its paragraph, no need to look through the whole text
                var end = i + 1
                while (end < lines.size && lines[end].isNotBlank() && !lines[end].trim().endsWith("$$")) end++
                if (end < lines.size && lines[end].isNotBlank()) {
                    val inner = (listOf(rest) + lines.subList(i + 1, end) + lines[end].trim().removeSuffix("$$")).joinToString("\n")
                    flush(); out += MdBlock.Math(inner.trim()); i = end + 1; continue
                }
            }
            val alert = if (depth < MAX_DEPTH) alertStart.find(line) else null
            if (alert != null) {
                var end = i + 1
                val body = mutableListOf<String>()
                while (end < lines.size && lines[end].trimStart().startsWith(">")) {
                    body += lines[end].trimStart().removePrefix(">").removePrefix(" ")
                    end++
                }
                flush()
                out += MdBlock.Alert(AlertKind.valueOf(alert.groupValues[1].uppercase()), blocks(body, state, depth + 1, false))
                i = end
                continue
            }
            if (depth < MAX_DEPTH && trimmed.startsWith("<details", ignoreCase = true)) {
                var open = 0
                var end = i
                while (end < lines.size) {
                    open += openDetails.findAll(lines[end]).count() - closeDetails.findAll(lines[end]).count()
                    if (open <= 0) break
                    end++
                }
                val all = lines.subList(i, minOf(end + 1, lines.size)).joinToString("\n")
                val tag = all.substringBefore('>')
                val inner = all.substring(minOf(tag.length + 1, all.length))
                    .let { val k = it.lastIndexOf("</details>", ignoreCase = true); if (k >= 0) it.substring(0, k) else it }
                val from = inner.indexOf("<summary", ignoreCase = true)
                val to = if (from < 0) -1 else inner.indexOf("</summary>", from, ignoreCase = true)
                val summary = if (to < 0) "" else inner.substring(from, to).substringAfter('>').lineSequence()
                    .filter { !it.startsWith(MARK) }.joinToString(" ") { it.trim().trimStart('#').trim() }.replace(anyTag, "").trim()
                val body = if (to < 0) inner else inner.removeRange(from, to + "</summary>".length)
                flush()
                out += MdBlock.Details(
                    inline(summary.ifEmpty { "Details" }, options), blocks(body.trim('\n').split('\n'), state, depth + 1, centers > 0),
                    Regex("\\sopen\\b", RegexOption.IGNORE_CASE).containsMatchIn(tag),
                )
                i = end + 1
                continue
            }
            val note = footnoteDef.find(line)
            if (note != null) {
                val content = StringBuilder(note.groupValues[2])
                var end = i + 1
                while (end < lines.size && (lines[end].startsWith("    ") || lines[end].startsWith("\t"))) {
                    content.append('\n').append(lines[end].trim())
                    end++
                }
                state.notes += note.groupValues[1] to inline(content.toString(), options)
                i = end
                continue
            }
            // a formula over several lines of a quote
            if (options.math && quotedMath.matches(line)) {
                var end = i + 1
                while (end < lines.size && lines[end].trimStart().startsWith(">") && !lines[end].trimEnd().endsWith("$$")) end++
                if (end < lines.size && lines[end].trimStart().startsWith(">")) {
                    val whole = line.trimEnd() + lines.subList(i + 1, end + 1).joinToString("") { " " + it.trimStart().removePrefix(">").trim() }
                    text.append(inline(whole, options)).append('\n')
                    i = end + 1
                    continue
                }
            }
            text.append(inline(line, options, heading?.let { line.trimStart().takeWhile { c -> c == '#' }.length } ?: 0)).append('\n')
            i++
        }
        flush()
        return out
    }

    /** nothing written yet, or a blank line last */
    private fun StringBuilder.isBlankEnd(): Boolean {
        var k = length - 1
        if (k >= 0 && this[k] == '\n') k--
        while (k >= 0 && (this[k] == ' ' || this[k] == '\t')) k--
        return k < 0 || this[k] == '\n'
    }

    private val quotedMath = Regex("""^ {0,3}>\s*\$\$[^$]*$""")
    private val tableRule = Regex("""^\s*\|?\s*:?-{1,}:?\s*(\|\s*:?-{1,}:?\s*)*\|?\s*$""")

    // splits on pipes that aren't escaped or inside code
    private fun cells(line: String): List<String> {
        val t = line.trim().removePrefix("|").let { if (it.endsWith("|") && !it.endsWith("\\|")) it.dropLast(1) else it }
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var code = false
        var k = 0
        while (k < t.length) {
            val c = t[k]
            when {
                c == '\\' && k + 1 < t.length && t[k + 1] == '|' -> { cur.append('|'); k++ }
                c == '`' -> { code = !code; cur.append(c) }
                c == '|' && !code -> { out += cur.toString(); cur.clear() }
                else -> cur.append(c)
            }
            k++
        }
        out += cur.toString()
        return out
    }

    // only touch text outside code spans, links, URLs, HTML tags

    private val protectedSpans = Regex(
        "\u0003\\d{1,7}\u0003" + // code spans
            "|!?\\[[^\\]]{0,500}+]\\([^)]{0,2000}+\\)" +
            "|!?\\[[^\\]]{0,500}+]\\[[^\\]]{0,200}+]" +
            "|<https?://[^<>\\s]{1,2000}>" +
            "|https?://[^\\s<>()]+" +
            "|<[^<>\\n]{1,2000}>",
    )
    private val inlineMathDollarCode = Regex("\\\$`([^`]+)`\\\$")
    private val mathOrAddress = Regex(
        "\\]\\([^)\\s]{0,2000}+\\)|https?://[^\\s<>()]+" +
            "|(?<![\\\\$])\\$\\$([^$\\n]+)\\$\\$(?!\\$)" +
            "|(?<![\\\\$\\w])\\$(?=\\S)([^$\\n]+?)(?<=\\S)\\$(?![\\w$])",
    )
    private val mention = Regex("(?<![\\w/@.`\\[])@([A-Za-z0-9](?:[A-Za-z0-9]|-(?=[A-Za-z0-9])){0,38})(?:/([A-Za-z0-9][A-Za-z0-9_.-]*))?(?![\\w-])")
    private val crossRef = Regex("(?<![\\w/.#])([A-Za-z0-9-]{1,39})/([A-Za-z0-9._-]{1,100})#(\\d{1,7})\\b")
    private val localRef = Regex("(?<![\\w/&#])(?:#(?!0|123456\\b|(\\d)\\1{5}\\b)|GH-)(\\d{1,7})\\b")

    fun inline(line: String, options: MdOptions, heading: Int = 0): String {
        // $`...`$ is GitHub's code-safe math, has to go before code spans hide it
        val code = ArrayList<String>()
        val withMath = if (options.math && line.contains("\$`")) inlineMathDollarCode.replace(line) { hide(InlineMath.markdown(it.groupValues[1], heading), code) } else line
        var text = if ('`' in withMath) mapSpans(withMath, comment = { it }, code = { hide(it, code) }) else withMath
        // before links and tags are looked for: $a < b$ and $f[x](y)$ are neither. An address may hold a $ itself
        if (options.math && '$' in text) text = mathOrAddress.replace(text) { m ->
            val (display, tex) = m.destructured
            if ((display.isEmpty() && tex.isEmpty()) || '\u0003' in m.value) m.value
            else hide(InlineMath.markdown(display.ifEmpty { tex }, heading, display.isNotEmpty()), code)
        }
        val out = StringBuilder()
        var last = 0
        for (m in protectedSpans.findAll(text)) {
            out.append(plain(text.substring(last, m.range.first), options))
            out.append(m.value)
            last = m.range.last + 1
        }
        out.append(plain(text.substring(last), options))
        return restore(out.toString(), code)
    }

    private fun plain(text: String, options: MdOptions): String {
        if (text.isEmpty()) return text
        var t = text
        if (!options.smart) return t
        t = Emoji.replace(t)
        if ('@' in t) {
            t = mention.replace(t) { m ->
                val user = m.groupValues[1]
                val team = m.groupValues[2]
                when {
                    team.isEmpty() -> "[@$user](${Hosts.web}/$user)"
                    // everywhere else it is a package: @angular/cli
                    user.equals(options.repository?.substringBefore('/'), ignoreCase = true) -> "[@$user/$team](${Hosts.web}/orgs/$user/teams/$team)"
                    else -> m.value
                }
            }
        }
        if ('#' in t || "GH-" in t) {
            t = crossRef.replace(t) { m ->
                val (owner, repo, number) = m.destructured
                "[$owner/$repo#$number](${Hosts.web}/$owner/$repo/issues/$number)"
            }
            val repository = options.repository
            if (repository != null) {
                t = splitAround(t, inlineLink) { part ->
                    localRef.replace(part) { m -> "[${m.value}](${Hosts.web}/$repository/issues/${m.groupValues[2]})" }
                }
            }
        }
        return t
    }

    private val inlineLink = Regex("\\[[^\\]]{0,500}+]\\([^)]{0,2000}+\\)")

    private fun splitAround(text: String, keep: Regex, change: (String) -> String): String {
        val out = StringBuilder()
        var last = 0
        for (m in keep.findAll(text)) {
            out.append(change(text.substring(last, m.range.first))).append(m.value)
            last = m.range.last + 1
        }
        return out.append(change(text.substring(last))).toString()
    }

    internal fun escape(text: String) = text.replace(Regex("([\\\\*_\\[\\]`<>])"), "\\\\$1")

    private fun numberFootnotes(blocks: List<MdBlock>, notes: List<Pair<String, String>>): List<MdBlock> {
        val index = notes.mapIndexed { i, (id, _) -> id to i + 1 }.toMap()
        fun number(text: String) = footnoteRef.replace(text) { m -> index[m.groupValues[1]]?.let(::superscript) ?: m.value }
        fun change(b: MdBlock): MdBlock = when (b) {
            is MdBlock.Text -> b.copy(markdown = number(b.markdown))
            is MdBlock.Table -> b.copy(header = b.header.map(::number), rows = b.rows.map { it.map(::number) })
            is MdBlock.Alert -> b.copy(blocks = b.blocks.map(::change))
            is MdBlock.Details -> b.copy(blocks = b.blocks.map(::change))
            else -> b
        }
        return blocks.map(::change)
    }

    fun superscript(n: Int): String = n.toString().map { "⁰¹²³⁴⁵⁶⁷⁸⁹"[it - '0'] }.joinToString("")

    // HTML READMEs use a lot -> markdown the renderer understands. marker lines carry what markdown can't say

    private const val MARK = "\u0000"
    private const val CENTER_ON = "\u0000c+"
    private const val CENTER_OFF = "\u0000c-"
    private const val ID = "\u0000id "
    private const val IMAGES = "\u0000images"

    private val picture = Regex("<picture\\b[^<>]*>", RegexOption.IGNORE_CASE)
    private val source = Regex("<source\\s[^<>]*>", RegexOption.IGNORE_CASE)
    private val img = Regex("<img\\s[^<>]*>", RegexOption.IGNORE_CASE)
    private val anchor = Regex("<a\\s[^<>]*>", RegexOption.IGNORE_CASE)
    private val pre = Regex("<pre\\b[^<>]*>", RegexOption.IGNORE_CASE)
    private val quote = Regex("<blockquote\\b[^<>]*>", RegexOption.IGNORE_CASE)
    private val listTag = Regex("\\s{0,40}<(/?)(ol|ul|li)\\b[^<>]*>\\s{0,40}+", RegexOption.IGNORE_CASE)
    private val term = Regex("<dt\\b[^<>]*>", RegexOption.IGNORE_CASE)
    private val hr = Regex("<hr\\b[^<>]*>", RegexOption.IGNORE_CASE)
    private val inlineCode = Regex("<(code|tt|kbd|samp)\\b[^<>]*>", RegexOption.IGNORE_CASE)
    private val emphasis = Regex("<(b|strong|i|em|cite|dfn|var|s|del|strike)(?:\\s[^<>]*)?>", RegexOption.IGNORE_CASE)
    private val heading = Regex("<h([1-6])\\b[^<>]*>", RegexOption.IGNORE_CASE)
    private val br = Regex("[ \\t]{0,20}<br\\s*/?>[ \\t]{0,20}\\n?", RegexOption.IGNORE_CASE)
    private val blockTag = Regex("<(/?)(p|div|center|section|article|h[1-6])\\b([^<>]*)>", RegexOption.IGNORE_CASE)
    private val rest = Regex(
        "</?(?:p|div|center|section|article|h[1-6]|span|picture|source|table|caption|tbody|thead|tfoot|tr|td|th|ol|ul|li|dl|dt|dd|a|u|ins|mark|small|big|sup|sub|abbr|font|" +
            "b|strong|i|em|cite|dfn|var|s|del|strike|q|code|tt|kbd|samp|pre|blockquote|nobr|wbr)(?:\\s[^<>]*)?/?>",
        RegexOption.IGNORE_CASE,
    )
    private val themed = Regex("(!\\[[^\\]]{0,500}+]\\()([^)\\s]{1,2000}?)#gh-(dark|light)-mode-only(\\s[^)]{0,500})?\\)")
    private val gaps = Regex("\\n{3,}")

    fun html(text: String, dark: Boolean): String {
        if ('<' !in text && "-mode-only" !in text) return text
        val centers = ArrayDeque<Pair<String, Boolean>>()
        return outsideHtmlCode(text.split('\n')) { chunk, code -> htmlChunk(chunk, dark, code, centers) }
    }

    /** as [outsideCode], with the list of what was taken out: tags for code put more into it */
    private fun outsideHtmlCode(lines: List<String>, change: (String, MutableList<String>) -> String): String {
        val out = StringBuilder()
        val prose = ArrayList<String>()
        fun flush() {
            if (prose.isEmpty()) return
            val code = ArrayList<String>()
            // code in a table cell or a link was taken out twice
            out.append(restore(restore(change(shield(prose, code), code), code), code)).append('\n')
            prose.clear()
        }
        val fences = Fences()
        for (line in lines) if (fences.take(line)) { flush(); out.append(line).append('\n') } else prose += line
        flush()
        return out.toString().removeSuffix("\n")
    }

    private fun unescape(text: String) = text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ").replace("&amp;", "&")

    private val attributes = java.util.concurrent.ConcurrentHashMap<String, Regex>()

    private fun attr(tag: String, name: String): String? {
        if (!tag.contains(name, ignoreCase = true)) return null
        val pattern = attributes.getOrPut(name) { Regex("\\s$name\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))", RegexOption.IGNORE_CASE) }
        val m = pattern.find(tag) ?: return null
        return (m.groups[1] ?: m.groups[2] ?: m.groups[3])?.value?.replace("&amp;", "&")
    }

    /** an address with spaces or brackets would end the markdown link early */
    private fun address(url: String) = url.trim().replace(" ", "%20").replace("(", "%28").replace(")", "%29").replace("<", "%3C").replace(">", "%3E")

    private fun imageMarkdown(tag: String, dark: Boolean, override: String? = null): String {
        val image = htmlImage(tag, null, dark, override) ?: return ""
        val alt = image.alt.replace("[", "").replace("]", "").replace('\n', ' ')
        return "![$alt](${InlineSize(image.width, image.height, image.widthShare).on(address(image.src))})"
    }

    private fun codeSpan(inner: String): String {
        val text = unescape(inner.replace(anyTag, "")).replace('\n', ' ')
        return if (text.isBlank()) "" else if ('`' in text) "`` $text ``" else "`$text`"
    }

    /** markers stick to the words, or markdown shows them: "<b> x </b>" -> " **x** " */
    private fun emphasize(text: String, depth: Int = 0): String = if (depth > 10) text else replacePairs(text, emphasis, { "</${it.groupValues[1]}>" }) { m, inner, next ->
        val mark = when (m.groupValues[1].lowercase()) { "b", "strong" -> "**"; "s", "del", "strike" -> "~~"; else -> "*" }
        val body = emphasize(inner, depth + 1)
        val core = body.trim()
        if (core.isEmpty() || startsBlock.containsMatchIn(core)) body
        else {
            // "**Name:**text" would not end the bold, a hair space does it
            val glue = if (next != null && next.isLetterOrDigit() && !core.last().isLetterOrDigit()) "\u200A" else ""
            body.takeWhile { it.isWhitespace() } + mark + core + mark + glue + body.takeLastWhile { it.isWhitespace() }
        }
    }
    private val startsBlock = Regex("^[#>|]|\\n[ \\t]*(\\n|[#>|\\u0000]|[-*+] |\\d+[.)] )")

    private fun htmlChunk(text: String, dark: Boolean, code: MutableList<String>, centers: ArrayDeque<Pair<String, Boolean>>): String {
        if (text.isEmpty()) return text
        var t = text
        if ('<' in t) {
            t = tables(t, dark, code)
            t = replacePairs(t, pre, { "</pre>" }) { _, inner, _ -> "\n\n" + hide("```\n" + unescape(restore(inner, code).replace(anyTag, "")).trim('\n') + "\n```", code) + "\n\n" }
            t = replacePairs(t, inlineCode, { "</${it.groupValues[1]}>" }) { _, inner, _ -> codeSpan(restore(inner, code)).let { if (it.isEmpty()) "" else hide(it, code) } }
            // rows of markdown tables and quotes are lines, nothing may break them
            t = t.split('\n').joinToString("\n") { line ->
                val start = line.trimStart()
                if (start.startsWith("|") || start.startsWith(">")) blockTag.replace(br.replace(line, " "), " ") else line
            }
            t = regions(t, centers)
            t = galleries(t, dark)
            t = replacePairs(t, picture, { "</picture>" }) { _, inner, _ ->
                val image = img.find(inner)?.value
                val chosen = themedSource(inner, dark)
                if (image != null) imageMarkdown(image, dark, chosen) else chosen?.let { "![](${address(it)})" } ?: ""
            }
            t = img.replace(t) { imageMarkdown(it.value, dark) }
            t = replacePairs(t, anchor, { "</a>" }) { m, inner, _ ->
                val href = attr(m.value, "href")
                val label = inner.replace(anyTag, "").trim().replace(spaces, " ")
                when {
                    href == null -> id(m.value) + inner
                    label.isEmpty() -> ""
                    // several pictures in one link: each gets it
                    imageLine(label)?.let { it.items.size > 1 && it.items.none { i -> i.link != null } } == true ->
                        bareImage.replace(label) { "[${it.value}](${address(href)})" }
                    else -> "[$label](${address(href)})"
                }
            }
            t = replacePairs(t, heading, { "</h${it.groupValues[1]}>" }) { m, inner, _ ->
                val title = inner.replace(anyTag, "").trim().replace(spaces, " ")
                "\n\n" + id(m.value) + (if (title.isEmpty()) "" else "#".repeat(m.groupValues[1].toInt()) + " " + title) + "\n\n"
            }
            t = replacePairs(t, quote, { "</blockquote>" }) { _, inner, _ -> "\n\n" + inner.trim().split('\n').filter { !it.startsWith(MARK) }.joinToString("\n") { "> " + it.trim() } + "\n\n" }
            t = lists(t)
            t = replacePairs(t, term, { "</dt>" }) { _, inner, _ -> "\n**" + inner.replace(anyTag, "").trim() + "**  \n" }
            t = hr.replace(t, "\n\n---\n")
            t = emphasize(t)
            t = rest.replace(t, "")
            t = br.replace(t, "  \n")
            t = gaps.replace(t, "\n\n")
        }
        if ("-mode-only" in t) {
            t = themed.replace(t) { m ->
                val wantDark = m.groupValues[3] == "dark"
                if (wantDark == dark) "${m.groupValues[1]}${m.groupValues[2]}${m.groupValues[4]})" else ""
            }
        }
        return t
    }

    private val spaces = Regex("\\s{0,99}\\n\\s{0,99}+")

    private fun id(tag: String): String = (attr(tag, "id") ?: attr(tag, "name"))?.let { "\n$ID${fragment(it.replace('\n', ' '))}\n" } ?: ""

    private fun lists(text: String): String {
        // <li> alone does not say whether it has a number
        val open = ArrayDeque<IntArray>() // 1 = numbered, count
        return listTag.replace(text) { m ->
            val closing = m.groupValues[1].isNotEmpty()
            when {
                m.groupValues[2].equals("li", ignoreCase = true) -> if (closing) "\n" else {
                    val list = open.lastOrNull()
                    if (list != null) list[1]++
                    "\n" + "    ".repeat((open.size - 1).coerceIn(0, 6)) + if (list != null && list[0] == 1) "${list[1]}. " else "- "
                }
                closing -> { open.removeLastOrNull(); if (open.isEmpty()) "\n\n" else "\n" }
                else -> { open.addLast(intArrayOf(if (m.groupValues[2].equals("ol", ignoreCase = true)) 1 else 0, 0)); if (open.size == 1) "\n\n" else "\n" }
            }
        }
    }

    /** block tags become paragraphs, centred ones also markers. [open] lives on over code blocks in between */
    private fun regions(text: String, open: ArrayDeque<Pair<String, Boolean>>): String {
        fun pop(): String = if (open.removeLast().second) "\n\n$CENTER_OFF\n\n" else "\n\n"
        return blockTag.replace(text) { m ->
            val name = m.groupValues[2].lowercase()
            val keep = if (name[0] == 'h') m.value else ""
            if (m.groupValues[1].isEmpty()) {
                val center = name == "center" || attr(m.value, "align").equals("center", ignoreCase = true) ||
                    attr(m.value, "style")?.replace(" ", "")?.contains("text-align:center", ignoreCase = true) == true
                // a paragraph ends where the next block begins, with or without its closing tag
                val before = if (open.lastOrNull()?.first == "p") pop() else "\n\n"
                open.addLast(name to center)
                before + (if (center) "$CENTER_ON\n\n" else "") + (if (keep.isEmpty()) id(m.value) else keep)
            } else {
                val at = open.indexOfLast { it.first == name }
                if (at < 0) "$keep\n\n" else buildString {
                    append(keep)
                    while (open.size > at) append(pop())
                }
            }
        }
    }

    private val token = Regex("""<a\s[^<>]*>|</a>|<picture\b[^<>]*>|<img\s[^<>]*>|\[?!\[[^\]]{0,500}+]\([^)]{0,2000}+\)(?:]\([^)]{0,2000}+\))?""", RegexOption.IGNORE_CASE)
    private val mdImage = Regex("""\[?!\[([^\]]{0,500}+)]\(([^)\s]{1,2000}+)[^)]{0,500}+\)(?:]\(([^)\s]{1,2000}+)[^)]{0,500}+\))?""")
    private val leftover = Regex("""<[^<>]+>|&nbsp;|\s""", RegexOption.IGNORE_CASE)
    private val row = Regex("<tr\\b[^<>]*>", RegexOption.IGNORE_CASE)
    private val cellTag = Regex("<(td|th)\\b([^<>]*)>", RegexOption.IGNORE_CASE)
    private val tableTag = Regex("<(/?)table\\b[^<>]*>", RegexOption.IGNORE_CASE)

    /** paragraphs of nothing but pictures -> image rows, one for each line on the page */
    private fun galleries(text: String, dark: Boolean): String {
        if (!text.contains("<img", ignoreCase = true)) return text
        val out = ArrayList<String>()
        val piece = ArrayList<String>()
        fun flush() {
            if (piece.isEmpty()) return
            val whole = piece.joinToString("\n")
            val rows = if ('<' in whole) whole.split(br).filter { it.isNotBlank() }.map { images(it, dark) } else emptyList()
            if (rows.isNotEmpty() && rows.all { it != null }) rows.filter { it!!.isNotEmpty() }.forEach { out += encodeImages(it!!, false) } else out += piece
            piece.clear()
        }
        for (line in text.split('\n')) if (line.isBlank() || line.startsWith(MARK)) { flush(); out += line } else piece += line
        flush()
        return out.joinToString("\n")
    }

    private fun themedSource(inner: String, dark: Boolean): String? =
        source.findAll(inner).map { it.value }.firstOrNull { (attr(it, "media") ?: "").contains(if (dark) "dark" else "light") }
            ?.let { attr(it, "srcset")?.trim()?.substringBefore(' ')?.trimEnd(',') }

    /** null if there's anything besides images and links, empty if all of them are invisible */
    private fun images(html: String, dark: Boolean): List<MdImage>? {
        if ('<' !in html && '[' !in html) return null
        // the sources of a <picture> count for its <img>
        val chosen = ArrayList<String?>()
        val flat = replacePairs(html, picture, { "</picture>" }) { _, inner, _ ->
            chosen += themedSource(inner, dark)
            "<picture>" + (img.find(inner)?.value ?: "<img src=\"\">")
        }
        if (leftover.replace(token.replace(flat, ""), "").isNotEmpty()) return null
        val out = mutableListOf<MdImage>()
        var found = false
        var link: String? = null
        var picture = 0
        var override: String? = null
        for (m in token.findAll(flat)) {
            val v = m.value
            when {
                v.startsWith("<a", ignoreCase = true) -> link = attr(v, "href")
                v.equals("</a>", ignoreCase = true) -> link = null
                v.startsWith("<picture", ignoreCase = true) -> override = chosen.getOrNull(picture++)
                v.startsWith("<img", ignoreCase = true) -> { found = true; htmlImage(v, link, dark, override)?.let { out += it }; override = null }
                else -> mdImage.find(v)?.let { im ->
                    found = true
                    val src = themedSrc(im.groupValues[2], dark) ?: return@let
                    out += MdImage(src, im.groupValues[1], im.groupValues[3].ifEmpty { null } ?: link, null, null, null)
                }
            }
        }
        return if (found) out else null
    }

    private fun themedSrc(src: String, dark: Boolean): String? = when {
        src.endsWith("#gh-dark-mode-only") -> if (dark) src.removeSuffix("#gh-dark-mode-only") else null
        src.endsWith("#gh-light-mode-only") -> if (!dark) src.removeSuffix("#gh-light-mode-only") else null
        else -> src
    }

    /** null when it is not meant to be seen */
    private fun htmlImage(tag: String, link: String?, dark: Boolean, override: String? = null): MdImage? {
        val src = themedSrc(override ?: attr(tag, "src") ?: return null, dark)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val size = InlineSize.of(attr(tag, "width"), attr(tag, "height"))
        if (size.hidden) return null
        return MdImage(src, attr(tag, "alt")?.let(::unescape).orEmpty(), link, size.width, size.height, size.share)
    }

    /** every table on its own, the text around it stays */
    private fun tables(text: String, dark: Boolean, code: MutableList<String>): String {
        if (!text.contains("<table", ignoreCase = true)) return text
        val out = StringBuilder()
        var at = 0
        var depth = 0
        var start = 0
        for (m in tableTag.findAll(text)) {
            if (m.groupValues[1].isEmpty()) { if (depth++ == 0) start = m.range.first } else if (depth > 0 && --depth == 0) {
                val table = table(text.substring(start, m.range.last + 1), dark, code) ?: continue
                out.append(text, at, start).append("\n\n").append(table).append("\n\n")
                at = m.range.last + 1
            }
        }
        return if (at == 0) text else out.append(text, at, text.length).toString()
    }

    /** picture rows -> image rows, everything else -> md table */
    private fun table(piece: String, dark: Boolean, code: MutableList<String>): String? {
        val rows = pieces(piece, row).map { r ->
            pieces(r, cellTag).flatMap { cell ->
                val tag = cell.substringBefore('>')
                val span = attr(tag, "colspan")?.toIntOrNull()?.coerceIn(1, 20) ?: 1
                listOf(cell.substringAfter('>').trim()) + List(span - 1) { "" }
            }
        }.filter { it.isNotEmpty() }
        if (rows.isEmpty()) return null
        val pictureRows = rows.map { cells -> cells.map { if (it.isEmpty()) emptyList() else images(it, dark) } }
        if (pictureRows.all { cells -> cells.all { it != null } } && pictureRows.any { cells -> cells.any { it!!.isNotEmpty() } }) {
            return pictureRows.map { cells -> cells.flatMap { it!! } }.filter { it.isNotEmpty() }.joinToString("\n") { encodeImages(it, center = false) }
        }
        val width = rows.maxOf { it.size }
        fun clean(text: String): String {
            var t = replacePairs(text, pre, { "</pre>" }) { _, inner, _ -> hide(codeSpan(restore(inner, code)).replace("|", "\\|"), code) }
            t = replacePairs(t, inlineCode, { "</${it.groupValues[1]}>" }) { _, inner, _ -> hide(codeSpan(restore(inner, code)).replace("|", "\\|"), code) }
            t = replacePairs(t, picture, { "</picture>" }) { _, inner, _ -> img.find(inner)?.value?.let { imageMarkdown(it, dark, themedSource(inner, dark)) } ?: "" }
            t = img.replace(t) { imageMarkdown(it.value, dark) }
            t = replacePairs(t, anchor, { "</a>" }) { m, inner, _ ->
                val href = attr(m.value, "href")
                val label = inner.replace(anyTag, "").trim().replace(spaces, " ")
                if (href == null || label.isEmpty()) label else "[$label](${address(href)})"
            }
            return emphasize(t).replace(anyTag, " ").replace(spaces, " ").replace("|", "\\|").trim()
        }
        val lines = rows.map { cells -> "| " + (cells.map(::clean) + List(width - cells.size) { "" }).joinToString(" | ") + " |" }
        return (listOf(lines.first(), "|" + " --- |".repeat(width)) + lines.drop(1)).joinToString("\n")
    }

    /** from each [start] to the next one: closing tags of rows and cells are often left out */
    private fun pieces(text: String, start: Regex): List<String> {
        val starts = start.findAll(text).map { it.range.first }.toList()
        return starts.mapIndexed { i, from -> text.substring(from, starts.getOrNull(i + 1) ?: text.length) }
    }

    private fun encodeImages(items: List<MdImage>, center: Boolean): String = IMAGES + (if (center) "c" else "l") + items.joinToString("") { im ->
        "\u0001" + listOf(im.src, im.alt, im.link.orEmpty(), im.width?.toString().orEmpty(), im.height?.toString().orEmpty(), im.widthShare?.toString().orEmpty())
            .joinToString("\u0002") { it.replace('\u0001', ' ').replace('\u0002', ' ').replace('\n', ' ') }
    }

    private fun decodeImages(line: String): MdBlock.Images? {
        val rest = line.removePrefix(IMAGES)
        val center = rest.startsWith("c")
        val items = rest.drop(1).split('\u0001').filter { it.isNotEmpty() }.mapNotNull { part ->
            val f = part.split('\u0002')
            if (f.size < 6 || f[0].isBlank()) null
            else MdImage(f[0], f[1], f[2].ifEmpty { null }, f[3].toIntOrNull(), f[4].toIntOrNull(), f[5].toFloatOrNull())
        }
        return if (items.isEmpty()) null else MdBlock.Images(items, center)
    }
}
