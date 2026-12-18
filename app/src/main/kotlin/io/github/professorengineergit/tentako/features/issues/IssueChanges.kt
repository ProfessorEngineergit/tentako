package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.ItemState
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** A request to GitHub: method, API path and JSON body. */
data class Request(val method: String, val path: String, val body: String?, val idempotent: Boolean = true)

/**
 * A change this feature makes. It is stored in the outbox item's tag, so pending changes can be
 * shown in the UI before GitHub has them, and applied straight away in demo mode.
 */
@Serializable
sealed interface Change {
    val repository: String
    val number: Int

    fun request(): Request

    /** How the change looks on the thread before GitHub confirms it. */
    fun apply(meta: ThreadMeta): ThreadMeta = meta

    @Serializable @SerialName("labels")
    data class SetLabels(override val repository: String, override val number: Int, val labels: List<String>, val colors: List<String>) : Change {
        override fun request() = Request("PUT", "${issue()}/labels", buildJsonObject { putJsonArray("labels") { labels.forEach { add(it) } } }.toString())
        override fun apply(meta: ThreadMeta) = meta.copy(labels = labels.mapIndexed { i, name ->
            meta.labels.firstOrNull { it.name == name } ?: LabelInfo(name, colors.getOrElse(i) { "888888" })
        })
    }

    @Serializable @SerialName("addLabels")
    data class AddLabels(override val repository: String, override val number: Int, val labels: List<String>) : Change {
        override fun request() = Request("POST", "${issue()}/labels", buildJsonObject { putJsonArray("labels") { labels.forEach { add(it) } } }.toString())
    }

    @Serializable @SerialName("assignees")
    data class SetAssignees(override val repository: String, override val number: Int, val logins: List<String>) : Change {
        override fun request() = Request("PATCH", issue(), buildJsonObject { putJsonArray("assignees") { logins.forEach { add(it) } } }.toString())
        override fun apply(meta: ThreadMeta) = meta.copy(assignees = logins.map { login -> meta.assignees.firstOrNull { it.login == login } ?: avatarOf(login) })
    }

    @Serializable @SerialName("addAssignees")
    data class AddAssignees(override val repository: String, override val number: Int, val logins: List<String>) : Change {
        override fun request() = Request("POST", "${issue()}/assignees", buildJsonObject { putJsonArray("assignees") { logins.forEach { add(it) } } }.toString())
    }

    @Serializable @SerialName("milestone")
    data class SetMilestone(override val repository: String, override val number: Int, val milestone: Int?, val title: String?) : Change {
        override fun request() = Request("PATCH", issue(), buildJsonObject { put("milestone", milestone) }.toString())
        override fun apply(meta: ThreadMeta) = meta.copy(milestone = milestone?.let { MilestoneInfo(it, title.orEmpty(), meta.milestone?.takeIf { m -> m.number == it }?.dueOn) })
    }

    @Serializable @SerialName("type")
    data class SetType(override val repository: String, override val number: Int, val issueType: String?) : Change {
        override fun request() = Request("PATCH", issue(), buildJsonObject { put("type", issueType) }.toString())
        override fun apply(meta: ThreadMeta) = meta.copy(type = issueType?.let { name -> meta.types.firstOrNull { it.name == name } ?: IssueTypeInfo(name) })
    }

    @Serializable @SerialName("lock")
    data class Lock(override val repository: String, override val number: Int, val reason: String?) : Change {
        override fun request() = Request("PUT", "${issue()}/lock", buildJsonObject { reason?.let { put("lock_reason", it) } }.toString())
        override fun apply(meta: ThreadMeta) = meta.copy(locked = true, lockReason = reason)
    }

    @Serializable @SerialName("unlock")
    data class Unlock(override val repository: String, override val number: Int) : Change {
        override fun request() = Request("DELETE", "${issue()}/lock", null)
        override fun apply(meta: ThreadMeta) = meta.copy(locked = false, lockReason = null)
    }

    @Serializable @SerialName("subscribe")
    data class Subscribe(override val repository: String, override val number: Int, val nodeId: String, val subscribed: Boolean) : Change {
        override fun request() = graphQl(
            "mutation(\$id: ID!, \$state: SubscriptionState!) { updateSubscription(input: {subscribableId: \$id, state: \$state}) { clientMutationId } }",
            buildJsonObject { put("id", nodeId); put("state", if (subscribed) "SUBSCRIBED" else "UNSUBSCRIBED") },
        )
        override fun apply(meta: ThreadMeta) = meta.copy(subscription = if (subscribed) Subscription.SUBSCRIBED else Subscription.UNSUBSCRIBED)
    }

    @Serializable @SerialName("pin")
    data class Pin(override val repository: String, override val number: Int, val nodeId: String, val pinned: Boolean) : Change {
        override fun request() = graphQl(
            if (pinned) "mutation(\$id: ID!) { pinIssue(input: {issueId: \$id}) { clientMutationId } }"
            else "mutation(\$id: ID!) { unpinIssue(input: {issueId: \$id}) { clientMutationId } }",
            buildJsonObject { put("id", nodeId) },
        )
        override fun apply(meta: ThreadMeta) = meta.copy(pinned = pinned)
    }

    /** Makes [other] a sub-issue of this one ([add]) or takes it out again. */
    @Serializable @SerialName("subIssue")
    data class SubIssue(
        override val repository: String, override val number: Int, val issueId: String,
        val otherId: String, val otherRepository: String, val otherNumber: Int, val otherTitle: String, val add: Boolean,
    ) : Change {
        override fun request() = graphQl(
            if (add) "mutation(\$id: ID!, \$sub: ID!) { addSubIssue(input: {issueId: \$id, subIssueId: \$sub}) { clientMutationId } }"
            else "mutation(\$id: ID!, \$sub: ID!) { removeSubIssue(input: {issueId: \$id, subIssueId: \$sub}) { clientMutationId } }",
            buildJsonObject { put("id", issueId); put("sub", otherId) },
        )
        override fun apply(meta: ThreadMeta): ThreadMeta {
            val r = meta.relations
            val subs = if (add) r.subIssues.filterNot { it.nodeId == otherId } + RelatedIssue(otherId, otherRepository, otherNumber, otherTitle, ItemState.OPEN)
            else r.subIssues.filterNot { it.nodeId == otherId }
            return meta.copy(relations = r.copy(subIssues = subs, subTotal = (r.subTotal + (subs.size - r.subIssues.size)).coerceAtLeast(subs.size)))
        }
    }

    /** Marks this issue as blocked by [otherId] ([add]) or not any more. */
    @Serializable @SerialName("blockedBy")
    data class BlockedBy(
        override val repository: String, override val number: Int, val issueId: String,
        val otherId: String, val otherRepository: String, val otherNumber: Int, val otherTitle: String, val add: Boolean,
    ) : Change {
        override fun request() = graphQl(
            if (add) "mutation(\$id: ID!, \$other: ID!) { addBlockedBy(input: {issueId: \$id, blockingIssueId: \$other}) { clientMutationId } }"
            else "mutation(\$id: ID!, \$other: ID!) { removeBlockedBy(input: {issueId: \$id, blockingIssueId: \$other}) { clientMutationId } }",
            buildJsonObject { put("id", issueId); put("other", otherId) },
        )
        override fun apply(meta: ThreadMeta): ThreadMeta {
            val r = meta.relations
            val list = r.blockedBy.filterNot { it.nodeId == otherId } +
                (if (add) listOf(RelatedIssue(otherId, otherRepository, otherNumber, otherTitle, ItemState.OPEN)) else emptyList())
            return meta.copy(relations = r.copy(blockedBy = list))
        }
    }

    /** [commentId] is null for the issue's own description. */
    @Serializable @SerialName("react")
    data class React(
        override val repository: String, override val number: Int, val subjectId: String, val commentId: Long?, val reaction: Reaction, val add: Boolean,
    ) : Change {
        override fun request() = graphQl(
            if (add) "mutation(\$id: ID!, \$content: ReactionContent!) { addReaction(input: {subjectId: \$id, content: \$content}) { clientMutationId } }"
            else "mutation(\$id: ID!, \$content: ReactionContent!) { removeReaction(input: {subjectId: \$id, content: \$content}) { clientMutationId } }",
            buildJsonObject { put("id", subjectId); put("content", reaction.name) },
        )
        override fun apply(meta: ThreadMeta): ThreadMeta {
            if (commentId == null) return meta.copy(reactions = meta.reactions.toggled(reaction, add))
            val extra = meta.comments[commentId] ?: return meta
            return meta.copy(comments = meta.comments + (commentId to extra.copy(reactions = extra.reactions.toggled(reaction, add))))
        }
    }

    @Serializable @SerialName("editThread")
    data class EditThread(override val repository: String, override val number: Int, val title: String, val body: String) : Change {
        override fun request() = Request("PATCH", issue(), buildJsonObject { put("title", title); put("body", body) }.toString())
    }

    @Serializable @SerialName("editComment")
    data class EditComment(override val repository: String, override val number: Int, val commentId: Long, val body: String) : Change {
        override fun request() = Request("PATCH", "/repos/$repository/issues/comments/$commentId", buildJsonObject { put("body", body) }.toString())
    }

    @Serializable @SerialName("deleteComment")
    data class DeleteComment(override val repository: String, override val number: Int, val commentId: Long) : Change {
        override fun request() = Request("DELETE", "/repos/$repository/issues/comments/$commentId", null)
    }

    /** Hides a comment with a [reason] (GitHub's classifier), or shows it again when null. */
    @Serializable @SerialName("minimize")
    data class Minimize(override val repository: String, override val number: Int, val commentId: Long, val subjectId: String, val reason: String?) : Change {
        override fun request() = if (reason != null) graphQl(
            "mutation(\$id: ID!, \$why: ReportedContentClassifiers!) { minimizeComment(input: {subjectId: \$id, classifier: \$why}) { clientMutationId } }",
            buildJsonObject { put("id", subjectId); put("why", reason) },
        ) else graphQl(
            "mutation(\$id: ID!) { unminimizeComment(input: {subjectId: \$id}) { clientMutationId } }",
            buildJsonObject { put("id", subjectId) },
        )
        override fun apply(meta: ThreadMeta): ThreadMeta {
            val extra = meta.comments[commentId] ?: return meta
            return meta.copy(comments = meta.comments + (commentId to extra.copy(minimized = reason != null, minimizedReason = reason)))
        }
    }

    /** [reason] is GitHub's state reason: completed, not_planned or duplicate. */
    @Serializable @SerialName("close")
    data class Close(override val repository: String, override val number: Int, val reason: String) : Change {
        override fun request() = Request("PATCH", issue(), buildJsonObject { put("state", "closed"); put("state_reason", reason) }.toString())
    }

    @Serializable @SerialName("reopen")
    data class Reopen(override val repository: String, override val number: Int) : Change {
        override fun request() = Request("PATCH", issue(), buildJsonObject { put("state", "open") }.toString())
    }

    @Serializable @SerialName("transfer")
    data class Transfer(override val repository: String, override val number: Int, val nodeId: String, val targetId: String, val target: String) : Change {
        override fun request() = graphQl(
            "mutation(\$id: ID!, \$to: ID!) { transferIssue(input: {issueId: \$id, repositoryId: \$to}) { clientMutationId } }",
            buildJsonObject { put("id", nodeId); put("to", targetId) },
        )
    }

    @Serializable @SerialName("deleteIssue")
    data class DeleteIssue(override val repository: String, override val number: Int, val nodeId: String) : Change {
        override fun request() = graphQl("mutation(\$id: ID!) { deleteIssue(input: {issueId: \$id}) { clientMutationId } }", buildJsonObject { put("id", nodeId) })
    }

    @Serializable @SerialName("unduplicate")
    data class Unduplicate(override val repository: String, override val number: Int, val duplicateId: String, val canonicalId: String) : Change {
        override fun request() = graphQl(
            "mutation(\$dup: ID!, \$canonical: ID!) { unmarkIssueAsDuplicate(input: {duplicateId: \$dup, canonicalId: \$canonical}) { clientMutationId } }",
            buildJsonObject { put("dup", duplicateId); put("canonical", canonicalId) },
        )
    }

    /** A new issue. Never sent twice: if it is unclear whether it arrived, the person decides. */
    @Serializable @SerialName("create")
    data class Create(
        override val repository: String,
        val title: String,
        val body: String,
        val labels: List<String> = emptyList(),
        val assignees: List<String> = emptyList(),
        val milestone: Int? = null,
        val issueType: String? = null,
        override val number: Int = 0,
    ) : Change {
        override fun request() = Request(
            "POST", "/repos/$repository/issues",
            buildJsonObject {
                put("title", title)
                put("body", body)
                if (labels.isNotEmpty()) putJsonArray("labels") { labels.forEach { add(it) } }
                if (assignees.isNotEmpty()) putJsonArray("assignees") { assignees.forEach { add(it) } }
                milestone?.let { put("milestone", it) }
                issueType?.let { put("type", it) }
            }.toString(),
            idempotent = false,
        )
    }

    companion object {
        const val PREFIX = "issues:"
        private val json = Json { classDiscriminator = "change"; ignoreUnknownKeys = true }

        fun tag(change: Change): String = PREFIX + json.encodeToString(serializer(), change)

        fun fromTag(tag: String?): Change? =
            if (tag == null || !tag.startsWith(PREFIX)) null else runCatching { json.decodeFromString(serializer(), tag.removePrefix(PREFIX)) }.getOrNull()

        fun avatarOf(login: String) = Person(login, "https://avatars.githubusercontent.com/$login?s=64")

        private fun graphQl(query: String, variables: JsonObject) =
            Request("POST", "/graphql", buildJsonObject { put("query", query); put("variables", variables) }.toString())
    }
}

private fun Change.issue() = "/repos/$repository/issues/$number"
