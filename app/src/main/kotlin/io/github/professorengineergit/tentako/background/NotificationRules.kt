package io.github.professorengineergit.tentako.background

import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.Importance
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.SubjectKind
import io.github.professorengineergit.tentako.data.Outbox

// one channel each so people can tune them in system settings
enum class ReasonGroup { REVIEWS, MENTIONS, ASSIGNED, CHECKS, YOURS, WATCHING }

// no Android deps, testable
object NotificationRules {
    // more would just bury the phone, rest is in the inbox
    const val MAX_PER_CHECK = 20

    // comment bodies fetched for this many newest threads
    const val MAX_PREVIEWS = 8

    fun canReply(item: Notification): Boolean =
        item.number != null && (item.kind == SubjectKind.ISSUE || item.kind == SubjectKind.PULL_REQUEST)

    data class Decision(
        /** newest first */
        val post: List<Notification>,
        /** thread id -> notified updatedAt, persist for next check */
        val notified: Map<String, Long>,
        /** no longer unread, notifications can go */
        val gone: Set<String>,
    )

    /** first check only records, otherwise enabling background checks floods with old threads */
    fun decide(
        items: List<Notification>,
        notified: Map<String, Long>,
        reasons: Set<Reason>,
        firstCheck: Boolean,
        skip: (Notification) -> Boolean = { false },
        wanted: (Notification) -> Boolean = { it.reason in reasons },
    ): Decision {
        val unread = items.filter { it.unread }
        val ids = unread.mapTo(HashSet()) { it.id }
        val fresh = unread.filter { item -> notified[item.id].let { it == null || item.updatedAt > it } }
        val post = if (firstCheck) {
            emptyList()
        } else {
            fresh.filter { wanted(it) && !skip(it) }.sortedByDescending { it.updatedAt }.take(MAX_PER_CHECK)
        }
        // filtered-out threads count as handled too, so changing reasons later doesn't resurface old stuff
        val next = notified.filterKeys { it in ids } + fresh.associate { it.id to it.updatedAt }
        return Decision(post, next, notified.keys - ids)
    }

    /** 0-23, may wrap midnight (22..7); from == until = off */
    fun isQuiet(hour: Int, from: Int, until: Int): Boolean = when {
        from == until -> false
        from < until -> hour in from until until
        else -> hour >= from || hour < until
    }

    /** read or done here and still on its way to GitHub. What came in later is news, and a mark GitHub refused settles nothing */
    fun handled(item: Notification, pending: List<Outbox.Pending>): Boolean = pending.any {
        it.threadId == item.id && (it.kind == Outbox.Kind.DONE || it.kind == Outbox.Kind.READ) && it.error == null && item.updatedAt <= it.createdAt
    }

    // subscribed + own repo = new issues/prs there
    fun wanted(item: Notification, reasons: Set<Reason>, login: String?, ownRepos: Boolean, quietBots: Boolean): Boolean {
        val bot = Importance.isBot(item)
        if (bot && quietBots) return false
        if (item.reason in reasons) return true
        return ownRepos && !bot && item.reason == Reason.SUBSCRIBED && Importance.ownRepo(item, login)
    }

    fun group(item: Notification, login: String?): ReasonGroup =
        if (item.reason == Reason.SUBSCRIBED && Importance.ownRepo(item, login)) ReasonGroup.YOURS else group(item.reason)

    fun group(reason: Reason): ReasonGroup = when (reason) {
        Reason.REVIEW_REQUESTED -> ReasonGroup.REVIEWS
        Reason.MENTION -> ReasonGroup.MENTIONS
        Reason.ASSIGN -> ReasonGroup.ASSIGNED
        Reason.CI -> ReasonGroup.CHECKS
        Reason.AUTHOR, Reason.COMMENT -> ReasonGroup.YOURS
        Reason.SUBSCRIBED, Reason.OTHER -> ReasonGroup.WATCHING
    }

    /** [web]: where the item's account lives, not necessarily the active one */
    fun link(item: Notification, web: String = Hosts.web): String =
        if (item.number != null && canReply(item)) link(web, item.repository, item.number!!, item.kind == SubjectKind.PULL_REQUEST) + item.commentId?.let { "#issuecomment-$it" }.orEmpty()
        // built with the active account's address
        else item.webUrl.indexOf("/${item.repository}").let { at -> if (at < 0) item.webUrl else web + item.webUrl.substring(at) }

    fun link(web: String, repository: String, number: Int, pull: Boolean): String = "$web/$repository/${if (pull) "pull" else "issues"}/$number"

    fun tooSoon(now: Long, lastCheck: Long, pollIntervalSeconds: Int): Boolean =
        lastCheck > 0 && now - lastCheck in 0 until pollIntervalSeconds * 1000L
}
