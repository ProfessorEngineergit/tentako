package io.github.professorengineergit.tentako.features.issues


/** one field of an issue form (YAML in `.github/ISSUE_TEMPLATE`) */
sealed interface FormElement {
    val id: String
    val label: String

    data class Markdown(override val id: String, val value: String) : FormElement {
        override val label: String get() = ""
    }
    data class Input(
        override val id: String, override val label: String, val description: String?, val placeholder: String?,
        val value: String, val required: Boolean,
    ) : FormElement
    data class Textarea(
        override val id: String, override val label: String, val description: String?, val placeholder: String?,
        val value: String, val render: String?, val required: Boolean,
    ) : FormElement
    data class Dropdown(
        override val id: String, override val label: String, val description: String?, val options: List<String>,
        val multiple: Boolean, val default: Int?, val required: Boolean,
    ) : FormElement
    data class Checkboxes(override val id: String, override val label: String, val description: String?, val options: List<CheckOption>) : FormElement
}

data class CheckOption(val label: String, val required: Boolean)

/** YAML form or Markdown template */
data class IssueTemplate(
    val file: String,
    val name: String,
    val about: String,
    val title: String,
    val labels: List<String>,
    val assignees: List<String>,
    val type: String?,
    /** empty for Markdown templates */
    val form: List<FormElement>,
    /** Markdown templates only */
    val body: String,
) {
    val isForm: Boolean get() = form.isNotEmpty()
}

data class ContactLink(val name: String, val url: String, val about: String)

data class TemplateConfig(val blankIssuesEnabled: Boolean = true, val contactLinks: List<ContactLink> = emptyList())

/** text for inputs/textareas, chosen index for dropdowns, ticked indexes for checkboxes */
data class FormValues(
    val text: Map<String, String> = emptyMap(),
    val chosen: Map<String, Set<Int>> = emptyMap(),
)

object IssueForms {
    const val NO_RESPONSE = "_No response_"

    fun isTemplateFile(name: String): Boolean {
        val lower = name.lowercase()
        if (lower == "config.yml" || lower == "config.yaml") return false
        return lower.endsWith(".yml") || lower.endsWith(".yaml") || lower.endsWith(".md")
    }

    fun parseTemplate(file: String, text: String): IssueTemplate? =
        if (file.lowercase().endsWith(".md")) parseMarkdown(file, text) else parseForm(file, text)

    fun parseForm(file: String, text: String): IssueTemplate? {
        val root = runCatching { Yaml.parse(text) }.getOrNull() as? Map<*, *> ?: return null
        val body = root.list("body").orEmpty()
        val seen = mutableSetOf<String>()
        val elements = body.mapIndexedNotNull { index, item -> element(index, item, seen) }
        if (elements.isEmpty()) return null
        return IssueTemplate(
            file = file,
            name = root.str("name") ?: file.substringBeforeLast('.'),
            about = root.str("description").orEmpty(),
            title = root.str("title").orEmpty(),
            labels = root.names("labels"),
            assignees = root.names("assignees"),
            type = root.str("type"),
            form = elements,
            body = "",
        )
    }

    private fun element(index: Int, item: Any?, seen: MutableSet<String>): FormElement? {
        val type = item.str("type") ?: return null
        val attributes = item.map("attributes")
        val label = attributes.str("label").orEmpty()
        // by label, so an answer follows its question when the order changes
        val id = item.str("id") ?: label.takeIf { it.isNotBlank() }?.let { "label:$it" }?.takeIf(seen::add) ?: "field$index"
        val description = attributes.str("description")
        val required = item.map("validations").bool("required")
        return when (type) {
            "markdown" -> FormElement.Markdown(id, attributes.str("value").orEmpty())
            "input" -> FormElement.Input(id, label, description, attributes.str("placeholder"), attributes.str("value").orEmpty(), required)
            "textarea" -> FormElement.Textarea(
                id, label, description, attributes.str("placeholder"), attributes.str("value").orEmpty(),
                attributes.str("render")?.takeIf { it.isNotBlank() }, required,
            )
            "dropdown" -> FormElement.Dropdown(
                id, label, description,
                attributes.list("options").orEmpty().mapNotNull { it?.toString() },
                attributes.bool("multiple"), attributes.str("default")?.toIntOrNull(), required,
            )
            "checkboxes" -> FormElement.Checkboxes(
                id, label, description,
                attributes.list("options").orEmpty().mapNotNull { option ->
                    when (option) {
                        is String -> CheckOption(option, false)
                        is Map<*, *> -> option.str("label")?.let { CheckOption(it, option.map("validations").bool("required") || option.bool("required")) }
                        else -> null
                    }
                },
            )
            else -> null
        }
    }

    /** optional front matter between `---` lines, then the body */
    fun parseMarkdown(file: String, text: String): IssueTemplate {
        val normal = text.replace("\r\n", "\n")
        var meta: Any? = null
        var body = normal
        if (normal.startsWith("---\n")) {
            val end = normal.indexOf("\n---", 4)
            if (end > 0) {
                meta = runCatching { Yaml.parse(normal.substring(4, end)) }.getOrNull()
                body = normal.substring(end + 4).removePrefix("\n")
            }
        }
        return IssueTemplate(
            file = file,
            name = meta.str("name") ?: file.substringBeforeLast('.'),
            about = meta.str("about").orEmpty(),
            title = meta.str("title").orEmpty(),
            labels = meta.names("labels"),
            assignees = meta.names("assignees"),
            type = meta.str("type"),
            form = emptyList(),
            body = body.trimStart('\n'),
        )
    }

    fun parseConfig(text: String): TemplateConfig {
        val root = runCatching { Yaml.parse(text) }.getOrNull()
        return TemplateConfig(
            blankIssuesEnabled = root.bool("blank_issues_enabled", default = true),
            contactLinks = root.list("contact_links").orEmpty().mapNotNull { link ->
                val name = link.str("name") ?: return@mapNotNull null
                val url = link.str("url") ?: return@mapNotNull null
                ContactLink(name, url, link.str("about").orEmpty())
            },
        )
    }

    fun initialValues(form: List<FormElement>): FormValues = FormValues(
        text = form.mapNotNull {
            when (it) {
                is FormElement.Input -> it.id to it.value
                is FormElement.Textarea -> it.id to it.value
                else -> null
            }
        }.toMap(),
        chosen = form.mapNotNull { e ->
            (e as? FormElement.Dropdown)?.default?.takeIf { it in e.options.indices }?.let { e.id to setOf(it) }
        }.toMap(),
    )

    /** options a link picks by name, `?os=Android` */
    fun chosenBy(form: List<FormElement>, params: Map<String, String>): Map<String, Set<Int>> = form.filterIsInstance<FormElement.Dropdown>().mapNotNull { e ->
        val wanted = params[e.id]?.split(',')?.map { it.trim() } ?: return@mapNotNull null
        val picked = e.options.indices.filter { i -> wanted.any { it.equals(e.options[i], ignoreCase = true) } }
        (e.id to picked.take(if (e.multiple) picked.size else 1).toSet()).takeIf { picked.isNotEmpty() }
    }.toMap()

    /** labels of the chosen options, see [places] */
    fun names(form: List<FormElement>, chosen: Map<String, Set<Int>>): Map<String, List<String>> = form.mapNotNull { e ->
        (e.id to chosen[e.id].orEmpty().sorted().mapNotNull { e.optionNames().getOrNull(it) }).takeIf { it.second.isNotEmpty() }
    }.toMap()

    /** where options with these labels are now. Fields that lost all of theirs are left out */
    fun places(form: List<FormElement>, names: Map<String, List<String>>): Map<String, Set<Int>> = form.mapNotNull { e ->
        val wanted = names[e.id] ?: return@mapNotNull null
        val found = e.optionNames().withIndex().filter { it.value in wanted }.map { it.index }
        val fits = if (e is FormElement.Dropdown && !e.multiple) found.take(1) else found
        (e.id to fits.toSet()).takeIf { fits.isNotEmpty() }
    }.toMap()

    private fun FormElement.optionNames(): List<String> = when (this) {
        is FormElement.Dropdown -> options
        is FormElement.Checkboxes -> options.map { it.label }
        else -> emptyList()
    }

    /** in form order */
    fun missing(form: List<FormElement>, values: FormValues): List<String> = form.mapNotNull { e ->
        when (e) {
            is FormElement.Input -> e.label.takeIf { e.required && values.text[e.id].isNullOrBlank() }
            is FormElement.Textarea -> e.label.takeIf { e.required && values.text[e.id].isNullOrBlank() }
            is FormElement.Dropdown -> e.label.takeIf { e.required && values.chosen[e.id].isNullOrEmpty() }
            is FormElement.Checkboxes -> {
                val ticked = values.chosen[e.id].orEmpty()
                e.label.takeIf { e.options.withIndex().any { (i, o) -> o.required && i !in ticked } }
            }
            is FormElement.Markdown -> null
        }
    }

    /** same format GitHub uses for a submitted form */
    fun buildBody(form: List<FormElement>, values: FormValues): String = form.mapNotNull { e ->
        val answer = when (e) {
            is FormElement.Markdown -> return@mapNotNull null
            is FormElement.Input -> values.text[e.id]?.trim().orEmpty().ifEmpty { NO_RESPONSE }
            is FormElement.Textarea -> {
                val text = values.text[e.id]?.trimEnd().orEmpty()
                when {
                    text.isBlank() -> NO_RESPONSE
                    e.render != null -> "```${e.render}\n$text\n```"
                    else -> text.trim('\n')
                }
            }
            is FormElement.Dropdown -> values.chosen[e.id].orEmpty().sorted()
                .mapNotNull { e.options.getOrNull(it) }.joinToString(", ").ifEmpty { NO_RESPONSE }
            is FormElement.Checkboxes -> {
                val ticked = values.chosen[e.id].orEmpty()
                e.options.withIndex().joinToString("\n") { (i, o) -> "- [${if (i in ticked) "X" else " "}] ${o.label}" }
            }
        }
        "### ${e.label}\n\n$answer"
    }.joinToString("\n\n")
}
