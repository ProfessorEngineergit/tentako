package io.github.professorengineergit.tentako.features.translate

import io.github.professorengineergit.tentako.features.people.markdown.MdOptions
import io.github.professorengineergit.tentako.features.people.markdown.RichMarkdown
import io.github.professorengineergit.tentako.ui.headings

/** links to a heading carry its words, so they have to follow when it is translated */
internal object HeadingLinks {
    private val link = Regex("""(\]\(|href=["'])#([^)"'\s]+)""")

    fun repair(original: String, translated: String): String {
        if (!link.containsMatchIn(original)) return translated
        val options = MdOptions(null, false, mermaid = true, math = true)
        val before = headings(RichMarkdown.parse(original, options)).map { it.id }
        val after = headings(RichMarkdown.parse(translated, options)).map { it.id }
        if (before.size != after.size) return translated
        val moved = before.zip(after).toMap()
        return link.replace(translated) { m -> moved[m.groupValues[2].lowercase()]?.let { m.groupValues[1] + "#" + it } ?: m.value }
    }
}
