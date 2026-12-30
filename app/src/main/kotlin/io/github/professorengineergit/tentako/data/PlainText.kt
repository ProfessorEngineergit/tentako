package io.github.professorengineergit.tentako.data

import io.github.professorengineergit.tentako.features.people.markdown.Emoji

private val COMMENT = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
private val FENCE = Regex("^\\s*(```|~~~)")
private val RULE = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
private val START = Regex("^\\s*(#{1,6}\\s+|[-*+]\\s+(\\[[ xX]]\\s+)?)")
private val CODE = Regex("(`+)(.+?)\\1")
private val ESCAPED = Regex("\\\\([\\\\`*_{}\\[\\]()#+.!|<>~-])")
private val IMAGE = Regex("!\\[[^\\]]*]\\([^)]*\\)")
private val LINK = Regex("\\[([^\\]]+)]\\([^)]*\\)")
private val AUTOLINK = Regex("<((https?|mailto):[^>\\s]+)>")
private val TAG = Regex("</?[a-zA-Z][^>]*>")
private val STRONG = Regex("(\\*\\*|~~)(?=\\S)(.+?)(?<=\\S)\\1")
private val EMPHASIS = Regex("(?<![\\p{L}\\p{N}_*])(\\*|_{1,3})(?=\\S)(.+?)(?<=\\S)\\1(?![\\p{L}\\p{N}_*])")
private val SPACE = Regex("\\s+")

/** Markdown as one line to read in passing: no marks, quotes, pictures or comments. Code stays as written */
fun plainText(markdown: String, max: Int = 400): String {
    // what must not be read as a mark, put back at the end
    val kept = mutableListOf<String>()
    fun keep(text: String): String { kept += text; return "\u0000${kept.size - 1}\u0000" }

    var fenced = false
    val text = markdown.replace(COMMENT, "").lineSequence().mapNotNull { line ->
        when {
            FENCE.containsMatchIn(line) -> { fenced = !fenced; null }
            fenced -> keep(line)
            line.trimStart().startsWith(">") || RULE.matches(line) -> null
            else -> line.replace(START, "")
        }
    }.joinToString("\n")
        .replace(CODE) { keep(it.groupValues[2].trim()) }
        .replace(ESCAPED) { keep(it.groupValues[1]) }
        .let(Emoji::replace)
        .replace(IMAGE, "").replace(LINK, "$1").replace(AUTOLINK, "$1").replace(TAG, "")
        .replace(STRONG, "$2").replace(EMPHASIS, "$2")
        .replace(Regex("\u0000(\\d+)\u0000")) { kept[it.groupValues[1].toInt()] }
        .replace(SPACE, " ").trim()
    return shortened(text, max)
}

/** never half an emoji at the cut */
fun shortened(text: String, max: Int): String {
    if (text.length <= max) return text
    val cut = text.take(max - 1)
    return (if (cut.last().isHighSurrogate()) cut.dropLast(1) else cut).trimEnd() + "…"
}
