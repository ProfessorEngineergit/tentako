package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.features.issues.Reaction
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** fields `PATCH /user` accepts */
data class ProfileEdit(
    val name: String = "",
    val bio: String = "",
    val company: String = "",
    val location: String = "",
    val blog: String = "",
    val twitter: String = "",
    val hireable: Boolean = false,
) {
    companion object {
        fun of(p: Profile) = ProfileEdit(
            p.name.orEmpty(), p.bio.orEmpty(), p.company.orEmpty(), p.location.orEmpty(), p.websiteUrl.orEmpty(),
            p.twitter.orEmpty(), p.hireable,
        )
    }
}

data class StatusEdit(val emoji: String = "", val message: String = "", val busy: Boolean = false, val expiresAt: Long? = null)

/** [original] = name on GitHub, null for new files */
data class GistFileEdit(val filename: String, val content: String, val original: String? = null)

// request bodies, kept here so they're testable without network
object PeopleBodies {
    /** only changed fields, so a stale form can't overwrite newer values */
    fun profile(before: ProfileEdit, after: ProfileEdit): String? {
        val body = buildJsonObject {
            if (after.name != before.name) put("name", after.name.trim())
            if (after.bio != before.bio) put("bio", after.bio.trim())
            if (after.company != before.company) put("company", after.company.trim())
            if (after.location != before.location) put("location", after.location.trim())
            if (after.blog != before.blog) put("blog", after.blog.trim())
            if (after.twitter != before.twitter) put("twitter_username", after.twitter.trim().removePrefix("@").ifEmpty { null })
            if (after.hireable != before.hireable) put("hireable", after.hireable)
        }
        return if (body.isEmpty()) null else body.toString()
    }

    fun graphql(query: String, variables: JsonObject): String = buildJsonObject {
        put("query", query)
        put("variables", variables)
    }.toString()

    const val FOLLOW_ORG = "mutation(\$input: FollowOrganizationInput!) { followOrganization(input: \$input) { clientMutationId } }"
    const val UNFOLLOW_ORG = "mutation(\$input: UnfollowOrganizationInput!) { unfollowOrganization(input: \$input) { clientMutationId } }"

    const val CHANGE_STATUS = "mutation(\$input: ChangeUserStatusInput!) { changeUserStatus(input: \$input) { clientMutationId } }"

    fun status(edit: StatusEdit): String = graphql(CHANGE_STATUS, buildJsonObject {
        putJsonObject("input") {
            // empty status clears it
            if (edit.emoji.isNotBlank()) put("emoji", edit.emoji.trim()) else put("emoji", JsonNull)
            if (edit.message.isNotBlank()) put("message", edit.message.trim()) else put("message", JsonNull)
            put("limitedAvailability", edit.busy)
            if (edit.expiresAt != null) put("expiresAt", java.time.Instant.ofEpochMilli(edit.expiresAt).toString()) else put("expiresAt", JsonNull)
        }
    })

    /** empty files left out, GitHub rejects them */
    fun newGist(description: String, public: Boolean, files: List<GistFileEdit>): String = buildJsonObject {
        put("description", description.trim())
        put("public", public)
        putJsonObject("files") {
            files.forEachIndexed { index, file ->
                if (file.content.isNotBlank()) putJsonObject(file.filename.trim().ifEmpty { "file${index + 1}.txt" }) { put("content", file.content) }
            }
        }
    }.toString()

    /** Removed files go as null. Visibility can't change after creation, not sent. */
    fun editGist(description: String, before: List<GistFile>, files: List<GistFileEdit>): String = buildJsonObject {
        put("description", description.trim())
        putJsonObject("files") {
            val kept = files.mapNotNull { it.original }.toSet()
            before.filter { it.filename !in kept }.forEach { put(it.filename, JsonNull) }
            files.forEachIndexed { index, file ->
                val name = file.filename.trim().ifEmpty { "file${index + 1}.txt" }
                val old = before.firstOrNull { it.filename == file.original }
                if (old == null) {
                    if (file.content.isNotBlank()) putJsonObject(name) { put("content", file.content) }
                } else if (old.truncated) {
                    // only the first part was loaded, so sending it back would cut the file
                    if (old.filename != name) putJsonObject(old.filename) { put("filename", name) }
                } else if (old.filename != name || old.content != file.content) {
                    putJsonObject(old.filename) {
                        if (old.filename != name) put("filename", name)
                        put("content", file.content)
                    }
                }
            }
        }
    }.toString()

    fun canCreateGist(files: List<GistFileEdit>): Boolean {
        val names = files.filter { it.content.isNotBlank() }.map { it.filename.trim() }
        return names.isNotEmpty() && names.none { '/' in it } && names.filter { it.isNotEmpty() }.let { it.size == it.toSet().size }
    }

    const val ADD_COMMENT = "mutation(\$input: AddDiscussionCommentInput!) { addDiscussionComment(input: \$input) { comment { id } } }"
    const val EDIT_COMMENT = "mutation(\$input: UpdateDiscussionCommentInput!) { updateDiscussionComment(input: \$input) { clientMutationId } }"
    const val DELETE_COMMENT = "mutation(\$input: DeleteDiscussionCommentInput!) { deleteDiscussionComment(input: \$input) { clientMutationId } }"
    const val REACT = "mutation(\$input: AddReactionInput!) { addReaction(input: \$input) { clientMutationId } }"
    const val UNREACT = "mutation(\$input: RemoveReactionInput!) { removeReaction(input: \$input) { clientMutationId } }"
    const val ADD_UPVOTE = "mutation(\$input: AddUpvoteInput!) { addUpvote(input: \$input) { clientMutationId } }"
    const val REMOVE_UPVOTE = "mutation(\$input: RemoveUpvoteInput!) { removeUpvote(input: \$input) { clientMutationId } }"
    const val MARK_ANSWER = "mutation(\$input: MarkDiscussionCommentAsAnswerInput!) { markDiscussionCommentAsAnswer(input: \$input) { clientMutationId } }"
    const val UNMARK_ANSWER = "mutation(\$input: UnmarkDiscussionCommentAsAnswerInput!) { unmarkDiscussionCommentAsAnswer(input: \$input) { clientMutationId } }"
    const val EDIT_DISCUSSION = "mutation(\$input: UpdateDiscussionInput!) { updateDiscussion(input: \$input) { clientMutationId } }"
    const val CLOSE_DISCUSSION = "mutation(\$input: CloseDiscussionInput!) { closeDiscussion(input: \$input) { clientMutationId } }"
    const val REOPEN_DISCUSSION = "mutation(\$input: ReopenDiscussionInput!) { reopenDiscussion(input: \$input) { clientMutationId } }"
    const val DELETE_DISCUSSION = "mutation(\$input: DeleteDiscussionInput!) { deleteDiscussion(input: \$input) { clientMutationId } }"
    const val CREATE_DISCUSSION = "mutation(\$input: CreateDiscussionInput!) { createDiscussion(input: \$input) { discussion { number } } }"

    fun discussionComment(discussionId: String, body: String, replyToId: String?): String = graphql(ADD_COMMENT, buildJsonObject {
        putJsonObject("input") {
            put("discussionId", discussionId)
            put("body", body)
            if (replyToId != null) put("replyToId", replyToId)
        }
    })

    fun editComment(id: String, body: String): String = graphql(EDIT_COMMENT, buildJsonObject {
        putJsonObject("input") { put("commentId", id); put("body", body) }
    })

    fun react(subjectId: String, reaction: Reaction, add: Boolean): String = graphql(if (add) REACT else UNREACT, buildJsonObject {
        putJsonObject("input") { put("subjectId", subjectId); put("content", reaction.name) }
    })

    fun subject(mutation: String, idField: String, id: String): String = graphql(mutation, buildJsonObject {
        putJsonObject("input") { put(idField, id) }
    })

    /** without [title] it stays as it is */
    fun editDiscussion(id: String, title: String?, body: String): String = graphql(EDIT_DISCUSSION, buildJsonObject {
        putJsonObject("input") { put("discussionId", id); if (title != null) put("title", title.trim()); put("body", body) }
    })

    fun closeDiscussion(id: String, reason: String): String = graphql(CLOSE_DISCUSSION, buildJsonObject {
        putJsonObject("input") { put("discussionId", id); put("reason", reason) }
    })

    fun createDiscussion(repositoryId: String, categoryId: String, title: String, body: String): String = graphql(CREATE_DISCUSSION, buildJsonObject {
        putJsonObject("input") {
            put("repositoryId", repositoryId)
            put("categoryId", categoryId)
            put("title", title.trim())
            put("body", body)
        }
    })

    fun gistComment(body: String): String = buildJsonObject { put("body", body) }.toString()
}
