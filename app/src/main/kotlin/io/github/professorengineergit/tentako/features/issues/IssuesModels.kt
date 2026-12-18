package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.ItemState
import kotlinx.serialization.Serializable

/** The eight reactions GitHub offers, with their GraphQL name and REST name. */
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

/** Counts per reaction and the ones the viewer gave. */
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

data class MilestoneInfo(val number: Int, val title: String, val dueOn: Long? = null, val open: Boolean = true)

data class IssueTypeInfo(val name: String, val color: String = "", val description: String = "")

/** A pull request or issue linked for development ("closes #12"). */
data class LinkedItem(val repository: String, val number: Int, val title: String, val state: ItemState, val isPullRequest: Boolean)

/** An issue this one is related to: a parent, a sub-issue, or one that blocks or is blocked. */
data class RelatedIssue(val nodeId: String, val repository: String, val number: Int, val title: String, val state: ItemState)

/** Sub-issues and dependencies. Empty where GitHub has none or does not offer them. */
data class Relations(
    val parent: RelatedIssue? = null,
    val subIssues: List<RelatedIssue> = emptyList(),
    val subTotal: Int = 0,
    val subCompleted: Int = 0,
    val blockedBy: List<RelatedIssue> = emptyList(),
    val blocking: List<RelatedIssue> = emptyList(),
)

data class ProjectStatus(val title: String, val status: String?, val url: String)

/** Per comment: what the core thread model does not hold. Keyed by GitHub's comment id. */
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

/** Everything shown around an issue or pull request besides title, body and comments. */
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
    /** The repository's issue types; empty when it uses none. */
    val types: List<IssueTypeInfo> = emptyList(),
    val relations: Relations = Relations(),
)

/** One row of an issue list. */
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
)

data class SearchPage(val total: Int, val items: List<IssueRow>)

/** Something that happened to an issue, for the timeline. */
data class TimelineEvent(
    val kind: String,
    val actor: String,
    val createdAt: Long,
    /** The main detail: label name, assignee, new title, referenced issue... */
    val subject: String = "",
    /** A second detail: previous title, label colour, close reason, commit message... */
    val detail: String = "",
    val url: String? = null,
) {
    /** Mentions and subscriptions happen a lot and say little. */
    val minor: Boolean get() = kind in setOf("mentioned", "subscribed", "unsubscribed", "base_ref_force_pushed")
}

/** A saved reply from GitHub or a snippet kept on this device. */
@Serializable
data class Snippet(val title: String, val body: String, val id: String = "")

/** A repository the viewer can move an issue to. */
data class RepoChoice(val fullName: String, val nodeId: String, val private: Boolean)

/** Reads what people type to point at an issue: "12", "#12", "owner/repo#12" or an issue link. */
object IssueReference {
    private val short = Regex("""^#?(\d+)$""")
    private val full = Regex("""^([A-Za-z0-9-]+/[A-Za-z0-9._-]+)#(\d+)$""")
    private val link = Regex("""^https?://github\.com/([A-Za-z0-9-]+/[A-Za-z0-9._-]+)/issues/(\d+)(?:[/?#].*)?$""")

    fun parse(text: String, repository: String): Pair<String, Int>? {
        val t = text.trim()
        short.matchEntire(t)?.let { return repository to (it.groupValues[1].toIntOrNull() ?: return null) }
        (full.matchEntire(t) ?: link.matchEntire(t))?.let { return it.groupValues[1] to (it.groupValues[2].toIntOrNull() ?: return null) }
        return null
    }
}
