package io.github.professorengineergit.tentako.widget

import io.github.professorengineergit.tentako.core.GitHubLinks
import java.net.URLEncoder
import java.time.LocalDate

/** [Url]: github.com link, routed natively or to the web. [Section]: no link of its own, passed as an extra. */
sealed interface WidgetTarget {
    data class Url(val url: String) : WidgetTarget
    data class Section(val name: String) : WidgetTarget

    companion object {
        val Inbox = Section(WidgetLinks.INBOX)
        val App = Section(WidgetLinks.HOME)
    }
}

object WidgetLinks {
    /** read by MainActivity: inbox, work, search, explore, you */
    const val EXTRA_SECTION = "io.github.professorengineergit.tentako.extra.SECTION"
    const val INBOX = "inbox"
    const val WORK = "work"
    const val SEARCH = "search"
    const val EXPLORE = "explore"
    const val YOU = "you"
    const val HOME = "home"

    fun profile(login: String): WidgetTarget = if (GitHubLinks.isLogin(login)) WidgetTarget.Url("https://github.com/$login") else WidgetTarget.App

    /** like clicking a range on GitHub's graph */
    fun contributions(login: String, from: LocalDate, to: LocalDate): WidgetTarget =
        if (GitHubLinks.isLogin(login)) WidgetTarget.Url("https://github.com/$login?tab=overview&from=$from&to=$to")
        else WidgetTarget.App

    fun actions(repository: String): WidgetTarget =
        if (GitHubLinks.isRepository(repository)) WidgetTarget.Url("https://github.com/$repository/actions") else WidgetTarget.App

    /** GitHub's search page, which the app routes natively anyway */
    fun search(type: SearchType, query: String): WidgetTarget {
        if (query.isBlank()) return WidgetTarget.Section(SEARCH)
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val kind = if (type == SearchType.REPOSITORIES) "repositories" else "issues"
        return WidgetTarget.Url("https://github.com/search?q=$q&type=$kind")
    }

    fun pulls(scope: PullsScope): WidgetTarget = search(SearchType.ISSUES, WidgetApi.pullsQuery(scope))

    fun quick(action: QuickAction, issueRepo: String, login: String?): WidgetTarget = when (action) {
        QuickAction.NEW_ISSUE ->
            if (GitHubLinks.isRepository(issueRepo)) WidgetTarget.Url("https://github.com/$issueRepo/issues/new")
            else WidgetTarget.Section(WORK)
        QuickAction.NEW_REPO -> WidgetTarget.Url("https://github.com/new")
        QuickAction.SEARCH -> WidgetTarget.Section(SEARCH)
        QuickAction.INBOX -> WidgetTarget.Inbox
        QuickAction.PULLS -> WidgetTarget.Section(WORK)
        QuickAction.EXPLORE -> WidgetTarget.Section(EXPLORE)
        QuickAction.PROFILE -> login?.let(::profile) ?: WidgetTarget.Section(YOU)
        QuickAction.REFRESH -> WidgetTarget.App
    }
}
