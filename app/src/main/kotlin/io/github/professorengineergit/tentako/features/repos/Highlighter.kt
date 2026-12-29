package io.github.professorengineergit.tentako.features.repos

enum class TokenType { KEYWORD, TYPE, STRING, NUMBER, COMMENT, META, TAG, ATTRIBUTE, PROPERTY }

/** [end] exclusive */
data class Token(val start: Int, val end: Int, val type: TokenType)

/** regex-ish, no real parsing: fast, no deps, right for nearly all real code. Unknown languages stay plain */
class Language(
    val name: String,
    val keywords: Set<String> = emptySet(),
    val lineComments: List<String> = emptyList(),
    val blockComment: Pair<String, String>? = null,
    /** Longest first, e.g. `"""` before `"`. */
    val strings: List<String> = listOf("\"", "'"),
    /** `@Annotation`, `#include`, `#[derive]`. */
    val metaPrefix: Char? = null,
    val markup: Boolean = false,
    val properties: Boolean = false,
    val capitalizedTypes: Boolean = true,
)

object Highlighter {
    private val cLike = setOf(
        "if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue", "return", "goto",
        "true", "false", "null", "new", "this", "class", "struct", "enum", "const", "static", "void", "public",
        "private", "protected", "try", "catch", "finally", "throw", "import", "package", "extends", "implements",
        "interface", "abstract", "final", "int", "long", "short", "byte", "char", "float", "double", "boolean",
        "unsigned", "signed", "typedef", "sizeof", "volatile", "extern", "inline", "auto", "namespace", "using",
        "template", "typename", "virtual", "override", "delete", "nullptr", "super", "instanceof", "throws",
        "synchronized", "transient", "native", "var", "let", "function", "async", "await", "yield", "export",
        "from", "of", "in", "typeof", "undefined", "type", "readonly", "declare", "as", "is", "keyof", "never",
        "unknown", "any", "string", "number", "bigint", "symbol", "get", "set", "constructor", "debugger", "with",
    )
    private val kotlin = setOf(
        "package", "import", "class", "interface", "object", "fun", "val", "var", "if", "else", "when", "for",
        "while", "do", "return", "break", "continue", "throw", "try", "catch", "finally", "true", "false", "null",
        "this", "super", "is", "in", "as", "typealias", "data", "sealed", "enum", "annotation", "companion",
        "private", "public", "protected", "internal", "open", "abstract", "override", "final", "lateinit", "const",
        "inline", "noinline", "crossinline", "reified", "suspend", "operator", "infix", "tailrec", "external",
        "vararg", "out", "by", "get", "set", "init", "constructor", "where", "value", "expect", "actual", "it",
    )
    private val swift = setOf(
        "import", "class", "struct", "enum", "protocol", "extension", "func", "var", "let", "if", "else", "guard",
        "switch", "case", "default", "for", "while", "repeat", "return", "break", "continue", "throw", "throws",
        "rethrows", "try", "catch", "do", "true", "false", "nil", "self", "Self", "super", "init", "deinit",
        "public", "private", "fileprivate", "internal", "open", "static", "final", "override", "mutating", "lazy",
        "weak", "unowned", "inout", "in", "as", "is", "where", "some", "any", "async", "await", "actor", "defer",
    )
    private val go = setOf(
        "break", "case", "chan", "const", "continue", "default", "defer", "else", "fallthrough", "for", "func",
        "go", "goto", "if", "import", "interface", "map", "package", "range", "return", "select", "struct",
        "switch", "type", "var", "true", "false", "nil", "iota", "string", "int", "int64", "int32", "uint",
        "byte", "rune", "bool", "error", "float64", "float32", "any", "make", "new", "len", "cap", "append",
    )
    private val rust = setOf(
        "as", "async", "await", "break", "const", "continue", "crate", "dyn", "else", "enum", "extern", "false",
        "fn", "for", "if", "impl", "in", "let", "loop", "match", "mod", "move", "mut", "pub", "ref", "return",
        "self", "Self", "static", "struct", "super", "trait", "true", "type", "unsafe", "use", "where", "while",
        "i8", "i16", "i32", "i64", "i128", "isize", "u8", "u16", "u32", "u64", "u128", "usize", "f32", "f64",
        "bool", "char", "str", "Some", "None", "Ok", "Err",
    )
    private val python = setOf(
        "False", "None", "True", "and", "as", "assert", "async", "await", "break", "class", "continue", "def",
        "del", "elif", "else", "except", "finally", "for", "from", "global", "if", "import", "in", "is",
        "lambda", "nonlocal", "not", "or", "pass", "raise", "return", "try", "while", "with", "yield", "self",
        "match", "case", "print", "len", "range", "int", "str", "dict", "list", "set", "tuple", "bool", "float",
    )
    private val ruby = setOf(
        "alias", "and", "begin", "break", "case", "class", "def", "defined?", "do", "else", "elsif", "end",
        "ensure", "false", "for", "if", "in", "module", "next", "nil", "not", "or", "redo", "rescue", "retry",
        "return", "self", "super", "then", "true", "undef", "unless", "until", "when", "while", "yield",
        "require", "attr_accessor", "attr_reader", "puts", "private", "protected", "public",
    )
    private val shell = setOf(
        "if", "then", "else", "elif", "fi", "case", "esac", "for", "while", "until", "do", "done", "in",
        "function", "return", "exit", "export", "local", "readonly", "set", "unset", "echo", "cd", "source",
        "true", "false", "shift", "test", "read", "printf", "eval", "exec", "trap",
    )
    private val sql = setOf(
        "select", "from", "where", "and", "or", "not", "insert", "into", "values", "update", "set", "delete",
        "create", "table", "drop", "alter", "add", "index", "primary", "key", "foreign", "references", "join",
        "left", "right", "inner", "outer", "on", "as", "group", "by", "order", "having", "limit", "offset",
        "distinct", "union", "all", "null", "is", "in", "like", "between", "case", "when", "then", "else", "end",
        "exists", "default", "integer", "text", "varchar", "boolean", "true", "false", "with", "returning",
    )
    private val php = cLike + setOf("echo", "elseif", "endif", "foreach", "endforeach", "fn", "match", "array", "require", "include", "use", "trait")
    private val dart = cLike + setOf("late", "required", "dynamic", "mixin", "factory", "covariant", "show", "hide", "part", "library", "on", "sealed", "base", "when")
    private val csharp = cLike + setOf("bool", "decimal", "object", "string", "ref", "out", "params", "partial", "record", "sealed", "event", "delegate", "foreach", "lock", "checked", "unchecked", "fixed", "internal", "get", "set", "init", "where", "select")
    private val lua = setOf("and", "break", "do", "else", "elseif", "end", "false", "for", "function", "goto", "if", "in", "local", "nil", "not", "or", "repeat", "return", "then", "true", "until", "while")
    private val css = setOf("important", "inherit", "initial", "unset", "none", "auto", "media", "import", "keyframes", "from", "to")

    private val MARKDOWN = Language("markdown")
    private val C = Language("c-like", cLike, listOf("//"), "/*" to "*/", listOf("\"", "'", "`"), metaPrefix = '@')
    private val languages: Map<String, Language> = buildMap {
        val kt = Language("kotlin", kotlin, listOf("//"), "/*" to "*/", listOf("\"\"\"", "\"", "'"), metaPrefix = '@')
        listOf("kt", "kts", "gradle").forEach { put(it, kt) }
        listOf("java", "groovy", "scala", "js", "mjs", "cjs", "jsx", "ts", "tsx", "c", "h", "cpp", "cc", "cxx", "hpp", "hh", "m", "mm").forEach { put(it, C) }
        put("cs", Language("csharp", csharp, listOf("//"), "/*" to "*/", listOf("\"", "'"), metaPrefix = '#'))
        put("swift", Language("swift", swift, listOf("//"), "/*" to "*/", listOf("\"\"\"", "\""), metaPrefix = '@'))
        put("go", Language("go", go, listOf("//"), "/*" to "*/", listOf("\"", "'", "`"), capitalizedTypes = false))
        put("rs", Language("rust", rust, listOf("//"), "/*" to "*/", listOf("\""), metaPrefix = '#'))
        put("dart", Language("dart", dart, listOf("//"), "/*" to "*/", listOf("'''", "\"\"\"", "\"", "'"), metaPrefix = '@'))
        put("php", Language("php", php, listOf("//", "#"), "/*" to "*/", listOf("\"", "'")))
        val py = Language("python", python, listOf("#"), null, listOf("\"\"\"", "'''", "\"", "'"), metaPrefix = '@')
        put("py", py); put("pyi", py)
        put("rb", Language("ruby", ruby, listOf("#"), "=begin" to "=end", listOf("\"", "'")))
        val sh = Language("shell", shell, listOf("#"), null, listOf("\"", "'"), capitalizedTypes = false)
        listOf("sh", "bash", "zsh", "fish", "env", "properties", "ini", "cfg", "conf", "dockerignore", "gitignore", "gitattributes").forEach { put(it, sh) }
        put("sql", Language("sql", sql, listOf("--"), "/*" to "*/", listOf("'", "\""), capitalizedTypes = false))
        put("lua", Language("lua", lua, listOf("--"), "--[[" to "]]", listOf("\"", "'"), capitalizedTypes = false))
        val yaml = Language("yaml", setOf("true", "false", "null", "yes", "no", "on", "off"), listOf("#"), null, listOf("\"", "'"), properties = true, capitalizedTypes = false)
        put("yml", yaml); put("yaml", yaml)
        val json = Language("json", setOf("true", "false", "null"), emptyList(), null, listOf("\""), properties = true, capitalizedTypes = false)
        put("json", json); put("geojson", json); put("webmanifest", json)
        put("jsonc", Language("json", setOf("true", "false", "null"), listOf("//"), "/*" to "*/", listOf("\""), properties = true, capitalizedTypes = false))
        put("toml", Language("toml", setOf("true", "false"), listOf("#"), null, listOf("\"\"\"", "\"", "'"), properties = true, capitalizedTypes = false))
        val css = Language("css", css, emptyList(), "/*" to "*/", listOf("\"", "'"), metaPrefix = '@', capitalizedTypes = false)
        listOf("css", "scss", "less").forEach { put(it, css) }
        val markup = Language("markup", markup = true)
        listOf("xml", "html", "htm", "svg", "xhtml", "plist", "vue", "xaml", "csproj").forEach { put(it, markup) }
        listOf("md", "markdown", "mdown").forEach { put(it, MARKDOWN) }
    }
    private val byName = mapOf(
        "dockerfile" to Language("docker", setOf("FROM", "RUN", "CMD", "COPY", "ADD", "ENV", "ARG", "WORKDIR", "EXPOSE", "ENTRYPOINT", "USER", "VOLUME", "LABEL", "AS"), listOf("#"), null, listOf("\"", "'"), capitalizedTypes = false),
        "makefile" to languages.getValue("sh"),
        "gemfile" to languages.getValue("rb"),
        "rakefile" to languages.getValue("rb"),
    )

    /** null = plain text */
    fun languageFor(fileName: String): Language? {
        val name = fileName.substringAfterLast('/').lowercase()
        byName[name]?.let { return it }
        if (name.startsWith("dockerfile")) return byName["dockerfile"]
        val ext = name.substringAfterLast('.', "")
        if (ext.isEmpty()) return if (name.startsWith(".")) languages[name.drop(1)] else null
        return languages[ext]
    }

    fun tokenize(text: String, language: Language): List<Token> =
        if (language === MARKDOWN) markdown(text) else if (language.markup) markup(text) else code(text, language)

    private val listMark = Regex("""^\s*(?:>\s?)*\s*([-*+]|\d{1,9}[.)])(?=\s)(\s+\[[ xX]])?""")
    private val inline = Regex("""(`+)(?!`).+?(?<!`)\1(?!`)|<!--.*?-->|</?[a-zA-Z][^<>]*>|!?\[[^\[\]]*]\([^()\s]*(?:\s+"[^"]*")?\)|https?://[^\s<>()]+|\*\*(?=\S).+?(?<=\S)\*\*""")

    private fun markdown(text: String): List<Token> {
        val out = ArrayList<Token>()
        var at = 0
        var fence: String? = null
        var inside = 0
        var language: Language? = null
        for (line in text.split('\n')) {
            val end = at + line.length
            val mark = line.trimStart().let { t -> t.takeWhile { it == '`' || it == '~' }.takeIf { it.length >= 3 } }
            val open = fence
            when {
                open != null -> if (mark != null && mark.startsWith(open) && line.trim() == mark) {
                    language?.takeIf { it !== MARKDOWN }?.let { l -> tokenize(text.substring(inside, at), l).forEach { out += Token(it.start + inside, it.end + inside, it.type) } }
                    out += Token(at, end, TokenType.META)
                    fence = null
                }
                mark != null -> {
                    fence = mark
                    inside = end + 1
                    language = languageFor("x." + line.trim().drop(mark.length).trim().substringBefore(' ').let { names[it.lowercase()] ?: it })
                    out += Token(at, end, TokenType.META)
                }
                line.startsWith("#") && line.trimStart('#').let { it.startsWith(" ") && line.length - it.length <= 6 } -> out += Token(at, end, TokenType.KEYWORD)
                line.trimStart().startsWith(">") && listMark.find(line) == null -> out += Token(at, end, TokenType.COMMENT)
                else -> {
                    val lead = listMark.find(line)?.range?.last?.plus(1) ?: 0
                    if (lead > 0) out += Token(at, at + lead, TokenType.NUMBER)
                    inline.findAll(line, lead).forEach { m ->
                        val type = when (m.value[0]) { '`' -> TokenType.STRING; '<' -> if (m.value.startsWith("<!--")) TokenType.COMMENT else TokenType.TAG; '*' -> TokenType.TYPE; else -> TokenType.PROPERTY }
                        out += Token(at + m.range.first, at + m.range.last + 1, type)
                    }
                }
            }
            at = end + 1
        }
        return out
    }

    /** what people write behind ``` */
    private val names = mapOf("kotlin" to "kt", "python" to "py", "javascript" to "js", "typescript" to "ts", "ruby" to "rb", "rust" to "rs", "shell" to "sh", "console" to "sh", "csharp" to "cs", "c++" to "cpp")

    private fun code(text: String, lang: Language): List<Token> {
        val out = ArrayList<Token>()
        var i = 0
        val n = text.length
        val strings = lang.strings.sortedByDescending { it.length }
        while (i < n) {
            val c = text[i]
            val block = lang.blockComment
            if (block != null && text.startsWith(block.first, i)) {
                val end = text.indexOf(block.second, i + block.first.length).let { if (it < 0) n else it + block.second.length }
                out += Token(i, end, TokenType.COMMENT)
                i = end
                continue
            }
            if (lang.lineComments.any { text.startsWith(it, i) }) {
                val end = text.indexOf('\n', i).let { if (it < 0) n else it }
                out += Token(i, end, TokenType.COMMENT)
                i = end
                continue
            }
            val quote = strings.firstOrNull { text.startsWith(it, i) }
            if (quote != null) {
                val end = stringEnd(text, i, quote)
                val isKey = lang.properties && nextNonSpace(text, end) == ':'
                out += Token(i, end, if (isKey) TokenType.PROPERTY else TokenType.STRING)
                i = end
                continue
            }
            if (c.isDigit() && (i == 0 || !isIdent(text[i - 1]))) {
                var j = i + 1
                while (j < n && (text[j].isLetterOrDigit() || text[j] == '_' || (text[j] == '.' && j + 1 < n && text[j + 1].isDigit()))) j++
                out += Token(i, j, TokenType.NUMBER)
                i = j
                continue
            }
            if (lang.metaPrefix != null && c == lang.metaPrefix && i + 1 < n && (isIdentStart(text[i + 1]) || text[i + 1] == '[')) {
                var j = i + 1
                if (text[j] == '[') {
                    j = text.indexOf(']', j).let { if (it < 0 || text.substring(i, it).contains('\n')) i + 1 else it + 1 }
                } else {
                    while (j < n && (isIdent(text[j]) || text[j] == '.')) j++
                }
                out += Token(i, j, TokenType.META)
                i = j
                continue
            }
            if (isIdentStart(c)) {
                var j = i + 1
                while (j < n && isIdent(text[j])) j++
                val word = text.substring(i, j)
                val type = when {
                    word in lang.keywords || (lang.name == "sql" && word.lowercase() in lang.keywords) -> TokenType.KEYWORD
                    lang.properties && lang.name == "yaml" && isYamlKey(text, i, j) -> TokenType.PROPERTY
                    lang.properties && lang.name == "toml" && isLineStart(text, i) && nextNonSpace(text, j) == '=' -> TokenType.PROPERTY
                    lang.capitalizedTypes && word[0].isUpperCase() && word.any { it.isLowerCase() } -> TokenType.TYPE
                    else -> null
                }
                if (type != null) out += Token(i, j, type)
                i = j
                continue
            }
            i++
        }
        return out
    }

    private fun markup(text: String): List<Token> {
        val out = ArrayList<Token>()
        var i = 0
        val n = text.length
        while (i < n) {
            when {
                text.startsWith("<!--", i) -> {
                    val end = text.indexOf("-->", i + 4).let { if (it < 0) n else it + 3 }
                    out += Token(i, end, TokenType.COMMENT)
                    i = end
                }
                text[i] == '<' && i + 1 < n && (text[i + 1].isLetter() || text[i + 1] == '/' || text[i + 1] == '?' || text[i + 1] == '!') -> {
                    var j = i + 1
                    while (j < n && text[j] in "/?!") j++
                    val nameStart = j
                    while (j < n && (isIdent(text[j]) || text[j] in ":-.")) j++
                    out += Token(nameStart, j, TokenType.TAG)
                    // attributes until the tag closes
                    while (j < n && text[j] != '>') {
                        val c = text[j]
                        when {
                            c == '"' || c == '\'' -> {
                                val end = text.indexOf(c, j + 1).let { if (it < 0) n else it + 1 }
                                out += Token(j, end, TokenType.STRING)
                                j = end
                            }
                            isIdentStart(c) -> {
                                val start = j
                                while (j < n && (isIdent(text[j]) || text[j] in ":-.")) j++
                                out += Token(start, j, TokenType.ATTRIBUTE)
                            }
                            else -> j++
                        }
                    }
                    i = j + 1
                }
                else -> i++
            }
        }
        return out
    }

    private fun stringEnd(text: String, start: Int, quote: String): Int {
        var j = start + quote.length
        val multiLine = quote.length == 3 || quote == "`"
        while (j < text.length) {
            if (text[j] == '\\') {
                j += 2
                continue
            }
            if (text.startsWith(quote, j)) return j + quote.length
            if (!multiLine && text[j] == '\n') return j
            j++
        }
        return text.length
    }

    private fun isYamlKey(text: String, start: Int, end: Int): Boolean {
        if (text.getOrNull(end) != ':') return false
        var k = start - 1
        while (k >= 0 && (text[k] == ' ' || text[k] == '-' || text[k] == '\t')) k--
        return k < 0 || text[k] == '\n'
    }

    private fun isLineStart(text: String, start: Int): Boolean {
        var k = start - 1
        while (k >= 0 && (text[k] == ' ' || text[k] == '\t')) k--
        return k < 0 || text[k] == '\n'
    }

    private fun nextNonSpace(text: String, from: Int): Char? {
        var k = from
        while (k < text.length && (text[k] == ' ' || text[k] == '\t')) k++
        return text.getOrNull(k)
    }

    private fun isIdentStart(c: Char) = c.isLetter() || c == '_' || c == '$'
    private fun isIdent(c: Char) = c.isLetterOrDigit() || c == '_' || c == '$'
}
