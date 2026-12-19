package io.github.professorengineergit.tentako.features.repos

import java.net.URLDecoder

/** makes READMEs work outside github.com: absolute links/images, `<picture>` by theme, layout HTML -> Markdown */
object ReadmeLinks {
    private val fence = Regex("^\\s{0,3}(```|~~~)")
    private val picture = Regex("<picture[^>]*>(.*?)</picture>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val source = Regex("<source\\s[^>]*>", RegexOption.IGNORE_CASE)
    private val img = Regex("<img\\s[^>]*?/?>", RegexOption.IGNORE_CASE)
    private val anchor = Regex("<a\\s[^>]*?href\\s*=\\s*\"([^\"]*)\"[^>]*>(.*?)</a>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val heading = Regex("<h([1-6])[^>]*>(.*?)</h\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val lineBreak = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
    private val wrapper = Regex("</?(p|div|center|span|sup|sub|details|summary|kbd|picture|source)(\\s[^>]*)?>", RegexOption.IGNORE_CASE)
    private val bold = Regex("</?(b|strong)>", RegexOption.IGNORE_CASE)
    private val italic = Regex("</?(em|i)>", RegexOption.IGNORE_CASE)
    private val comment = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val markdownLink = Regex("(!?)\\[((?:[^\\[\\]]|\\[[^\\]]*])*)]\\(\\s*<?([^)\\s>]*)>?(\\s+\"[^\"]*\")?\\s*\\)")
    private val reference = Regex("^(\\s{0,3}\\[[^\\]]+]:\\s*)(\\S+)(.*)$")

    /** [dir] = folder of the file in the repo ("" for root), [ref] = branch/tag/sha */
    fun rewrite(markdown: String, repo: String, ref: String, dir: String, dark: Boolean): String {
        val out = StringBuilder()
        val prose = StringBuilder()
        var inCode = false
        fun flush() {
            if (prose.isNotEmpty()) out.append(rewriteProse(prose.toString(), repo, ref, dir, dark))
            prose.setLength(0)
        }
        markdown.split('\n').forEachIndexed { index, line ->
            val text = if (index > 0) "\n$line" else line
            if (fence.containsMatchIn(line)) {
                if (!inCode) flush()
                inCode = !inCode
                out.append(text)
            } else if (inCode) {
                out.append(text)
            } else {
                prose.append(text)
            }
        }
        flush()
        return out.toString()
    }

    private fun rewriteProse(text: String, repo: String, ref: String, dir: String, dark: Boolean): String {
        var s = comment.replace(text, "")
        s = picture.replace(s) { match -> choosePicture(match.groupValues[1], dark) }
        s = img.replace(s) { match ->
            val src = attribute(match.value, "src") ?: return@replace ""
            val alt = attribute(match.value, "alt").orEmpty().replace("[", "").replace("]", "")
            "![$alt](${absolute(src, repo, ref, dir, image = true)})"
        }
        s = anchor.replace(s) { match ->
            val inner = match.groupValues[2].trim().replace(Regex("\\s*\\n\\s*"), " ")
            if (inner.isEmpty()) "" else "[$inner](${absolute(match.groupValues[1], repo, ref, dir, image = false)})"
        }
        s = heading.replace(s) { match -> "\n" + "#".repeat(match.groupValues[1].toInt()) + " " + match.groupValues[2].trim() + "\n" }
        s = lineBreak.replace(s, "  \n")
        s = wrapper.replace(s, "")
        s = bold.replace(s, "**")
        s = italic.replace(s, "_")
        s = links(s, repo, ref, dir)
        s = s.split('\n').joinToString("\n") { line ->
            reference.matchEntire(line)?.let { m -> m.groupValues[1] + absolute(m.groupValues[2], repo, ref, dir, image = false) + m.groupValues[3] } ?: line
        }
        return s
    }

    // an image inside a link's text gets rewritten too
    private fun links(text: String, repo: String, ref: String, dir: String): String = markdownLink.replace(text) { match ->
        val bang = match.groupValues[1]
        val url = absolute(match.groupValues[3], repo, ref, dir, image = bang.isNotEmpty())
        val inner = match.groupValues[2].let { if ("](" in it) links(it, repo, ref, dir) else it }
        "$bang[$inner]($url${match.groupValues[4]})"
    }

    private fun choosePicture(inner: String, dark: Boolean): String {
        val fallback = img.find(inner)?.value
        val wanted = if (dark) "dark" else "light"
        val chosen = source.findAll(inner).map { it.value }.firstOrNull { tag ->
            attribute(tag, "media")?.contains("prefers-color-scheme: $wanted", ignoreCase = true) == true ||
                attribute(tag, "media")?.contains("prefers-color-scheme:$wanted", ignoreCase = true) == true
        }
        val src = chosen?.let { attribute(it, "srcset")?.substringBefore(' ')?.substringBefore(',') }
        if (src == null) return fallback.orEmpty()
        val alt = fallback?.let { attribute(it, "alt") }.orEmpty().replace("\"", "")
        return "<img src=\"$src\" alt=\"$alt\">"
    }

    private fun attribute(tag: String, name: String): String? =
        Regex("\\s$name\\s*=\\s*(\"([^\"]*)\"|'([^']*)')", RegexOption.IGNORE_CASE).find(tag)
            ?.let { it.groupValues[2].ifEmpty { it.groupValues[3] } }
            ?.replace("&amp;", "&")

    private val absoluteScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

    /** images -> raw file, links -> github.com page (opened natively) */
    fun absolute(url: String, repo: String, ref: String, dir: String, image: Boolean): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("//") || absoluteScheme.containsMatchIn(trimmed)) return trimmed
        val fragment = trimmed.substringAfter('#', "").let { if (it.isEmpty()) "" else "#$it" }
        val withoutFragment = trimmed.substringBefore('#').substringBefore('?')
        val decoded = runCatching { URLDecoder.decode(withoutFragment.replace("+", "%2B"), "UTF-8") }.getOrDefault(withoutFragment)
        val folder = decoded.endsWith("/")
        val path = normalize(if (decoded.startsWith("/")) decoded else if (dir.isEmpty()) decoded else "$dir/$decoded")
        if (image) return "https://raw.githubusercontent.com/$repo/${RepoPaths.encodePath(ref)}/${RepoPaths.encodePath(path)}"
        if (path.isEmpty()) return "https://github.com/$repo/tree/${RepoPaths.encodePath(ref)}$fragment"
        val kind = if (folder) "tree" else "blob"
        return "https://github.com/$repo/$kind/${RepoPaths.encodePath(ref)}/${RepoPaths.encodePath(path)}$fragment"
    }

    /** never goes above the repo root */
    fun normalize(path: String): String {
        val out = ArrayDeque<String>()
        for (part in path.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> out.removeLastOrNull()
                else -> out.addLast(part)
            }
        }
        return out.joinToString("/")
    }
}
