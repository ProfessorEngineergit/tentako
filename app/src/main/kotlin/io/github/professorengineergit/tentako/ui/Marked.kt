package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.text.selection.SelectionState

/** the text somebody has selected on a page, for "Quote reply" */
object Marked {
    private var source: String? = null
    private var state: SelectionState? = null

    internal fun set(markdown: String, selection: SelectionState) {
        source = markdown
        state = selection
    }

    internal fun gone(selection: SelectionState) {
        if (state === selection) { source = null; state = null }
    }

    /** what is selected in [markdown], or all of it */
    fun partOf(markdown: String): String {
        val selection = state?.takeIf { source == markdown } ?: return markdown
        val part = plain(selection.selectedTexts.map { it.text })
        val all = plain(selection.getSelectableTexts().map { it.text })
        selection.clear()
        return if (part.isEmpty() || part == all) markdown else part
    }

    /** paragraphs of their own, without the places of pictures */
    internal fun plain(texts: List<String>): String =
        texts.map { it.replace("\uFFFC", "").trim() }.filter { it.isNotEmpty() }.joinToString("\n\n")
}
