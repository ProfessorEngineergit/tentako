package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.ItemState

enum class Reaction(val emoji: String, val rest: String) {
    THUMBS_UP("👍", "+1"),
    THUMBS_DOWN("👎", "-1"),
    LAUGH("😄", "laugh"),
    HOORAY("🎉", "hooray"),
    CONFUSED("😕", "confused"),
    HEART("❤️", "heart"),
    ROCKET("🚀", "rocket"),
    EYES("👀", "eyes"),
}

data class Reactions(val counts: Map<Reaction, Int> = emptyMap(), val mine: Set<Reaction> = emptySet()) {
    val total: Int get() = counts.values.sum()

    fun toggled(reaction: Reaction, add: Boolean): Reactions {
        if (add == reaction in mine) return this
        val count = (counts[reaction] ?: 0) + if (add) 1 else -1
        return Reactions(
            counts = if (count <= 0) counts - reaction else counts + (reaction to count),
            mine = if (add) mine + reaction else mine - reaction,
        )
    }
}

data class Person(val login: String, val avatarUrl: String = "")

data class LabelInfo(val name: String, val color: String, val description: String = "")

data class MilestoneInfo(
    val number: Int, val title: String, val dueOn: Long? = null, val open: Boolean = true,
    val description: String = "", val openIssues: Int = 0, val closedIssues: Int = 0,
)

data class IssueTypeInfo(val name: String, val color: String = "", val description: String = "")

/** linked for development ("closes #12") */
data class LinkedItem(val repository: String, val number: Int, val title: String, val state: ItemState, val isPullRequest: Boolean)

/** parent, sub-issue, blocking or blocked */
data class RelatedIssue(val nodeId: String, val repository: String, val number: Int, val title: String, val state: ItemState)

/** empty where GitHub has none or doesn't support them */
data class Relations(
    val parent: RelatedIssue? = null,
    val subIssues: List<RelatedIssue> = emptyList(),
    val subTotal: Int = 0,
    val subCompleted: Int = 0,
    val blockedBy: List<RelatedIssue> = emptyList(),
    val blocking: List<RelatedIssue> = emptyList(),
)

data class ProjectStatus(val title: String, val status: String?, val url: String)

/** stuff the core thread model doesn't hold, by GitHub comment id */
data class CommentExtra(
    val nodeId: String,
    val reactions: Reactions,
    val minimized: Boolean,
    val minimizedReason: String?,
    val canMinimize: Boolean,
)

enum class Permission { NONE, READ, TRIAGE, WRITE, MAINTAIN, ADMIN;
    val canTriage: Boolean get() = this >= TRIAGE
    val canWrite: Boolean get() = this >= WRITE

    companion object {
        fun of(graphQl: String?): Permission = entries.firstOrNull { it.name == graphQl } ?: NONE
    }
}

enum class Subscription { SUBSCRIBED, UNSUBSCRIBED, IGNORED }

/** one of the steps an issue goes through on GitHub. [plain]: says no more than "open" does */
data class IssueStatus(val id: String, val name: String, val open: Boolean, val plain: Boolean = false)

data class ThreadMeta(
    val nodeId: String,
    val repositoryId: String,
    val isPullRequest: Boolean,
    val permission: Permission,
    val assignees: List<Person> = emptyList(),
    val labels: List<LabelInfo> = emptyList(),
    val milestone: MilestoneInfo? = null,
    val type: IssueTypeInfo? = null,
    val projects: List<ProjectStatus> = emptyList(),
    val linked: List<LinkedItem> = emptyList(),
    val participants: List<Person> = emptyList(),
    val participantCount: Int = 0,
    val subscription: Subscription = Subscription.UNSUBSCRIBED,
    val locked: Boolean = false,
    val lockReason: String? = null,
    val pinned: Boolean = false,
    val reactions: Reactions = Reactions(),
    val comments: Map<Long, CommentExtra> = emptyMap(),
    /** empty if the repo uses none */
    val types: List<IssueTypeInfo> = emptyList(),
    val relations: Relations = Relations(),
    val status: IssueStatus? = null,
    /** empty where GitHub has none */
    val statuses: List<IssueStatus> = emptyList(),
)

/** something `#12` may stand for */
data class Reference(val number: Int, val title: String, val state: ItemState, val isPullRequest: Boolean)

data class IssueRow(
    val repository: String,
    val number: Int,
    val title: String,
    val state: ItemState,
    val author: String,
    val labels: List<LabelInfo>,
    val assignees: List<Person>,
    val milestone: String?,
    val comments: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val body: String,
    val isPullRequest: Boolean = false,
    val locked: Boolean = false,
) {
    val key: String get() = "$repository#$number"
}

data class SearchPage(val total: Int, val items: List<IssueRow>)

data class TimelineEvent(
    val kind: String,
    val actor: String,
    val createdAt: Long,
    /** label name, assignee, new title, referenced issue... */
    val subject: String = "",
    /** previous title, label colour, close reason, commit message... */
    val detail: String = "",
    val url: String? = null,
) {
    // frequent and say little
    val minor: Boolean get() = kind in setOf("mentioned", "subscribed", "unsubscribed", "base_ref_force_pushed")
}

data class RepoChoice(val fullName: String, val nodeId: String, val private: Boolean)

// "12", "#12", "owner/repo#12" or a link
object IssueReference {
    private val short = Regex("""^#?(\d+)$""")
    private val full = Regex("""^([A-Za-z0-9-]+/[A-Za-z0-9._-]+)#(\d+)$""")
    private val link = Regex("""^https?://github\.com/([A-Za-z0-9-]+/[A-Za-z0-9._-]+)/issues/(\d+)(?:[/?#].*)?$""")

    /** "#12" only, a plain 12 may be meant as a word */
    fun number(text: String): Int? = text.trim().takeIf { it.startsWith("#") }?.let { short.matchEntire(it) }?.groupValues?.get(1)?.toIntOrNull()

    fun parse(text: String, repository: String): Pair<String, Int>? {
        val t = text.trim()
        short.matchEntire(t)?.let { return repository to (it.groupValues[1].toIntOrNull() ?: return null) }
        (full.matchEntire(t) ?: link.matchEntire(t))?.let { return it.groupValues[1] to (it.groupValues[2].toIntOrNull() ?: return null) }
        return null
    }
}
