package io.github.professorengineergit.tentako.features.issues

import kotlinx.coroutines.flow.MutableStateFlow
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Drafts
import io.github.professorengineergit.tentako.ui.Marked
import java.net.URLEncoder

object IssueActions {
    /** like GitHub's "Quote reply" */
    fun quoted(text: String): String = text.trim().lines().joinToString("\n") { if (it.isEmpty()) ">" else "> $it" } + "\n\n"

    /** key of the draft that just got a quote, its thread opens the comment box */
    val quoted = MutableStateFlow<String?>(null)

    /** Only the selected part of it, if there is one. The comment box lives on the issue screen, so the text waits there as a draft. */
    fun quote(repository: String, number: Int, shown: String, written: String) {
        val text = quoted(Marked.partOf(shown).takeIf { it != shown } ?: written)
        val key = Drafts.comment(repository, number)
        val draft = AppGraph.drafts.get(key)
        val joined = when {
            draft.isBlank() -> text
            draft.endsWith("\n\n") -> draft + text
            draft.endsWith("\n") -> draft + "\n" + text
            else -> draft + "\n\n" + text
        }
        AppGraph.drafts.put(key, joined)
        quoted.value = key
    }

    /** reporting has no API */
    fun reportUrl(contentUrl: String, author: String): String =
        "${Hosts.web}/contact/report-content?content_url=" + URLEncoder.encode(contentUrl, "UTF-8") +
            "&report=" + URLEncoder.encode("$author (user)", "UTF-8")

    fun commentUrl(threadUrl: String, commentId: Long) = "$threadUrl#issuecomment-$commentId"
}
