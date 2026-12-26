package io.github.professorengineergit.tentako.features.repos

// no Android, testable
object CodeText {
    /** no highlighting above this, too slow */
    const val HIGHLIGHT_LIMIT = 1_000_000

    /** a field lays out everything again with every letter */
    const val EDIT_HIGHLIGHT_LIMIT = 100_000

    /** [tokens] were found in [text] */
    class Coloured(val text: String, val tokens: List<Token>) {
        /** the same tokens moved along for a text that was typed on since */
        fun on(now: String): List<Token> {
            if (now == text || tokens.isEmpty()) return tokens
            val same = now.commonPrefixWith(text).length
            val tail = minOf(now.length, text.length) - same
            var end = 0
            while (end < tail && now[now.length - 1 - end] == text[text.length - 1 - end]) end++
            val moved = now.length - text.length
            return tokens.mapNotNull {
                when {
                    it.end <= same -> it
                    it.start >= text.length - end -> it.copy(start = it.start + moved, end = it.end + moved)
                    // typed into it
                    it.start <= same && it.end >= text.length - end -> it.copy(end = it.end + moved).takeIf { t -> t.end > t.start }
                    else -> null
                }
            }
        }
    }
    /** always wrapped above this, can't scroll that wide */
    const val WIDE_LINE = 2_000

    fun expandTabs(text: String, width: Int): String {
        if ('\t' !in text) return text
        val out = StringBuilder(text.length + 64)
        var column = 0
        for (c in text) {
            when (c) {
                '\t' -> {
                    val spaces = width - column % width
                    repeat(spaces) { out.append(' ') }
                    column += spaces
                }
                '\n' -> {
                    out.append(c)
                    column = 0
                }
                else -> {
                    out.append(c)
                    column++
                }
            }
        }
        return out.toString()
    }

    /** always at least one line */
    fun lineStarts(text: String): IntArray {
        val starts = ArrayList<Int>()
        starts += 0
        text.forEachIndexed { i, c -> if (c == '\n') starts += i + 1 }
        // trailing newline doesn't start another line
        if (starts.size > 1 && starts.last() == text.length) starts.removeAt(starts.size - 1)
        return starts.toIntArray()
    }

    /** no empty last line after a trailing newline */
    fun lines(text: String): List<String> {
        val starts = lineStarts(text)
        return starts.indices.map { i ->
            val end = if (i + 1 < starts.size) starts[i + 1] - 1 else text.length
            text.substring(starts[i], end).removeSuffix("\n").removeSuffix("\r")
        }
    }

    /** these lines as they are in the file */
    fun slice(text: String, range: LineRange): String {
        val all = lines(text)
        return if (range.first > all.size) "" else all.subList(range.first - 1, minOf(range.last, all.size)).joinToString("\n")
    }

    /** real size when the file is only a Git LFS pointer */
    fun lfsSize(bytes: ByteArray?): Long? {
        if (bytes == null || bytes.size > 1024) return null
        val text = String(bytes, Charsets.UTF_8)
        if (!text.startsWith("version https://git-lfs.github.com/spec/")) return null
        return text.lineSequence().firstOrNull { it.startsWith("size ") }?.substring(5)?.trim()?.toLongOrNull()
    }

    /** (line, start, end), case insensitive */
    fun find(lines: List<String>, query: String): List<Match> {
        if (query.isEmpty()) return emptyList()
        val out = ArrayList<Match>()
        lines.forEachIndexed { index, line ->
            var from = 0
            while (true) {
                val at = line.indexOf(query, from, ignoreCase = true)
                if (at < 0) break
                out += Match(index, at, at + query.length)
                from = at + maxOf(1, query.length)
            }
        }
        return out
    }

    data class Match(val line: Int, val start: Int, val end: Int)

    /** where [query] begins, one after the other */
    fun offsets(text: String, query: String): List<Int> = if (query.isEmpty()) emptyList() else
        generateSequence(text.indexOf(query, 0, ignoreCase = true)) { text.indexOf(query, it + query.length, ignoreCase = true) }.takeWhile { it >= 0 }.toList()

    /** the place in [offsets] to go to from the selection [from]..[to], around the end if need be */
    fun nextOffset(offsets: List<Int>, from: Int, to: Int, forward: Boolean): Int = when {
        offsets.isEmpty() -> -1
        forward -> offsets.indexOfFirst { it >= to }.let { if (it < 0) 0 else it }
        else -> offsets.indexOfLast { it < from }.let { if (it < 0) offsets.lastIndex else it }
    }

    /** where to scroll sideways so that [start]..[end] is in view beside the [pinned] numbers, null when it is */
    fun sideways(now: Int, view: Int, pinned: Int, start: Int, end: Int): Int? = when {
        start >= now + pinned && end <= now + view -> null
        end <= view -> 0
        else -> (start - pinned - (view - pinned) / 3).coerceAtLeast(0)
    }

    fun tokensPerLine(text: String, tokens: List<Token>): List<List<Token>> {
        val starts = lineStarts(text)
        val out = List(starts.size) { ArrayList<Token>() }
        val n = starts.size
        var line = 0
        for (token in tokens) {
            while (line + 1 < n && starts[line + 1] <= token.start) line++
            var l = line
            while (l < n && starts[l] < token.end) {
                val lineEnd = if (l + 1 < n) starts[l + 1] - 1 else text.length
                val s = maxOf(token.start, starts[l])
                val e = minOf(token.end, lineEnd)
                if (e > s) out[l] += Token(s - starts[l], e - starts[l], token.type)
                l++
            }
        }
        return out
    }

    // zero byte near the start, same heuristic as git
    fun isBinary(bytes: ByteArray): Boolean {
        val n = minOf(bytes.size, 8000)
        for (i in 0 until n) if (bytes[i] == 0.toByte()) return true
        return false
    }

    enum class Kind { TEXT, MARKDOWN, IMAGE, SVG, PDF, BINARY }

    fun kindOf(name: String, bytes: ByteArray?): Kind {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            ext == "svg" -> Kind.SVG
            ext in setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "ico", "avif", "heic") -> Kind.IMAGE
            ext == "pdf" -> Kind.PDF
            ext in setOf("md", "markdown", "mdown", "mkd", "mdx") -> Kind.MARKDOWN
            bytes != null && isBinary(bytes) -> Kind.BINARY
            ext in setOf("zip", "jar", "aar", "apk", "so", "dll", "exe", "bin", "class", "dex", "ttf", "otf", "woff", "woff2", "mp3", "mp4", "mov", "gz", "tgz", "7z", "rar", "keystore", "jks") -> Kind.BINARY
            else -> Kind.TEXT
        }
    }
}
