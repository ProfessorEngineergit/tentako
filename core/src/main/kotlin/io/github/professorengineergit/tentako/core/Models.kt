package io.github.professorengineergit.tentako.core

/** What a notification or a link points at. */
enum class SubjectKind { ISSUE, PULL_REQUEST, DISCUSSION, RELEASE, COMMIT, CHECK_SUITE, OTHER }

/** Why GitHub put a thread into the inbox. */
enum class Reason {
    REVIEW_REQUESTED, MENTION, ASSIGN, AUTHOR, CI, SUBSCRIBED, OTHER;

    /** Reasons that usually wait for the user to do something. */
    val needsYou: Boolean get() = this == REVIEW_REQUESTED || this == MENTION || this == ASSIGN
}

/** The colours GitHub uses for these states are part of how people read a list. */
enum class ItemState { OPEN, DRAFT, MERGED, CLOSED, NOT_PLANNED, UNKNOWN }

data class Notification(
    val id: String,
    val repository: String,
    val title: String,
    val kind: SubjectKind,
    val reason: Reason,
    val unread: Boolean,
    /** Epoch milliseconds. */
    val updatedAt: Long,
    val number: Int?,
    val webUrl: String,
    /** The API link of the newest comment (or the release, for releases), when GitHub gives one. */
    val latestCommentUrl: String? = null,
    /** In the combined inbox: the other signed-in account it belongs to. Null for the active one. */
    val account: String? = null,
)

/** Who wrote the newest comment of a thread, and the start of it, for a system notification. */
data class CommentPreview(val author: String, val body: String)

data class Label(val name: String, val color: String)

/** [id] is GitHub's comment id (0 in demo data), needed to edit, delete or react. */
data class Comment(val author: String, val body: String, val createdAt: Long, val id: Long = 0)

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
)

/** An issue or pull request from a search, e.g. "review requested from me". */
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
)

/** level is 0 (none) to 4 (most), like the squares on a GitHub profile. */
data class ContributionDay(val date: String, val count: Int, val level: Int)

data class ContributionCalendar(val login: String, val total: Int, val weeks: List<List<ContributionDay>>)

/** Why an answer came from storage instead of from GitHub. */
enum class Staleness { OFFLINE, RATE_LIMITED }

/** A result, when GitHub last confirmed it, and whether it is a saved copy. */
data class Loaded<T>(val value: T, val fetchedAt: Long, val stale: Staleness?)
