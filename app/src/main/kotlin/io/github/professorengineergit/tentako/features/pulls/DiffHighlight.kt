package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.features.repos.CodeText
import io.github.professorengineergit.tentako.features.repos.Highlighter
import io.github.professorengineergit.tentako.features.repos.Token

/** the file viewer's highlighter on the pieces a diff has. Slow for big files, never call it on the main thread */
object DiffHighlight {
    private const val MOST_LINES = 5000

    /** by line index; positions count in the line as GitHub sent it, tabs included */
    fun of(view: FileView): Map<Int, List<Token>> {
        if (view.lineCount > MOST_LINES) return emptyMap()
        val language = Highlighter.languageFor(view.path) ?: return emptyMap()
        val out = HashMap<Int, List<Token>>()
        for (hunk in view.hunks) {
            // each side is code of its own; together they'd open strings and comments that never close
            for (side in Side.entries) {
                val lines = hunk.lines.filter { it.kind != LineKind.NOTE && it.kind != if (side == Side.LEFT) LineKind.ADDED else LineKind.DELETED }
                if (side == Side.LEFT && lines.none { it.kind == LineKind.DELETED }) continue
                val text = lines.joinToString("\n") { it.text.take(Diff.LONGEST) }
                CodeText.tokensPerLine(text, Highlighter.tokenize(text, language)).forEachIndexed { i, tokens ->
                    val line = lines.getOrNull(i) ?: return@forEachIndexed
                    if (tokens.isNotEmpty() && line.side == side) out[line.index] = tokens
                }
            }
        }
        return out
    }

    /** a whole file, for the lines around the hunks */
    fun of(path: String, lines: List<String>): List<List<Token>> {
        if (lines.sumOf { it.length + 1 } > CodeText.HIGHLIGHT_LIMIT) return emptyList()
        val language = Highlighter.languageFor(path) ?: return emptyList()
        val text = lines.joinToString("\n")
        return CodeText.tokensPerLine(text, Highlighter.tokenize(text, language))
    }

    /** where each character of [text] ends up once tabs are spaces; one longer than the text */
    fun columns(text: String, tabWidth: Int): IntArray {
        val out = IntArray(text.length + 1)
        var column = 0
        for (i in text.indices) {
            out[i] = column
            column += if (text[i] == '\t') tabWidth - column % tabWidth else 1
        }
        out[text.length] = column
        return out
    }
}
