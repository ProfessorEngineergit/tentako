package io.github.professorengineergit.tentako.features.issues


/** Tiny YAML reader, just enough for issue forms and their config. Scalars come back as strings, maps keep file order. Never throws; anything it can't read becomes a plain string */
object Yaml {
    fun parse(text: String): Any? {
        val reader = Reader(text.replace("\r\n", "\n").replace('\t', ' ').lines().toMutableList())
        reader.skipDocumentStart()
        return reader.node(0)
    }

    private class Reader(val lines: MutableList<String>) {
        var at = 0

        fun skipDocumentStart() {
            skipEmpty()
            if (at < lines.size && lines[at].trim() == "---") at++
        }

        private fun indentOf(line: String) = line.length - line.trimStart().length

        private fun isEmpty(line: String): Boolean {
            val t = line.trim()
            return t.isEmpty() || t.startsWith("#")
        }

        fun skipEmpty() {
            while (at < lines.size && isEmpty(lines[at])) at++
        }

        fun node(min: Int): Any? {
            skipEmpty()
            if (at >= lines.size) return null
            val line = lines[at]
            val indent = indentOf(line)
            if (indent < min) return null
            val text = line.trim()
            if (text == "---" || text == "...") return null
            return when {
                isItem(text) -> sequence(indent)
                keyOf(text) != null -> mapping(indent)
                else -> {
                    at++
                    plain(inline(text), indent - 1)
                }
            }
        }

        private fun isItem(text: String) = text == "-" || text.startsWith("- ")

        fun sequence(indent: Int): List<Any?> {
            val out = mutableListOf<Any?>()
            while (true) {
                skipEmpty()
                if (at >= lines.size) break
                val line = lines[at]
                if (indentOf(line) != indent || !isItem(line.trim())) break
                val content = line.trim().removePrefix("-")
                val rest = content.trimStart()
                if (rest.isEmpty() || rest.startsWith("#")) {
                    at++
                    out += node(indent + 1)
                    continue
                }
                // "- key: value" starts a mapping, treat the dash as a space
                val offset = indent + 1 + (content.length - rest.length)
                if (isItem(rest) || keyOf(rest) != null) {
                    lines[at] = " ".repeat(offset) + rest
                    out += node(offset)
                } else {
                    at++
                    out += scalarAfter(rest, indent)
                }
            }
            return out
        }

        fun mapping(indent: Int): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            while (true) {
                skipEmpty()
                if (at >= lines.size) break
                val line = lines[at]
                if (indentOf(line) != indent) break
                val text = line.trim()
                val split = keyOf(text) ?: break
                at++
                val key = unquote(split.first)
                val rest = split.second.trim()
                out[key] = if (rest.isEmpty() || rest.startsWith("#")) {
                    skipEmpty()
                    // sequence may sit at the same indent as its key
                    if (at < lines.size && indentOf(lines[at]) == indent && isItem(lines[at].trim())) sequence(indent)
                    else node(indent + 1)
                } else {
                    scalarAfter(rest, indent)
                }
            }
            return out
        }

        private fun scalarAfter(rest: String, parent: Int): Any? {
            val header = stripComment(rest).trim()
            if (header.startsWith("|") || header.startsWith(">")) return block(header, parent)
            return plain(inline(header), parent)
        }

        /** continuation lines get joined with spaces */
        private fun plain(first: Any?, parent: Int): Any? {
            if (first !is String) return first
            val parts = mutableListOf(first)
            while (at < lines.size) {
                val line = lines[at]
                if (line.isBlank() || indentOf(line) <= parent) break
                val t = line.trim()
                if (t.startsWith("#") || isItem(t) || keyOf(t) != null) break
                parts += stripComment(t).trim()
                at++
            }
            return parts.joinToString(" ")
        }

        private fun block(header: String, parent: Int): String {
            val folded = header.startsWith(">")
            val chomp = when {
                '-' in header -> '-'
                '+' in header -> '+'
                else -> ' '
            }
            val explicit = header.firstOrNull { it.isDigit() }?.digitToInt()
            val body = mutableListOf<String>()
            var contentIndent = explicit?.let { parent + it }
            while (at < lines.size) {
                val line = lines[at]
                if (line.isBlank()) {
                    body += ""
                    at++
                    continue
                }
                val indent = indentOf(line)
                if (contentIndent == null) {
                    if (indent <= parent) break
                    contentIndent = indent
                }
                if (indent < contentIndent) break
                body += line.substring(contentIndent)
                at++
            }
            // trailing blank lines belong to chomping, not content
            var trailing = 0
            while (body.isNotEmpty() && body.last().isEmpty()) {
                body.removeAt(body.lastIndex)
                trailing++
            }
            val text = if (folded) fold(body) else body.joinToString("\n")
            return when (chomp) {
                '-' -> text
                '+' -> text + "\n".repeat(trailing + 1)
                else -> if (text.isEmpty()) "" else text + "\n"
            }
        }

        private fun fold(lines: List<String>): String {
            val out = StringBuilder()
            var previous: String? = null
            for (line in lines) {
                val literal = line.startsWith(" ")
                when {
                    previous == null -> out.append(line)
                    line.isEmpty() -> out.append("\n")
                    previous.isEmpty() || literal || previous.startsWith(" ") -> {
                        if (previous.isNotEmpty()) out.append("\n")
                        out.append(line)
                    }
                    else -> out.append(" ").append(line)
                }
                previous = line
            }
            return out.toString()
        }
    }

    /** null if not a key */
    internal fun keyOf(text: String): Pair<String, String>? {
        if (text.startsWith("[") || text.startsWith("{") || text.startsWith("#")) return null
        var quote: Char? = null
        for (i in text.indices) {
            val c = text[i]
            when {
                quote != null -> if (c == quote) quote = null
                i == 0 && (c == '"' || c == '\'') -> quote = c
                c == ':' && (i == text.lastIndex || text[i + 1] == ' ') -> {
                    val key = text.substring(0, i).trim()
                    return if (key.isEmpty()) null else key to text.substring(i + 1)
                }
                c == ' ' && i + 1 < text.length && text[i + 1] == '#' -> return null
            }
        }
        return null
    }

    internal fun stripComment(text: String): String {
        var quote: Char? = null
        for (i in text.indices) {
            val c = text[i]
            when {
                quote != null -> if (c == quote) quote = null
                c == '"' || c == '\'' -> if (i == 0 || text[i - 1] == ' ' || text[i - 1] == '[' || text[i - 1] == ',') quote = c
                c == '#' && (i == 0 || text[i - 1] == ' ') -> return text.substring(0, i).trimEnd()
            }
        }
        return text
    }

    internal fun inline(raw: String): Any? {
        val text = stripComment(raw).trim()
        return when {
            text.isEmpty() || text == "~" || text == "null" -> null
            text.startsWith("[") && text.endsWith("]") -> splitFlow(text.substring(1, text.length - 1)).map { inline(it) }
            text.startsWith("{") && text.endsWith("}") -> splitFlow(text.substring(1, text.length - 1)).mapNotNull { part ->
                keyOf(part)?.let { (k, v) -> unquote(k) to inline(v) }
            }.toMap(LinkedHashMap())
            text.startsWith("\"") || text.startsWith("'") -> unquote(text)
            else -> text
        }
    }

    private fun splitFlow(text: String): List<String> {
        val parts = mutableListOf<String>()
        var quote: Char? = null
        var depth = 0
        val current = StringBuilder()
        for (c in text) {
            when {
                quote != null -> {
                    if (c == quote) quote = null
                    current.append(c)
                }
                c == '"' || c == '\'' -> {
                    quote = c
                    current.append(c)
                }
                c == '[' || c == '{' -> {
                    depth++
                    current.append(c)
                }
                c == ']' || c == '}' -> {
                    depth--
                    current.append(c)
                }
                c == ',' && depth == 0 -> {
                    parts += current.toString().trim()
                    current.clear()
                }
                else -> current.append(c)
            }
        }
        if (current.isNotBlank()) parts += current.toString().trim()
        return parts.filter { it.isNotEmpty() }
    }

    internal fun unquote(text: String): String {
        if (text.length >= 2 && text.startsWith("'") && text.endsWith("'")) {
            return text.substring(1, text.length - 1).replace("''", "'")
        }
        if (text.length >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
            val inner = text.substring(1, text.length - 1)
            val out = StringBuilder()
            var i = 0
            while (i < inner.length) {
                val c = inner[i]
                if (c == '\\' && i + 1 < inner.length) {
                    when (val n = inner[i + 1]) {
                        'n' -> out.append('\n')
                        't' -> out.append('\t')
                        '"' -> out.append('"')
                        '\\' -> out.append('\\')
                        '/' -> out.append('/')
                        'u' -> if (i + 5 < inner.length + 0 && i + 6 <= inner.length) {
                            inner.substring(i + 2, i + 6).toIntOrNull(16)?.let { out.append(it.toChar()) }
                            i += 4
                        }
                        else -> out.append(n)
                    }
                    i += 2
                } else {
                    out.append(c)
                    i++
                }
            }
            return out.toString()
        }
        return text
    }
}

internal fun Any?.str(key: String): String? = (this as? Map<*, *>)?.get(key)?.let { if (it is String) it else null }
internal fun Any?.map(key: String): Map<*, *>? = (this as? Map<*, *>)?.get(key) as? Map<*, *>
internal fun Any?.list(key: String): List<*>? = (this as? Map<*, *>)?.get(key) as? List<*>
internal fun Any?.bool(key: String, default: Boolean = false): Boolean =
    when ((this as? Map<*, *>)?.get(key)?.toString()?.lowercase()) {
        "true", "yes", "on" -> true
        "false", "no", "off" -> false
        else -> default
    }

// list or comma separated string
internal fun Any?.names(key: String): List<String> = when (val v = (this as? Map<*, *>)?.get(key)) {
    is List<*> -> v.mapNotNull { it?.toString()?.trim() }.filter { it.isNotEmpty() }
    is String -> v.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    else -> emptyList()
}
