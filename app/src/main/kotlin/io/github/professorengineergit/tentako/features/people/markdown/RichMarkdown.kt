package io.github.professorengineergit.tentako.features.people.markdown

/** GitHub's five alert kinds (`> [!NOTE]` ...). */
enum class AlertKind { NOTE, TIP, IMPORTANT, WARNING, CAUTION }

/** A piece of a Markdown text. Plain Markdown goes to the Markdown renderer; the rest is drawn by Tentako. */
sealed interface MdBlock {
    data class Text(val markdown: String) : MdBlock
    data class Mermaid(val source: String) : MdBlock
    data class Math(val tex: String) : MdBlock
    data class Alert(val kind: AlertKind, val blocks: List<MdBlock>) : MdBlock
    data class Details(val summary: String, val blocks: List<MdBlock>, val open: Boolean) : MdBlock
    data class Footnotes(val notes: List<Pair<String, String>>) : MdBlock
    /** A row of HTML pictures, as profile READMEs use for banners, badges and stats cards. */
    data class Images(val items: List<MdImage>, val center: Boolean) : MdBlock
}

/** One picture of [MdBlock.Images]. Sizes are CSS pixels or a share of the width, as written. */
data class MdImage(val src: String, val alt: String, val link: String?, val width: Int?, val height: Int?, val widthShare: Float?)

/**
 * What the renderer should do. [repository] ("owner/repo") turns `#123` into a link to that
 * repository; [dark] picks the right picture for light and dark themes.
 */
data class MdOptions(
    val repository: String? = null,
    val dark: Boolean = false,
    val mermaid: Boolean = true,
    val math: Boolean = true,
    /** Emoji shortcodes, mentions and references. */
    val smart: Boolean = true,
)

/**
 * Turns GitHub-flavoured Markdown into blocks, and does GitHub's extras the Markdown library
 * does not know: alerts, `<details>`, Mermaid and math, footnotes, emoji shortcodes, mentions,
 * issue references and light/dark pictures. Pure text work, so it is unit tested and fast.
 */
object RichMarkdown {
    private val fenceOpen = Regex("^ {0,3}(`{3,}|~{3,})\\s*([^`\\s]*)[^`]*$")
    private val alertStart = Regex("^ {0,3}>\\s*\\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)]\\s*$", RegexOption.IGNORE_CASE)
    private val footnoteDef = Regex("^ {0,3}\\[\\^([^\\]\\s]+)]:\\s?(.*)$")
    private val footnoteRef = Regex("\\[\\^([^\\]\\s]+)](?!:)")
    private val openDetails = Regex("<details\\b")
    private val closeDetails = Regex("</details>")
    private val referenceDef = Regex("^ {0,3}\\[[^\\]^][^\\]]*]:\\s*\\S+.*$")

    fun parse(markdown: String, options: MdOptions = MdOptions()): List<MdBlock> {
        val text = html(markdown.replace("\r\n", "\n").replace('\r', '\n'), options.dark)
        val notes = mutableListOf<Pair<String, String>>()
        val blocks = blocks(text.split('\n'), options, notes)
        val references = text.split('\n').filter { referenceDef.matches(it) }
        val withRefs = if (references.isEmpty() || blocks.count { it is MdBlock.Text } < 2) blocks
        else blocks.map { if (it is MdBlock.Text) MdBlock.Text(it.markdown + "\n\n" + references.joinToString("\n")) else it }
        val numbered = if (notes.isEmpty()) withRefs else numberFootnotes(withRefs, notes)
        return if (notes.isEmpty()) numbered else numbered + MdBlock.Footnotes(notes)
    }

    /** True when [parse] would give one plain block equal to the input: the fast path for short comments. */
    fun isPlain(markdown: String): Boolean =
        markdown.none { it == '$' || it == '<' || it == '@' || it == '#' || it == ':' || it == '[' || it == '`' || it == '~' }

    private fun blocks(lines: List<String>, options: MdOptions, notes: MutableList<Pair<String, String>>): List<MdBlock> {
        val out = mutableListOf<MdBlock>()
        val text = StringBuilder()
        fun flush() {
            if (text.isNotBlank()) out += MdBlock.Text(text.toString().trim('\n'))
            text.clear()
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val fence = fenceOpen.find(line)
            if (fence != null) {
                val marker = fence.groupValues[1]
                val lang = fence.groupValues[2].lowercase()
                var end = i + 1
                while (end < lines.size && !isFenceClose(lines[end], marker)) end++
                val body = lines.subList(i + 1, minOf(end, lines.size)).joinToString("\n")
                when {
                    lang == "mermaid" && options.mermaid -> { flush(); out += MdBlock.Mermaid(body) }
                    lang == "math" && options.math -> { flush(); out += MdBlock.Math(body.trim()) }
                    else -> lines.subList(i, minOf(end + 1, lines.size)).forEach { text.append(it).append('\n') }
                }
                i = end + 1
                continue
            }
            if (line.startsWith(IMAGES)) {
                flush(); decodeImages(line)?.let { out += it }; i++; continue
            }
            val trimmed = line.trim()
            if (options.math && trimmed.startsWith("$$")) {
                val rest = trimmed.removePrefix("$$")
                if (rest.endsWith("$$") && rest.length > 2) {
                    flush(); out += MdBlock.Math(rest.removeSuffix("$$").trim()); i++; continue
                }
                var end = i + 1
                while (end < lines.size && !lines[end].trim().endsWith("$$")) end++
                if (end < lines.size) {
                    val inner = (listOf(rest) + lines.subList(i + 1, end) + lines[end].trim().removeSuffix("$$")).joinToString("\n")
                    flush(); out += MdBlock.Math(inner.trim()); i = end + 1; continue
                }
            }
            val alert = alertStart.find(line)
            if (alert != null) {
                var end = i + 1
                val body = mutableListOf<String>()
                while (end < lines.size && lines[end].trimStart().startsWith(">")) {
                    body += lines[end].trimStart().removePrefix(">").removePrefix(" ")
                    end++
                }
                flush()
                out += MdBlock.Alert(AlertKind.valueOf(alert.groupValues[1].uppercase()), blocks(body, options, notes))
                i = end
                continue
            }
            if (trimmed.startsWith("<details", ignoreCase = true)) {
                var depth = 0
                var end = i
                while (end < lines.size) {
                    val l = lines[end].lowercase()
                    depth += openDetails.findAll(l).count()
                    depth -= closeDetails.findAll(l).count()
                    if (depth <= 0) break
                    end++
                }
                val all = lines.subList(i, minOf(end + 1, lines.size)).joinToString("\n")
                val open = Regex("<details[^>]*\\bopen\\b", RegexOption.IGNORE_CASE).containsMatchIn(all)
                val inner = all.replaceFirst(Regex("<details[^>]*>", RegexOption.IGNORE_CASE), "")
                    .let { val k = it.lastIndexOf("</details>", ignoreCase = true); if (k >= 0) it.substring(0, k) else it }
                val summaryMatch = Regex("<summary[^>]*>(.*?)</summary>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(inner)
                val summary = summaryMatch?.groupValues?.get(1)?.replace(Regex("<[^>]+>"), "")?.trim()?.ifEmpty { null } ?: "Details"
                val body = if (summaryMatch != null) inner.removeRange(summaryMatch.range) else inner
                flush()
                out += MdBlock.Details(inline(summary, options), blocks(body.trim('\n').split('\n'), options, notes), open)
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
                notes += note.groupValues[1] to inline(content.toString(), options)
                i = end
                continue
            }
            text.append(if (isIndentedCode(lines, i)) line else inline(line, options)).append('\n')
            i++
        }
        flush()
        return out
    }

    private fun isFenceClose(line: String, marker: String): Boolean {
        val t = line.trim()
        return t.length >= marker.length && t.all { it == marker[0] } && line.indexOfFirst { it != ' ' } <= 3
    }

    /** Four spaces after a blank line or after other code: code, where nothing may change. */
    private fun isIndentedCode(lines: List<String>, i: Int): Boolean {
        if (!(lines[i].startsWith("    ") || lines[i].startsWith("\t"))) return false
        var j = i - 1
        while (j >= 0 && (lines[j].startsWith("    ") || lines[j].startsWith("\t"))) j--
        if (j < 0) return true
        if (lines[j].isNotBlank()) return false
        // A blank line before: code, unless it continues a list item.
        var k = j
        while (k >= 0 && lines[k].isBlank()) k--
        return k < 0 || !Regex("^\\s*([-*+]|\\d+[.)])\\s").containsMatchIn(lines[k])
    }

    // Inline work: only on text outside code spans, links, URLs and HTML tags.

    private val protectedSpans = Regex(
        "(`+)[\\s\\S]*?\\1" + // code spans
            "|!?\\[[^\\]]*]\\([^)]*\\)" + // links and images
            "|!?\\[[^\\]]*]\\[[^\\]]*]" + // reference links
            "|<https?://[^>]+>" + // autolinks
            "|https?://[^\\s<>()]+" + // bare URLs
            "|<[^>\\n]+>", // HTML tags
    )
    private val inlineMathDollarCode = Regex("\\\$`([^`]+)`\\\$")
    private val inlineMath = Regex("(?<![\\\\$\\w])\\$(?=\\S)([^$\\n]+?)(?<=\\S)\\$(?![\\w$])")
    private val mention = Regex("(?<![\\w/@.`\\[])@([A-Za-z0-9](?:[A-Za-z0-9]|-(?=[A-Za-z0-9])){0,38})(?:/([A-Za-z0-9][A-Za-z0-9_.-]*))?(?![\\w-])")
    private val crossRef = Regex("(?<![\\w/.#])([A-Za-z0-9-]{1,39})/([A-Za-z0-9._-]{1,100})#(\\d{1,7})\\b")
    private val localRef = Regex("(?<![\\w/&#])(?:#|GH-)(\\d{1,7})\\b")

    /** Emoji, inline math, mentions and references on one line of text. */
    fun inline(line: String, options: MdOptions): String {
        // $`...`$ is GitHub's code-safe math; handle it before code spans hide it.
        val withMath = if (options.math && line.contains("\$`")) inlineMathDollarCode.replace(line) { escape(MathText.toUnicode(it.groupValues[1])) } else line
        val out = StringBuilder()
        var last = 0
        for (m in protectedSpans.findAll(withMath)) {
            out.append(plain(withMath.substring(last, m.range.first), options))
            out.append(m.value)
            last = m.range.last + 1
        }
        out.append(plain(withMath.substring(last), options))
        return out.toString()
    }

    private fun plain(text: String, options: MdOptions): String {
        if (text.isEmpty()) return text
        var t = text
        if (options.math && '$' in t) t = inlineMath.replace(t) { escape(MathText.toUnicode(it.groupValues[1])) }
        if (!options.smart) return t
        t = Emoji.replace(t)
        if ('@' in t) {
            t = mention.replace(t) { m ->
                val user = m.groupValues[1]
                val team = m.groupValues[2]
                if (team.isNotEmpty()) "[@$user/$team](https://github.com/orgs/$user/teams/$team)"
                else "[@$user](https://github.com/$user)"
            }
        }
        if ('#' in t || "GH-" in t) {
            t = crossRef.replace(t) { m ->
                val (owner, repo, number) = m.destructured
                "[$owner/$repo#$number](https://github.com/$owner/$repo/issues/$number)"
            }
            val repository = options.repository
            if (repository != null) {
                t = splitAround(t, Regex("\\[[^\\]]*]\\([^)]*\\)")) { part ->
                    localRef.replace(part) { m -> "[${m.value}](https://github.com/$repository/issues/${m.groupValues[1]})" }
                }
            }
        }
        return t
    }

    /** Applies [change] only outside the matches of [keep]. */
    private fun splitAround(text: String, keep: Regex, change: (String) -> String): String {
        val out = StringBuilder()
        var last = 0
        for (m in keep.findAll(text)) {
            out.append(change(text.substring(last, m.range.first))).append(m.value)
            last = m.range.last + 1
        }
        return out.append(change(text.substring(last))).toString()
    }

    private fun escape(text: String) = text.replace(Regex("([\\\\*_\\[\\]`<>])"), "\\\\$1")

    private fun numberFootnotes(blocks: List<MdBlock>, notes: List<Pair<String, String>>): List<MdBlock> {
        val index = notes.mapIndexed { i, (id, _) -> id to i + 1 }.toMap()
        fun change(b: MdBlock): MdBlock = when (b) {
            is MdBlock.Text -> MdBlock.Text(footnoteRef.replace(b.markdown) { m -> index[m.groupValues[1]]?.let(::superscript) ?: m.value })
            is MdBlock.Alert -> b.copy(blocks = b.blocks.map(::change))
            is MdBlock.Details -> b.copy(blocks = b.blocks.map(::change))
            else -> b
        }
        return blocks.map(::change)
    }

    fun superscript(n: Int): String = n.toString().map { "⁰¹²³⁴⁵⁶⁷⁸⁹"[it - '0'] }.joinToString("")

    // HTML that READMEs use a lot, turned into Markdown the renderer understands.

    private val comment = Regex("<!--[\\s\\S]*?-->")
    private val picture = Regex("<picture[^>]*>([\\s\\S]*?)</picture>", RegexOption.IGNORE_CASE)
    private val source = Regex("<source\\s[^>]*>", RegexOption.IGNORE_CASE)
    private val img = Regex("<img\\s[^>]*?/?>", RegexOption.IGNORE_CASE)
    private val anchor = Regex("<a\\s[^>]*href=\"([^\"]*)\"[^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE)
    private val heading = Regex("<h([1-6])[^>]*>([\\s\\S]*?)</h\\1>", RegexOption.IGNORE_CASE)
    private val wrappers = Regex("</?(p|div|center|span|picture|source|tbody|thead)\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val bold = Regex("</?(b|strong)>", RegexOption.IGNORE_CASE)
    private val italic = Regex("</?(i|em)>", RegexOption.IGNORE_CASE)
    private val kbd = Regex("</?kbd>", RegexOption.IGNORE_CASE)
    private val br = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
    private val themed = Regex("(!\\[[^\\]]*]\\()([^)\\s]+?)#gh-(dark|light)-mode-only(\\s[^)]*)?\\)")

    /** HTML pass over everything outside fenced code. */
    fun html(text: String, dark: Boolean): String {
        if ('<' !in text && "-mode-only" !in text) return text
        val out = StringBuilder()
        var inFence: String? = null
        val chunk = StringBuilder()
        fun flushChunk() {
            out.append(htmlChunk(chunk.toString(), dark))
            chunk.clear()
        }
        for (line in text.split('\n')) {
            val fence = fenceOpen.find(line)
            when {
                inFence == null && fence != null -> {
                    flushChunk(); inFence = fence.groupValues[1]; out.append(line).append('\n')
                }
                inFence != null -> {
                    out.append(line).append('\n')
                    if (isFenceClose(line, inFence)) inFence = null
                }
                else -> chunk.append(line).append('\n')
            }
        }
        flushChunk()
        return out.toString().removeSuffix("\n")
    }

    private fun attr(tag: String, name: String): String? =
        Regex("\\s$name\\s*=\\s*\"([^\"]*)\"", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)
            ?: Regex("\\s$name\\s*=\\s*'([^']*)'", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)

    private fun imageMarkdown(tag: String, override: String? = null): String {
        val src = override ?: attr(tag, "src") ?: return ""
        val alt = attr(tag, "alt").orEmpty().replace("[", "").replace("]", "")
        return "![$alt]($src)"
    }

    private fun htmlChunk(text: String, dark: Boolean): String {
        if (text.isEmpty()) return text
        var t = text
        if ('<' in t) {
            t = comment.replace(t, "")
            t = galleries(t, dark)
            t = picture.replace(t) { m ->
                val inner = m.groupValues[1]
                val sources = source.findAll(inner).map { it.value }.toList()
                val wanted = sources.firstOrNull { (attr(it, "media") ?: "").contains(if (dark) "dark" else "light") }
                val chosen = wanted?.let { attr(it, "srcset")?.substringBefore(' ')?.substringBefore(',') }
                val image = img.find(inner)?.value
                when {
                    image != null -> imageMarkdown(image, chosen)
                    chosen != null -> "![]($chosen)"
                    else -> ""
                }
            }
            t = anchor.replace(t) { m ->
                val inner = m.groupValues[2].trim()
                val label = img.replace(inner) { imageMarkdown(it.value) }.replace(Regex("<[^>]+>"), "").trim()
                if ('\n' in label || label.isEmpty()) label else "[$label](${m.groupValues[1]})"
            }
            t = img.replace(t) { imageMarkdown(it.value) }
            t = heading.replace(t) { m -> "\n" + "#".repeat(m.groupValues[1].toInt()) + " " + m.groupValues[2].replace(Regex("<[^>]+>"), "").trim() + "\n" }
            t = wrappers.replace(t, "")
            t = bold.replace(t, "**")
            t = italic.replace(t, "*")
            t = kbd.replace(t, "`")
            t = t.split('\n').joinToString("\n") { line -> br.replace(line, if (line.trimStart().startsWith("|")) " " else "  \n") }
        }
        if ("-mode-only" in t) {
            t = themed.replace(t) { m ->
                val wantDark = m.groupValues[3] == "dark"
                if (wantDark == dark) "${m.groupValues[1]}${m.groupValues[2]}${m.groupValues[4]})" else ""
            }
        }
        return t
    }

    /**
     * Makes relative links and images of a README absolute, so they work outside the repository.
     * Images point at the raw file, links at the file's page.
     */
    fun absolute(markdown: String, repository: String, branch: String = "HEAD"): String {
        val link = Regex("(!?)\\[([^\\]]*)]\\(([^)\\s]+)([^)]*)\\)")
        val htmlSrc = Regex("(src|href)=\"([^\"]+)\"")
        fun resolve(url: String, image: Boolean): String {
            if (url.startsWith("#") || Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(url) || url.startsWith("//")) return url
            val path = url.removePrefix("./").removePrefix("/")
            return if (image) "https://raw.githubusercontent.com/$repository/$branch/$path" else "https://github.com/$repository/blob/$branch/$path"
        }
        var t = link.replace(markdown) { m -> "${m.groupValues[1]}[${m.groupValues[2]}](${resolve(m.groupValues[3], m.groupValues[1] == "!")}${m.groupValues[4]})" }
        t = htmlSrc.replace(t) { m -> "${m.groupValues[1]}=\"${resolve(m.groupValues[2], m.groupValues[1] == "src")}\"" }
        return t
    }

    // Pictures laid out with HTML: rows of badges, centred banners, stats cards in tables.

    private const val IMAGES = "\u0000images"
    private val mdImage = Regex("""\[?!\[([^\]]*)]\(([^)\s]+)[^)]*\)(?:]\(([^)\s]+)[^)]*\))?""")
    private val blockOpen = Regex("<(p|div|center|table)\\b", RegexOption.IGNORE_CASE)
    private val blockClose = Regex("</(p|div|center|table)>", RegexOption.IGNORE_CASE)
    private val token = Regex("""<a\s[^>]*>|</a>|<picture[^>]*>[\s\S]*?</picture>|<img\s[^>]*?/?>|\[?!\[[^\]]*]\([^)]*\)(?:]\([^)]*\))?""", RegexOption.IGNORE_CASE)
    private val leftover = Regex("""<[^>]+>|&nbsp;|\s""", RegexOption.IGNORE_CASE)
    private val row = Regex("""<tr[^>]*>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
    private val cell = Regex("""<t[dh][^>]*>([\s\S]*?)</t[dh]>""", RegexOption.IGNORE_CASE)

    /** Paragraphs (blank-line separated, HTML blocks kept whole) that are only pictures become image rows. */
    private fun galleries(text: String, dark: Boolean): String {
        if (!text.contains("<img", ignoreCase = true) && !text.contains("<picture", ignoreCase = true) && !text.contains("<table", ignoreCase = true)) return text
        val pieces = mutableListOf<String>()
        val current = StringBuilder()
        var depth = 0
        for (line in text.split('\n')) {
            if (line.isBlank() && depth <= 0) {
                if (current.isNotEmpty()) pieces += current.toString()
                pieces += ""
                current.clear()
                continue
            }
            depth += blockOpen.findAll(line).count() - blockClose.findAll(line).count()
            current.append(line).append('\n')
        }
        if (current.isNotEmpty()) pieces += current.toString().removeSuffix("\n")
        return pieces.joinToString("\n") { piece -> gallery(piece, dark) ?: table(piece, dark) ?: piece }
    }

    private fun gallery(piece: String, dark: Boolean): String? {
        if ('<' !in piece) return null
        if (piece.contains("<table", ignoreCase = true)) return null
        val items = images(piece, dark) ?: return null
        val center = piece.contains("align=\"center\"", ignoreCase = true) || piece.contains("align=center", ignoreCase = true) ||
            piece.contains("<center", ignoreCase = true)
        return encodeImages(items, center) + "\n"
    }

    /** The pictures of [html] in order, or null when there is anything else than pictures and links. */
    private fun images(html: String, dark: Boolean): List<MdImage>? {
        if (leftover.replace(token.replace(html, ""), "").isNotEmpty()) return null
        val out = mutableListOf<MdImage>()
        var link: String? = null
        for (m in token.findAll(html)) {
            val v = m.value
            when {
                v.startsWith("<a", ignoreCase = true) -> link = attr(v, "href")
                v.equals("</a>", ignoreCase = true) -> link = null
                v.startsWith("<picture", ignoreCase = true) -> {
                    val sources = source.findAll(v).map { it.value }.toList()
                    val wanted = sources.firstOrNull { (attr(it, "media") ?: "").contains(if (dark) "dark" else "light") }
                    val chosen = wanted?.let { attr(it, "srcset")?.substringBefore(' ')?.substringBefore(',') }
                    val image = img.find(v)?.value
                    if (image != null) htmlImage(image, link, dark, chosen)?.let { out += it }
                    else if (chosen != null) out += MdImage(chosen, "", link, null, null, null)
                }
                v.startsWith("<img", ignoreCase = true) -> htmlImage(v, link, dark)?.let { out += it }
                else -> mdImage.find(v)?.let { im ->
                    val src = themedSrc(im.groupValues[2], dark) ?: return@let
                    out += MdImage(src, im.groupValues[1], im.groupValues[3].ifEmpty { null } ?: link, null, null, null)
                }
            }
        }
        return out.ifEmpty { null }
    }

    /** `#gh-dark-mode-only` pictures show in their theme only. */
    private fun themedSrc(src: String, dark: Boolean): String? = when {
        src.endsWith("#gh-dark-mode-only") -> if (dark) src.removeSuffix("#gh-dark-mode-only") else null
        src.endsWith("#gh-light-mode-only") -> if (!dark) src.removeSuffix("#gh-light-mode-only") else null
        else -> src
    }

    private fun htmlImage(tag: String, link: String?, dark: Boolean, override: String? = null): MdImage? {
        val src = themedSrc(override ?: attr(tag, "src") ?: unquoted(tag, "src") ?: return null, dark) ?: return null
        val width = attr(tag, "width") ?: unquoted(tag, "width")
        val height = attr(tag, "height") ?: unquoted(tag, "height")
        return MdImage(
            src, attr(tag, "alt").orEmpty(), link,
            width?.takeIf { !it.endsWith("%") }?.removeSuffix("px")?.trim()?.toIntOrNull(),
            height?.takeIf { !it.endsWith("%") }?.removeSuffix("px")?.trim()?.toIntOrNull(),
            width?.takeIf { it.endsWith("%") }?.removeSuffix("%")?.toFloatOrNull()?.div(100f)?.coerceIn(0.05f, 1f),
        )
    }

    private fun unquoted(tag: String, name: String): String? =
        Regex("\\s$name\\s*=\\s*([^\\s\"'>]+)", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)

    /** HTML tables: rows of pictures become image rows, other tables become Markdown tables. */
    private fun table(piece: String, dark: Boolean): String? {
        if (!piece.contains("<table", ignoreCase = true)) return null
        val rows = row.findAll(piece).map { r -> cell.findAll(r.groupValues[1]).map { it.groupValues[1].trim() }.toList() }.filter { it.isNotEmpty() }.toList()
        if (rows.isEmpty()) return null
        val center = piece.contains("align=\"center\"", ignoreCase = true)
        val pictureRows = rows.map { cells -> cells.map { images(it, dark) } }
        if (pictureRows.all { cells -> cells.all { it != null } }) {
            return pictureRows.joinToString("\n") { cells -> encodeImages(cells.flatMap { it!! }, center) } + "\n"
        }
        val width = rows.maxOf { it.size }
        fun clean(text: String) = img.replace(text) { imageMarkdown(it.value) }
            .replace(anchor) { m -> "[${m.groupValues[2].replace(Regex("<[^>]+>"), "").trim()}](${m.groupValues[1]})" }
            .replace(br, " ").replace(Regex("<[^>]+>"), "").replace('\n', ' ').replace("|", "\\|").trim()
        val lines = rows.map { cells -> "| " + (cells.map(::clean) + List(width - cells.size) { "" }).joinToString(" | ") + " |" }
        return (listOf(lines.first(), "|" + " --- |".repeat(width)) + lines.drop(1)).joinToString("\n") + "\n"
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
