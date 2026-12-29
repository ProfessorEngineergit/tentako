package io.github.professorengineergit.tentako.features.issues

import kotlin.coroutines.cancellation.CancellationException
import io.github.professorengineergit.tentako.ui.problem
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.features.repos.shownLogin
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.R
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.MutableStateFlow
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Drafts
import io.github.professorengineergit.tentako.ui.Marked
import java.net.URLEncoder

object IssueActions {
    /** like GitHub's "Quote reply" */
    fun quoted(text: String): String = text.trim().lines().joinToString("\n") { if (it.isEmpty()) ">" else "> $it" } + "\n\n"

    /** the same quote again only leads back to the draft */
    fun withQuote(draft: String, quote: String): String {
        if (draft.isBlank()) return quote
        return if (quote.trim() in quotesIn(draft)) draft else draft.trimEnd() + "\n\n" + quote
    }

    private fun quotesIn(text: String): List<String> {
        val blocks = mutableListOf<MutableList<String>>()
        var inside = false
        for (line in text.lines()) {
            val quoted = line.startsWith(">")
            if (quoted && inside) blocks.last() += line else if (quoted) blocks += mutableListOf(line)
            inside = quoted
        }
        return blocks.map { it.joinToString("\n").trim() }
    }

    /** key of the draft that just got a quote, its thread opens the comment box */
    val quoted = MutableStateFlow<String?>(null)

    /** Only the selected part of it, if there is one. The comment box lives on the issue screen, so the text waits there as a draft. */
    fun quote(repository: String, number: Int, shown: String, written: String) {
        val text = quoted(Marked.partOf(shown).takeIf { it != shown } ?: written)
        val key = Drafts.comment(repository, number)
        AppGraph.drafts.put(key, withQuote(AppGraph.drafts.get(key), text))
        quoted.value = key
    }

    /** "@login " at the end, unless the draft already has it */
    fun withMention(draft: String, login: String): String {
        val mention = "@" + shownLogin(login)
        if (Regex("(?<![\\w/])" + Regex.escape(mention) + "(?![\\w-])", RegexOption.IGNORE_CASE).containsMatchIn(draft)) return draft
        return draft + (if (draft.isEmpty() || draft.last().isWhitespace()) "" else " ") + mention + " "
    }

    /** opens the comment box like a quote does */
    fun mention(repository: String, number: Int, login: String) {
        val key = Drafts.comment(repository, number)
        AppGraph.drafts.put(key, withMention(AppGraph.drafts.get(key), login))
        quoted.value = key
    }

    /** what a long press on somebody does in [thread], null where nobody may write */
    @Composable
    fun mentionIn(thread: Thread): ((String) -> Unit)? {
        if (AppGraph.session.guest || IssuesFeature.commentBlock(thread) != null) return null
        return { login -> mention(thread.repository, thread.number, login) }
    }

    /** goes to #[number], or says why not */
    suspend fun open(repository: String, number: Int, main: MainViewModel): Boolean {
        val there = try {
            IssuesStore.find(repository, number)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.problem(AppGraph.context).let { Snacks.show(Snack(it.text, listOfNotNull(it.arg))) }
            return false
        }
        if (there == null) Snacks.show(Snack(R.string.issues_no_number, listOf("#$number", repository))) else main.navigate(there)
        return there != null
    }

    /** reporting has no API */
    fun reportUrl(contentUrl: String, author: String): String =
        "${Hosts.web}/contact/report-content?content_url=" + URLEncoder.encode(contentUrl, "UTF-8") +
            "&report=" + URLEncoder.encode("$author (user)", "UTF-8")

    fun commentUrl(threadUrl: String, commentId: Long) = "$threadUrl#issuecomment-$commentId"
}
