package io.github.professorengineergit.tentako.features.repos

/** what GitHub shows as tabs next to the README, in its order */
enum class PaperKind(internal val file: Regex) {
    CONDUCT(Regex("code[-_]of[-_]conduct(\\.\\w+)?", RegexOption.IGNORE_CASE)),
    CONTRIBUTING(Regex("contributing(\\.\\w+)?", RegexOption.IGNORE_CASE)),
    LICENSE(Regex("(un)?licen[sc]e([-_.][\\w.-]+)?|copying([-_.][\\w.-]+)?", RegexOption.IGNORE_CASE)),
    SECURITY(Regex("security(\\.\\w+)?", RegexOption.IGNORE_CASE)),
}

data class Paper(val kind: PaperKind, val path: String)

object RepoPapers {
    /** where GitHub looks, the first one wins */
    val folders = listOf(".github", "", "docs")

    /** a license counts in the root only, there can be several */
    fun find(files: List<String>): List<Paper> = PaperKind.entries.flatMap { kind ->
        fun within(folder: String) = files.filter { it.substringBeforeLast('/', "") == folder && kind.file.matches(it.substringAfterLast('/')) }.sorted()
        if (kind == PaperKind.LICENSE) within("").map { Paper(kind, it) }
        else folders.firstNotNullOfOrNull { folder -> within(folder).minByOrNull { !isMarkdown(it) } }?.let { listOf(Paper(kind, it)) }.orEmpty()
    }

    fun isMarkdown(path: String): Boolean = path.substringAfterLast('.', "").lowercase() in setOf("md", "markdown", "mdown")

    /** plain text is broken at 70 to 80 characters, on a phone that is one and a half lines */
    fun paragraphs(text: String): List<String> = text.replace("\r\n", "\n").split(Regex("\n[ \\t\\f]*\n")).mapNotNull { block ->
        val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
        lines.foldIndexed(StringBuilder()) { i, all, line ->
            if (i > 0) all.append(if (lines[i - 1].length < SHORT) '\n' else ' ')
            all.append(line)
        }.toString().takeIf { it.isNotEmpty() }
    }

    /** a line that ends sooner was meant to end there */
    private const val SHORT = 50
}
