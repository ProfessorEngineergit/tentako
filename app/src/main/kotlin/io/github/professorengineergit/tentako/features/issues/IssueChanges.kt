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

data class Request(val method: String, val path: String, val body: String?, val idempotent: Boolean = true)

/** stored in the outbox item's tag, so pending changes show before GitHub has them (and in demo mode) */
@Serializable
sealed interface Change {
    val repository: String
    val number: Int

    fun request(): Request

    /** optimistic view before GitHub confirms */
    fun apply(meta: ThreadMeta): ThreadMeta = meta

    @Serializable @SerialName("labels")
    data class SetLabels(override val repository: String, override val number: Int, val labels: List<String>, val colors: List<String>) : Change {
        override fun request() = Request("PUT", "${issue()}/labels", buildJsonObject { putJsonArray("labels") { labels.forEach { add(it) } } }.toString())
        override fun apply(meta: ThreadMeta) = meta.copy(labels = labels.mapIndexed { i, name ->
            meta.labels.firstOrNull { it.name == name } ?: LabelInfo(name, colors.getOrElse(i) { "888888" })
        })
    }

    @Serializable @SerialName("addLabels")
    data class AddLabels(override val repository: String, override val number: Int, val labels: List<String>, val colors: List<String> = emptyList()) : Change {
        override fun request() = Request("POST", "${issue()}/labels", buildJsonObject { putJsonArray("labels") { labels.forEach { add(it) } } }.toString())
        override fun apply(meta: ThreadMeta) = meta.copy(labels = meta.labels + labels.filter { n -> meta.labels.none { it.name.equals(n, true) } }.map { LabelInfo(it, colorOf(it)) })
        fun colorOf(label: String) = colors.getOrElse(labels.indexOf(label)) { "888888" }
    }

    @Serializable @SerialName("removeLabel")
    data class RemoveLabel(override val repository: String, override val number: Int, val label: String) : Change {
        override fun request() = Request("DELETE", "${issue()}/labels/${segment(label)}", null)
        override fun apply(meta: ThreadMeta) = meta.copy(labels = meta.labels.filterNot { it.name.equals(label, true) })
    }

    @Serializable @SerialName("assignees")
    data class SetAssignees(override val repository: String, override val number: Int, val logins: List<String>) : Change {
        override fun request() = Request("PATCH", issue(), buildJsonObject { putJsonArray("assignees") { logins.forEach { add(it) } } }.toString())
        override fun apply(meta: ThreadMeta) = meta.copy(assignees = logins.map { login -> meta.assignees.firstOrNull { it.login == login } ?: avatarOf(login) })
    }

    @Serializable @SerialName("addAssignees")
    data class AddAssignees(override val repository: String, override val number: Int, val logins: List<String>) : Change {
        override fun request() = Request("POST", "${issue()}/assignees", buildJsonObject { putJsonArray("assignees") { logins.forEach { add(it) } } }.toString())
        override fun apply(meta: ThreadMeta) = meta.copy(assignees = (meta.assignees + logins.map(::avatarOf)).distinctBy { it.login })
    }

    @Serializable @SerialName("removeAssignees")
    data class RemoveAssignees(override val repository: String, override val number: Int, val logins: List<String>) : Change {
        override fun request() = Request("DELETE", "${issue()}/assignees", buildJsonObject { putJsonArray("assignees") { logins.forEach { add(it) } } }.toString())
        override fun apply(meta: ThreadMeta) = meta.copy(assignees = meta.assignees.filterNot { it.login in logins })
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

    @Serializable @SerialName("status")
    data class SetStatus(override val repository: String, override val number: Int, val nodeId: String, val statusId: String, val name: String) : Change {
        override fun request() = graphQl(
            "mutation(\$id: ID!, \$status: ID!) { setIssueStatus(input: {issueId: \$id, statusId: \$status}) { clientMutationId } }",
            buildJsonObject { put("id", nodeId); put("status", statusId) },
        )
        override fun apply(meta: ThreadMeta) = meta.copy(status = meta.statuses.firstOrNull { it.id == statusId } ?: IssueStatus(statusId, name, open = true))
    }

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

    /** null = not touched, so somebody else's newer text stays */
    @Serializable @SerialName("editThread")
    data class EditThread(override val repository: String, override val number: Int, val title: String?, val body: String?) : Change {
        override fun request() = Request("PATCH", issue(), buildJsonObject { title?.let { put("title", it) }; body?.let { put("body", it) } }.toString())
    }

    @Serializable @SerialName("editComment")
    data class EditComment(override val repository: String, override val number: Int, val commentId: Long, val body: String) : Change {
        override fun request() = Request("PATCH", "/repos/$repository/issues/comments/$commentId", buildJsonObject { put("body", body) }.toString())
    }

    @Serializable @SerialName("deleteComment")
    data class DeleteComment(override val repository: String, override val number: Int, val commentId: Long) : Change {
        override fun request() = Request("DELETE", "/repos/$repository/issues/comments/$commentId", null)
    }

    /** [reason] is GitHub's classifier; null = unhide */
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

    /** completed, not_planned or duplicate. empty for pull requests, they have no reasons */
    @Serializable @SerialName("close")
    data class Close(override val repository: String, override val number: Int, val reason: String) : Change {
        override fun request() = Request("PATCH", issue(), buildJsonObject { put("state", "closed"); if (reason.isNotEmpty()) put("state_reason", reason) }.toString())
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

    /** never sent twice; if unclear whether it arrived, the user decides */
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
        /** what was typed and where that draft lives, to put it back when this is not sent */
        val draftKey: String? = null,
        val draft: String? = null,
        /** name of the template and the repository it is in: GitHub sets the labels of a template itself, also for people who may not set any */
        val template: String? = null,
        val repositoryId: String? = null,
    ) : Change {
        override fun request() = if (template != null && repositoryId != null) fromTemplate(template, repositoryId) else plain()

        private fun fromTemplate(name: String, repository: String) = graphQl(
            "mutation(\$repo: ID!, \$title: String!, \$body: String!, \$template: String!) { createIssue(input: {repositoryId: \$repo, title: \$title, body: \$body, issueTemplate: \$template}) { issue { number } } }",
            buildJsonObject { put("repo", repository); put("title", title); put("body", body); put("template", name) },
        ).copy(idempotent = false)

        fun plain() = Request(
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

    // about the repository, not about one thread

    /** [was]: the name so far, null makes a new one */
    @Serializable @SerialName("saveLabel")
    data class SaveLabel(override val repository: String, val was: String?, val name: String, val color: String, val description: String, override val number: Int = 0) : Change {
        override fun request() = Request(
            if (was == null) "POST" else "PATCH", "/repos/$repository/labels" + (was?.let { "/" + segment(it) } ?: ""),
            buildJsonObject { put(if (was == null) "name" else "new_name", name); put("color", color); put("description", description) }.toString(), idempotent = was != null,
        )
    }

    @Serializable @SerialName("deleteLabel")
    data class DeleteLabel(override val repository: String, val name: String, override val number: Int = 0) : Change {
        override fun request() = Request("DELETE", "/repos/$repository/labels/${segment(name)}", null)
    }

    /** [milestone] null makes a new one, [due] null has no day */
    @Serializable @SerialName("saveMilestone")
    data class SaveMilestone(override val repository: String, val milestone: Int?, val title: String, val description: String, val due: Long?, override val number: Int = 0) : Change {
        override fun request() = Request(
            if (milestone == null) "POST" else "PATCH", "/repos/$repository/milestones" + (milestone?.let { "/$it" } ?: ""),
            buildJsonObject {
                put("title", title)
                put("description", description)
                if (due != null || milestone != null) put("due_on", due?.let(::dueOn))
            }.toString(),
            idempotent = milestone != null,
        )
    }

    @Serializable @SerialName("openMilestone")
    data class OpenMilestone(override val repository: String, val milestone: Int, val open: Boolean, override val number: Int = 0) : Change {
        override fun request() = Request("PATCH", "/repos/$repository/milestones/$milestone", buildJsonObject { put("state", if (open) "open" else "closed") }.toString())
    }

    @Serializable @SerialName("deleteMilestone")
    data class DeleteMilestone(override val repository: String, val milestone: Int, val title: String, override val number: Int = 0) : Change {
        override fun request() = Request("DELETE", "/repos/$repository/milestones/$milestone", null)
    }

    companion object {
        const val PREFIX = "issues:"
        private val json = Json { classDiscriminator = "change"; ignoreUnknownKeys = true }

        /** the same issue without its template, for when GitHub does not know that one. Nothing was created then */
        fun withoutTemplate(tag: String?, refusal: String?): Request? =
            (fromTag(tag) as? Create)?.takeIf { it.template != null && refusal?.contains("issue template", ignoreCase = true) == true }?.plain()

        fun tag(change: Change): String = PREFIX + json.encodeToString(serializer(), change)

        // every screen asks for the same few again on each outbox change
        private val decoded = object : LinkedHashMap<String, Change?>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Change?>) = size > 300
        }

        fun fromTag(tag: String?): Change? {
            if (tag == null || !tag.startsWith(PREFIX)) return null
            return synchronized(decoded) {
                if (tag in decoded) decoded[tag]
                else runCatching { json.decodeFromString(serializer(), tag.removePrefix(PREFIX)) }.getOrNull().also { decoded[tag] = it }
            }
        }

        /** only what was picked or dropped here, labels somebody else added meanwhile stay */
        fun labels(repository: String, number: Int, before: List<LabelInfo>, after: List<LabelInfo>): List<Change> {
            val added = after.filter { a -> before.none { it.name == a.name } }
            val removed = before.filter { b -> after.none { it.name == b.name } }
            return listOfNotNull(added.takeIf { it.isNotEmpty() }?.let { AddLabels(repository, number, it.map { l -> l.name }, it.map { l -> l.color }) }) +
                removed.map { RemoveLabel(repository, number, it.name) }
        }

        fun assignees(repository: String, number: Int, before: List<Person>, after: List<Person>): List<Change> {
            val had = before.map { it.login }.toSet()
            val has = after.map { it.login }.toSet()
            return listOfNotNull(
                (has - had).takeIf { it.isNotEmpty() }?.let { AddAssignees(repository, number, it.toList()) },
                (had - has).takeIf { it.isNotEmpty() }?.let { RemoveAssignees(repository, number, it.toList()) },
            )
        }

        fun avatarOf(login: String) = Person(login, "https://avatars.githubusercontent.com/$login?s=64")

        private fun graphQl(query: String, variables: JsonObject) =
            Request("POST", "/graphql", buildJsonObject { put("query", query); put("variables", variables) }.toString())
    }
}

/** a name as one part of a path */
private fun segment(name: String) = java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")

private fun Change.issue() = "/repos/$repository/issues/$number"
