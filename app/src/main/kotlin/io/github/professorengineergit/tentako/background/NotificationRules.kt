package io.github.professorengineergit.tentako.background

import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.SubjectKind

// one channel each so people can tune them in system settings
enum class ReasonGroup { REVIEWS, MENTIONS, ASSIGNED, CHECKS, YOURS, WATCHING }

// no Android deps, testable
object NotificationRules {
    // more would just bury the phone, rest is in the inbox
    const val MAX_PER_CHECK = 20

    // comment bodies fetched for this many newest threads
    const val MAX_PREVIEWS = 8

    /** strips md, quotes, HTML comments, images; folds whitespace; max [max] chars */
    fun plain(markdown: String, max: Int = 400): String {
        val text = markdown
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            .lineSequence().filterNot { it.trimStart().startsWith(">") }.joinToString("\n")
            .replace(Regex("```[a-zA-Z0-9]*"), "")
            .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), "")
            .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
            .replace(Regex("<[^>]+>"), "")
            .replace(Regex("[*_~`#]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (text.length > max) text.take(max - 1).trimEnd() + "…" else text
    }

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
    ): Decision {
        val unread = items.filter { it.unread }
        val ids = unread.mapTo(HashSet()) { it.id }
        val fresh = unread.filter { item -> notified[item.id].let { it == null || item.updatedAt > it } }
        val post = if (firstCheck) {
            emptyList()
        } else {
            fresh.filter { it.reason in reasons && !skip(it) }.sortedByDescending { it.updatedAt }.take(MAX_PER_CHECK)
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

    fun group(reason: Reason): ReasonGroup = when (reason) {
        Reason.REVIEW_REQUESTED -> ReasonGroup.REVIEWS
        Reason.MENTION -> ReasonGroup.MENTIONS
        Reason.ASSIGN -> ReasonGroup.ASSIGNED
        Reason.CI -> ReasonGroup.CHECKS
        Reason.AUTHOR -> ReasonGroup.YOURS
        Reason.SUBSCRIBED, Reason.OTHER -> ReasonGroup.WATCHING
    }

    fun link(item: Notification): String = when {
        item.number != null && item.kind == SubjectKind.PULL_REQUEST -> "https://github.com/${item.repository}/pull/${item.number}"
        item.number != null && item.kind == SubjectKind.ISSUE -> "https://github.com/${item.repository}/issues/${item.number}"
        else -> item.webUrl
    }

    fun tooSoon(now: Long, lastCheck: Long, pollIntervalSeconds: Int): Boolean =
        lastCheck > 0 && now - lastCheck in 0 until pollIntervalSeconds * 1000L
}
