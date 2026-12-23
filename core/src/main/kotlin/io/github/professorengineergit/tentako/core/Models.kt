package io.github.professorengineergit.tentako.core

enum class SubjectKind { ISSUE, PULL_REQUEST, DISCUSSION, RELEASE, COMMIT, CHECK_SUITE, OTHER }

enum class Reason {
    REVIEW_REQUESTED, MENTION, ASSIGN, AUTHOR, COMMENT, CI, SUBSCRIBED, OTHER;

    /** usually waiting on the user */
    val needsYou: Boolean get() = this == REVIEW_REQUESTED || this == MENTION || this == ASSIGN
}

/** people read lists by these colours, keep GitHub's */
enum class ItemState { OPEN, DRAFT, MERGED, CLOSED, NOT_PLANNED, UNKNOWN }

data class Notification(
    val id: String,
    val repository: String,
    val title: String,
    val kind: SubjectKind,
    val reason: Reason,
    val unread: Boolean,
    /** epoch ms */
    val updatedAt: Long,
    val number: Int?,
    val webUrl: String,
    /** API URL of the newest comment (or the release), if GitHub gives one */
    val latestCommentUrl: String? = null,
    /** combined inbox: the other account it belongs to; null = active */
    val account: String? = null,
) {
    /** the newest comment in an issue or pull request, where there is one to jump to */
    val commentId: Long? get() = latestCommentUrl?.takeIf { "/issues/comments/" in it }?.substringAfterLast('/')?.toLongOrNull()
}

/** for system notifications */
data class CommentPreview(val author: String, val body: String)

data class Label(val name: String, val color: String)

/** [id] = GitHub comment id (0 in demo), needed to edit/delete/react */
data class Comment(
    val author: String,
    val body: String,
    val createdAt: Long,
    val id: Long = 0,
    val edited: Boolean = false,
    /** OWNER, MEMBER, COLLABORATOR, CONTRIBUTOR, NONE... */
    val association: String = "NONE",
    val url: String = "",
    /** as written, where [body] has other picture addresses */
    val raw: String? = null,
) {
    val written get() = raw ?: body
}

/** very long threads come without their middle: [count] comments are missing behind the one with the id [after] */
data class LeftOut(val after: Long, val count: Int)

data class Thread(
    val repository: String,
    val number: Int,
    val title: String,
    val state: ItemState,
    val isPullRequest: Boolean,
    val author: String,
    val body: String,
    val createdAt: Long,
    val labels: List<Label>,
    val comments: List<Comment>,
    val webUrl: String,
    val locked: Boolean = false,
    val authorAssociation: String = "NONE",
    val raw: String? = null,
    val leftOut: LeftOut? = null,
) {
    val written get() = raw ?: body
}

data class WorkItem(
    val repository: String,
    val number: Int,
    val title: String,
    val state: ItemState,
    val isPullRequest: Boolean,
    val author: String,
    val updatedAt: Long,
    val comments: Int,
    val webUrl: String,
    /** some bots have no "[bot]" in their name, like Copilot */
    val bot: Boolean = false,
)

/** level 0-4, like the profile squares */
data class ContributionDay(val date: String, val count: Int, val level: Int)

data class ContributionCalendar(val login: String, val total: Int, val weeks: List<List<ContributionDay>>)

enum class Staleness { OFFLINE, RATE_LIMITED }

/** plus when GitHub last confirmed it, and whether it's a saved copy */
data class Loaded<T>(val value: T, val fetchedAt: Long, val stale: Staleness?)
