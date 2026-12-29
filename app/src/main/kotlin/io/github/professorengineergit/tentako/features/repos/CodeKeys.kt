package io.github.professorengineergit.tentako.features.repos

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** what a code editor does that a plain text field doesn't. All of it goes through [EditorModel.change], so undo knows it */
internal object CodeKeys {
    /** a tab, or as many spaces as the file uses */
    fun unit(text: String, name: String): String {
        // these two have no choice
        if (name.substringAfterLast('/').let { it.startsWith("Makefile") || it.endsWith(".mk") || it.endsWith(".go") }) return "\t"
        var before = 0
        val steps = HashMap<Int, Int>()
        var tabs = 0
        text.lineSequence().take(2_000).filter { it.isNotBlank() }.forEach { line ->
            if (line[0] == '\t') { tabs++; return@forEach }
            val wide = line.indexOfFirst { it != ' ' }
            if (wide > before && wide - before in 2..8) steps.merge(wide - before, 1, Int::plus)
            before = wide
        }
        val most = steps.maxByOrNull { it.value }
        return when {
            tabs > (most?.value ?: 0) -> "\t"
            most != null -> " ".repeat(most.key)
            else -> if (name.substringAfterLast('.').lowercase() in twos) "  " else "    "
        }
    }

    private val twos = setOf("yml", "yaml", "json", "js", "jsx", "ts", "tsx", "html", "css", "scss", "xml", "md", "rb", "dart", "vue", "svelte", "lua", "nix")

    /** Return keeps the indentation, one step deeper after an opening bracket, or after a colon in Python and YAML */
    fun returned(before: TextFieldValue, after: TextFieldValue, name: String): TextFieldValue {
        val at = after.selection.start
        if (!before.selection.collapsed || !after.selection.collapsed || at == 0 || after.text.length != before.text.length + 1) return after
        if (after.text[at - 1] != '\n' || before.selection.start != at - 1 || !after.text.regionMatches(at, before.text, at - 1, after.text.length - at)) return after
        val line = before.text.substring(before.text.lastIndexOf('\n', at - 2) + 1, at - 1)
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val last = line.trimEnd().lastOrNull() ?: ' '
        val deeper = last in "{([" || (last == ':' && name.substringAfterLast('.').lowercase() in setOf("py", "yml", "yaml"))
        val step = if (deeper) unit(before.text, name) else ""
        if (indent.isEmpty() && step.isEmpty()) return after
        val next = after.text.getOrNull(at)
        // {|} becomes three lines
        val closing = if (step.isNotEmpty() && next != null && last in "{([" && next == "})]"["{([".indexOf(last)]) "\n" + indent else ""
        val put = indent + step
        return TextFieldValue(after.text.substring(0, at) + put + closing + after.text.substring(at), TextRange(at + put.length))
    }

    fun type(value: TextFieldValue, sign: String): TextFieldValue =
        TextFieldValue(value.text.replaceRange(value.selection.min, value.selection.max, sign), TextRange(value.selection.min + sign.length))

    fun move(value: TextFieldValue, by: Int): TextFieldValue {
        val from = if (by < 0) value.selection.min else value.selection.max
        val to = if (!value.selection.collapsed) from else runCatching { value.text.offsetByCodePoints(from, by) }.getOrDefault(from)
        return value.copy(selection = TextRange(to), composition = null)
    }

    /** at the cursor, or every marked line */
    fun indent(value: TextFieldValue, name: String): TextFieldValue {
        val unit = unit(value.text, name)
        if (value.selection.collapsed) {
            if (unit == "\t") return type(value, unit)
            val column = value.selection.start - (value.text.lastIndexOf('\n', value.selection.start - 1) + 1)
            return type(value, " ".repeat(unit.length - column % unit.length))
        }
        return lines(value) { if (it.isBlank()) it else unit + it }
    }

    fun outdent(value: TextFieldValue, name: String): TextFieldValue {
        val wide = unit(value.text, name).length
        return lines(value) { line -> if (line.startsWith("\t")) line.drop(1) else line.drop(line.take(if (wide == 1) 4 else wide).takeWhile { it == ' ' }.length) }
    }

    /** null when the language has none for a line */
    fun commentSign(name: String): String? {
        val file = name.substringAfterLast('/').lowercase()
        return when (file.substringAfterLast('.')) {
            "kt", "kts", "java", "js", "jsx", "mjs", "ts", "tsx", "c", "h", "cpp", "cc", "hpp", "cs", "go", "rs", "swift", "dart", "scala", "php", "gradle", "groovy", "scss", "zig", "aidl", "proto" -> "//"
            "py", "rb", "sh", "bash", "zsh", "fish", "yml", "yaml", "toml", "pl", "r", "properties", "pro", "nix", "cmake", "dockerfile", "makefile", "mk", "gitignore", "conf", "env", "ex", "exs", "tf", "ps1" -> "#"
            "lua", "sql", "hs" -> "--"
            "ini", "el", "clj" -> ";"
            "tex" -> "%"
            else -> null
        }
    }

    /** takes the signs away when every line has one */
    fun comment(value: TextFieldValue, sign: String): TextFieldValue {
        val (from, to) = span(value)
        val marked = value.text.substring(from, to).split('\n').filter { it.isNotBlank() }
        if (marked.isEmpty()) return value
        if (marked.all { it.trimStart().startsWith(sign) }) return lines(value) { line ->
            val at = line.indexOf(sign)
            if (at < 0) line else line.removeRange(at, at + sign.length + if (line.getOrNull(at + sign.length) == ' ') 1 else 0)
        }
        val column = marked.minOf { line -> line.indexOfFirst { it != ' ' && it != '\t' } }
        return lines(value) { if (it.isBlank()) it else it.substring(0, column) + sign + " " + it.substring(column) }
    }

    private fun span(value: TextFieldValue): Pair<Int, Int> {
        val from = value.text.lastIndexOf('\n', value.selection.min - 1) + 1
        // a selection that ends at the start of a line doesn't mean that line
        val last = if (value.selection.max > value.selection.min && value.text[value.selection.max - 1] == '\n') value.selection.max - 1 else value.selection.max
        return from to value.text.indexOf('\n', last).let { if (it < 0) value.text.length else it }
    }

    private fun lines(value: TextFieldValue, change: (String) -> String): TextFieldValue {
        val (from, to) = span(value)
        val old = value.text.substring(from, to)
        val new = old.split('\n').joinToString("\n", transform = change)
        if (old == new) return value
        val text = value.text.replaceRange(from, to, new)
        if (!value.selection.collapsed) return TextFieldValue(text, TextRange(from, from + new.length))
        return TextFieldValue(text, TextRange((value.selection.start + new.length - old.length).coerceIn(from, from + new.length)))
    }

    private val common = listOf("{", "}", "(", ")", "[", "]", "=", "\"", "'", ":", ";", "/", "<", ">", "_", "-", "+", "*", "&", "|", "!", "?", "$", "#", "@", "%", "\\", "`", "~", "^")

    /** the signs of this kind of file first */
    fun signs(name: String): List<String> {
        val first = when (name.substringAfterLast('.').lowercase()) {
            "yml", "yaml" -> listOf(":", "-", "#", "\"", "'", "$", "{", "}", "|", ">")
            "html", "xml", "vue", "svelte", "svg" -> listOf("<", ">", "/", "=", "\"")
            "md", "markdown" -> listOf("#", "*", "`", "-", "[", "]", "(", ")", "!", ">", "|", "_")
            "json" -> listOf("\"", ":", "{", "}", "[", "]", ",")
            "py" -> listOf(":", "(", ")", "_", "=", "\"", "[", "]", "#")
            "sh", "bash", "zsh" -> listOf("$", "\"", "|", "-", "/", "{", "}", "&", ">")
            else -> emptyList()
        }
        return (first + common).distinct()
    }
}
