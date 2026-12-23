package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.Hosts
import java.net.URLDecoder

/** makes READMEs work outside github.com: absolute links and images, html is left to RichMarkdown */
object ReadmeLinks {
    private val fence = Regex("^\\s{0,3}(```|~~~)")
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

    private val urlAttribute = Regex("(\\s(?:src|href|srcset)\\s*=\\s*)(\"([^\"]*)\"|'([^']*)')", RegexOption.IGNORE_CASE)

    // html stays html: RichMarkdown knows details, sizes, centering, tables. only urls change here
    private fun rewriteProse(text: String, repo: String, ref: String, dir: String, dark: Boolean): String {
        var s = urlAttribute.replace(text) { m ->
            val raw = m.groupValues[3].ifEmpty { m.groupValues[4] }
            val name = m.groupValues[1].trim().substringBefore('=').trim().lowercase()
            val fixed = if (name == "srcset") raw.split(',').joinToString(", ") { part ->
                val bits = part.trim().split(Regex("\\s+"), limit = 2)
                absolute(bits[0], repo, ref, dir, image = true) + (bits.getOrNull(1)?.let { " $it" } ?: "")
            } else absolute(raw.replace("&amp;", "&"), repo, ref, dir, image = name == "src")
            m.groupValues[1] + "\"" + fixed.replace("\"", "%22") + "\""
        }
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
        // a server's pictures never come from github.com
        if (image && Hosts.enterprise) return "${Hosts.web}/$repo/raw/${RepoPaths.encodePath(ref)}/${RepoPaths.encodePath(path)}"
        if (image) return "https://raw.githubusercontent.com/$repo/${RepoPaths.encodePath(ref)}/${RepoPaths.encodePath(path)}"
        if (path.isEmpty()) return "${Hosts.web}/$repo/tree/${RepoPaths.encodePath(ref)}$fragment"
        val kind = if (folder) "tree" else "blob"
        return "${Hosts.web}/$repo/$kind/${RepoPaths.encodePath(ref)}/${RepoPaths.encodePath(path)}$fragment"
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
