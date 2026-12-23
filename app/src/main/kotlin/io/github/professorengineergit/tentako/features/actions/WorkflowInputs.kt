package io.github.professorengineergit.tentako.features.actions

enum class InputType { STRING, BOOLEAN, CHOICE, NUMBER, ENVIRONMENT }

data class DispatchInput(
    val name: String,
    val description: String?,
    val required: Boolean,
    val default: String?,
    val type: InputType,
    val options: List<String>,
) {
    val initial: String get() = when (type) {
        InputType.BOOLEAN -> if (default.equals("true", ignoreCase = true)) "true" else "false"
        InputType.CHOICE -> default?.takeIf { it in options } ?: options.firstOrNull().orEmpty()
        else -> default.orEmpty()
    }

    /** null = ok to send */
    fun problem(value: String): InputProblem? = when {
        required && value.isBlank() && type != InputType.BOOLEAN -> InputProblem.REQUIRED
        type == InputType.NUMBER && value.isNotBlank() && value.trim().toDoubleOrNull() == null -> InputProblem.NOT_A_NUMBER
        type == InputType.CHOICE && value.isNotEmpty() && options.isNotEmpty() && value !in options -> InputProblem.NOT_AN_OPTION
        else -> null
    }
}

enum class InputProblem { REQUIRED, NOT_A_NUMBER, NOT_AN_OPTION }

/** whether it can be run by hand, and with which inputs. [readable] false: our reader gave up, the file may still be fine */
data class DispatchSpec(val supported: Boolean, val inputs: List<DispatchInput>, val readable: Boolean = true) {
    /**
     * What the run gets. An emptied field counts too when the file has a default,
     * GitHub would fill that in for anything left out.
     */
    fun toSend(values: Map<String, String>): Map<String, String> = inputs
        .associateWith { values[it.name] ?: it.initial }
        .filter { (input, value) -> value.isNotEmpty() || !input.default.isNullOrEmpty() }
        .mapKeys { it.key.name }
}

/** reads `on.workflow_dispatch.inputs` */
object WorkflowInputs {
    fun parse(yaml: String): DispatchSpec {
        val unread = DispatchSpec(false, emptyList(), readable = "workflow_dispatch" !in yaml)
        val root = runCatching { MiniYaml.parse(yaml) }.getOrNull() as? Map<*, *> ?: return unread
        // YAML 1.1 parses a bare `on` as true and some parsers keep that, so accept both
        val on = root["on"] ?: root["true"] ?: return unread
        val dispatch: Any? = when (on) {
            is String -> return DispatchSpec(on == "workflow_dispatch", emptyList())
            is List<*> -> return DispatchSpec(on.any { it == "workflow_dispatch" }, emptyList())
            is Map<*, *> -> if (on.containsKey("workflow_dispatch")) on["workflow_dispatch"] else return DispatchSpec(false, emptyList())
            else -> return DispatchSpec(false, emptyList())
        }
        val inputs = ((dispatch as? Map<*, *>)?.get("inputs") as? Map<*, *>).orEmpty()
        return DispatchSpec(true, inputs.mapNotNull { (key, value) ->
            val name = key as? String ?: return@mapNotNull null
            val spec = value as? Map<*, *> ?: emptyMap<String, Any?>()
            val options = (spec["options"] as? List<*>).orEmpty().mapNotNull { it?.toString() }
            DispatchInput(
                name = name,
                description = (spec["description"] as? String)?.trim()?.takeIf { it.isNotEmpty() },
                required = (spec["required"] as? String).equals("true", ignoreCase = true),
                default = spec["default"]?.toString(),
                type = when ((spec["type"] as? String)?.lowercase()) {
                    "boolean" -> InputType.BOOLEAN
                    "choice" -> if (options.isEmpty()) InputType.STRING else InputType.CHOICE
                    "number" -> InputType.NUMBER
                    "environment" -> InputType.ENVIRONMENT
                    else -> InputType.STRING
                },
                options = options,
            )
        })
    }
}

/**
 * Just enough YAML for workflow files: block/flow collections, quoted and plain scalars, also over
 * several lines, comments, `|` and `>`, anchors and aliases. No multi-doc. Scalars stay strings.
 */
object MiniYaml {
    private class Line(var indent: Int, var text: String, val raw: String)

    fun parse(text: String): Any? {
        val lines = text.replace("\r\n", "\n").split('\n').map { raw ->
            val indent = raw.indexOfFirst { it != ' ' }.let { if (it < 0) raw.length else it }
            Line(indent, raw.substring(indent), raw)
        }
        val reader = Reader(lines)
        reader.skipEmpty()
        if (reader.done()) return null
        return reader.block(reader.peek().indent)
    }

    private class Reader(val lines: List<Line>) {
        var i = 0
        private val anchors = HashMap<String, Any?>()

        fun done() = i >= lines.size
        fun peek() = lines[i]

        fun isEmpty(line: Line) = line.text.isEmpty() || line.text.startsWith("#") || line.text == "---"

        fun skipEmpty() {
            while (!done() && isEmpty(peek())) i++
        }

        fun block(indent: Int): Any? {
            skipEmpty()
            if (done()) return null
            val text = peek().text
            return when {
                isItem(text) -> sequence(indent)
                keyOf(text) != null && text[0] != '[' && text[0] != '{' -> mapping(indent)
                // the value starts on a line of its own
                else -> { i++; value(text, indent - 1, false) }
            }
        }

        fun isItem(text: String) = text == "-" || text.startsWith("- ")

        fun sequence(indent: Int): List<Any?> {
            val out = mutableListOf<Any?>()
            while (true) {
                skipEmpty()
                if (done()) break
                val line = peek()
                if (line.indent != indent || !isItem(line.text)) break
                val content = line.text.removePrefix("-").trimStart()
                if (keyOf(content) != null && content[0] != '[' && content[0] != '{' && content[0] != '&') {
                    // "- key: value" starts a mapping at the column of "key"
                    line.indent = indent + (line.text.length - content.length)
                    line.text = content
                    out += mapping(line.indent)
                } else {
                    i++
                    out += value(content, indent, false)
                }
            }
            return out
        }

        fun mapping(indent: Int): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            while (true) {
                skipEmpty()
                if (done()) break
                val line = peek()
                if (line.indent != indent || isItem(line.text)) break
                val (key, rest) = keyOf(line.text) ?: break
                i++
                val value = value(rest, indent, true)
                if (key == "<<" && value is Map<*, *>) value.forEach { (k, v) -> out.putIfAbsent(k.toString(), v) } else out[key] = value
            }
            return out
        }

        /** what follows "key:" or "- ". it can go on below, deeper than [parent] */
        fun value(first: String, parent: Int, inMapping: Boolean): Any? {
            var text = stripComment(first).trim()
            var anchor: String? = null
            while (text.startsWith("&") || text.startsWith("!")) {
                val word = text.substringBefore(' ')
                if (word.startsWith("&")) anchor = word.drop(1)
                text = text.removePrefix(word).trim()
            }
            val result: Any? = when {
                text.isEmpty() -> {
                    skipEmpty()
                    when {
                        done() -> null
                        peek().indent > parent -> block(peek().indent)
                        inMapping && peek().indent == parent && isItem(peek().text) -> sequence(parent)
                        else -> null
                    }
                }
                text.startsWith("*") && ' ' !in text -> anchors[text.drop(1)]
                text.startsWith("|") || text.startsWith(">") -> blockScalar(parent, folded = text.startsWith(">"), keep = text.contains('+'), strip = text.contains('-'))
                else -> scalar(rest(text, parent))
            }
            if (anchor != null) anchors[anchor] = result
            return result
        }

        /** [text] with the lines that still belong to it */
        private fun rest(text: String, parent: Int): String {
            val flow = text[0] == '[' || text[0] == '{'
            val quote = text[0].takeIf { it == '"' || it == '\'' }
            var out = text
            while (true) {
                if (flow && balanced(out) || quote != null && closed(out, quote)) return out
                if (!flow) while (!done() && peek().text.isEmpty()) i++
                if (done()) {
                    if (flow || quote != null) throw IllegalArgumentException("never closed: ${text.take(40)}")
                    return out
                }
                val line = peek()
                if (!flow && line.indent <= parent) return out
                if (quote == null && line.text.startsWith("#")) {
                    if (!flow) return out
                    i++
                    continue
                }
                i++
                out += " " + (if (quote != null) line.text else stripComment(line.text)).trim()
            }
        }

        private fun closed(text: String, quote: Char): Boolean {
            var k = 1
            while (k < text.length) {
                when {
                    quote == '"' && text[k] == '\\' -> k++
                    text[k] == quote && quote == '\'' && text.getOrNull(k + 1) == quote -> k++
                    text[k] == quote -> return true
                }
                k++
            }
            return false
        }

        private fun balanced(text: String): Boolean {
            var depth = 0
            var quote: Char? = null
            text.forEachIndexed { k, c ->
                when {
                    quote != null -> if (c == quote) quote = null
                    (c == '"' || c == '\'') && (k == 0 || text[k - 1] in " [{,:") -> quote = c
                    c == '[' || c == '{' -> depth++
                    c == ']' || c == '}' -> depth--
                }
            }
            return depth <= 0
        }

        fun blockScalar(parent: Int, folded: Boolean, keep: Boolean, strip: Boolean): String {
            val body = mutableListOf<String>()
            var column = -1
            while (!done()) {
                val line = lines[i]
                if (line.text.isEmpty()) { body += ""; i++; continue }
                if (line.indent <= parent) break
                if (column < 0) column = line.indent
                body += line.raw.drop(column.coerceAtMost(line.indent))
                i++
            }
            while (!keep && body.isNotEmpty() && body.last().isEmpty()) body.removeAt(body.size - 1)
            val text = if (folded) {
                buildString {
                    body.forEachIndexed { n, s ->
                        if (n > 0) append(if (s.isEmpty() || body[n - 1].isEmpty()) "\n" else " ")
                        append(s)
                    }
                }
            } else body.joinToString("\n")
            return if (strip) text else text + "\n"
        }
    }

    /** null if not a mapping entry */
    internal fun keyOf(text: String): Pair<String, String>? {
        var quote: Char? = null
        var k = 0
        if (text.startsWith("\"") || text.startsWith("'")) {
            quote = text[0]
            k = 1
            while (k < text.length && text[k] != quote) k++
            k++
        }
        while (k < text.length) {
            val c = text[k]
            if (c == ':' && (k + 1 == text.length || text[k + 1] == ' ' || text[k + 1] == '\t')) {
                val key = text.substring(0, k).trim().let { if (quote != null) unquote(it) else it }
                return key to text.substring(k + 1)
            }
            if (c == '#' && k > 0 && text[k - 1] == ' ') return null
            k++
        }
        return null
    }

    internal fun scalar(input: String): Any? {
        val text = stripComment(input).trim()
        return when {
            text.startsWith("[") && text.endsWith("]") -> splitFlow(text.substring(1, text.length - 1)).map { scalar(it) }
            text.startsWith("{") && text.endsWith("}") -> splitFlow(text.substring(1, text.length - 1)).mapNotNull { part ->
                keyOf(part)?.let { (k, v) -> k to scalar(v) } ?: (part.trim() to null)
            }.toMap()
            text == "~" || text == "null" -> null
            else -> unquote(text)
        }
    }

    private fun unquote(text: String): String = when {
        text.length >= 2 && text.startsWith("'") && text.endsWith("'") -> text.substring(1, text.length - 1).replace("''", "'")
        text.length >= 2 && text.startsWith("\"") && text.endsWith("\"") -> text.substring(1, text.length - 1)
            .replace("\\n", "\n").replace("\\t", "\t").replace("\\\"", "\"").replace("\\\\", "\\")
        else -> text
    }

    // only outside quotes
    internal fun stripComment(text: String): String {
        var quote: Char? = null
        for (k in text.indices) {
            val c = text[k]
            when {
                quote != null -> if (c == quote) quote = null
                c == '"' || c == '\'' -> if (k == 0 || text[k - 1] == ' ' || text[k - 1] == '[' || text[k - 1] == ',' || text[k - 1] == ':') quote = c
                c == '#' && (k == 0 || text[k - 1] == ' ') -> return text.substring(0, k)
            }
        }
        return text
    }

    private fun splitFlow(text: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        var quote: Char? = null
        val current = StringBuilder()
        for (c in text) {
            when {
                quote != null -> { if (c == quote) quote = null; current.append(c) }
                c == '"' || c == '\'' -> { quote = c; current.append(c) }
                c == '[' || c == '{' -> { depth++; current.append(c) }
                c == ']' || c == '}' -> { depth--; current.append(c) }
                c == ',' && depth == 0 -> { parts += current.toString().trim(); current.clear() }
                else -> current.append(c)
            }
        }
        if (current.isNotBlank()) parts += current.toString().trim()
        return parts
    }
}
