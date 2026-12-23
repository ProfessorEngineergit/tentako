package io.github.professorengineergit.tentako.features.issues

import androidx.annotation.StringRes
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Drafts
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import java.net.URLEncoder

object IssueActions {
    /** like GitHub's "Quote reply" */
    fun quoted(text: String): String = text.trim().lines().joinToString("\n") { if (it.isEmpty()) ">" else "> $it" } + "\n\n"

    /** The comment box lives on the issue screen, so the text waits there as a draft (with a message). */
    fun addToDraft(repository: String, number: Int, text: String, @StringRes message: Int) {
        val key = Drafts.comment(repository, number)
        val draft = AppGraph.drafts.get(key)
        val joined = when {
            draft.isBlank() -> text
            draft.endsWith("\n\n") -> draft + text
            draft.endsWith("\n") -> draft + "\n" + text
            else -> draft + "\n\n" + text
        }
        AppGraph.drafts.put(key, joined)
        Snacks.show(Snack(message))
    }

    fun quote(repository: String, number: Int, body: String) =
        addToDraft(repository, number, quoted(body), R.string.issues_snack_quoted)

    /** reporting has no API */
    fun reportUrl(contentUrl: String, author: String): String =
        "${Hosts.web}/contact/report-content?content_url=" + URLEncoder.encode(contentUrl, "UTF-8") +
            "&report=" + URLEncoder.encode("$author (user)", "UTF-8")

    fun commentUrl(threadUrl: String, commentId: Long) = "$threadUrl#issuecomment-$commentId"
}
