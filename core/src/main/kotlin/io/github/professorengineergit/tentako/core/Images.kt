package io.github.professorengineergit.tentako.core

object Images {
    private val imgTag = Regex("<img\\s[^>]*>", RegexOption.IGNORE_CASE)

    /** use the rendered [html]'s image URLs: they go through GitHub's proxy, so image hosts don't see the reader */
    fun proxied(markdown: String, html: String?): String {
        if (html.isNullOrEmpty()) return markdown
        var out = markdown
        imgTag.findAll(html).forEach { tag ->
            val src = attribute(tag.value, "src")
            val original = attribute(tag.value, "data-canonical-src")
            if (src != null && original != null && src != original && src.startsWith("https://")) {
                out = out.replace(original, src)
            }
        }
        return out
    }

    private val markdownImage = Regex("!\\[([^\\]]*)]\\(([^)\\s]+)[^)]*\\)")

    /** for "do not load images" */
    fun asLinks(markdown: String): String =
        markdownImage.replace(markdown) { "[\uD83D\uDDBC ${it.groupValues[1].ifBlank { "image" }}](${it.groupValues[2]})" }
            .replace(imgTag) { tag ->
                val src = attribute(tag.value, "src") ?: return@replace ""
                "[\uD83D\uDDBC ${attribute(tag.value, "alt")?.ifBlank { null } ?: "image"}]($src)"
            }

    private fun attribute(tag: String, name: String): String? =
        Regex("\\s$name=\"([^\"]*)\"", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)
            ?.replace("&amp;", "&")?.replace("&quot;", "\"")
}
