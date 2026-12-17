package io.github.professorengineergit.tentako.features.people

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** The profile fields `PATCH /user` accepts. */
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

/** One file in the gist editor. [original] is the name it had on GitHub, null for a new file. */
data class GistFileEdit(val filename: String, val content: String, val original: String? = null)

/** Request bodies, built here so they can be tested without a network. */
object PeopleBodies {
    /** Only changed fields are sent, so a stale form never overwrites a newer value. */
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

    const val CHANGE_STATUS = "mutation(\$input: ChangeUserStatusInput!) { changeUserStatus(input: \$input) { clientMutationId } }"

    fun status(edit: StatusEdit): String = graphql(CHANGE_STATUS, buildJsonObject {
        putJsonObject("input") {
            // An empty status clears it.
            if (edit.emoji.isNotBlank()) put("emoji", edit.emoji.trim()) else put("emoji", JsonNull)
            if (edit.message.isNotBlank()) put("message", edit.message.trim()) else put("message", JsonNull)
            put("limitedAvailability", edit.busy)
            if (edit.expiresAt != null) put("expiresAt", java.time.Instant.ofEpochMilli(edit.expiresAt).toString()) else put("expiresAt", JsonNull)
        }
    })

    /** `POST /gists`. Empty files are left out; GitHub refuses them. */
    fun newGist(description: String, public: Boolean, files: List<GistFileEdit>): String = buildJsonObject {
        put("description", description.trim())
        put("public", public)
        putJsonObject("files") {
            files.forEachIndexed { index, file ->
                if (file.content.isNotBlank()) putJsonObject(file.filename.trim().ifEmpty { "file${index + 1}.txt" }) { put("content", file.content) }
            }
        }
    }.toString()

    /**
     * `PATCH /gists/{id}`: changed and renamed files, new files, and removed files (as null).
     * Visibility cannot be changed after creation, so it is not sent.
     */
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
    const val ADD_UPVOTE = "mutation(\$input: AddUpvoteInput!) { addUpvote(input: \$input) { clientMutationId } }"
    const val REMOVE_UPVOTE = "mutation(\$input: RemoveUpvoteInput!) { removeUpvote(input: \$input) { clientMutationId } }"
    const val MARK_ANSWER = "mutation(\$input: MarkDiscussionCommentAsAnswerInput!) { markDiscussionCommentAsAnswer(input: \$input) { clientMutationId } }"
    const val UNMARK_ANSWER = "mutation(\$input: UnmarkDiscussionCommentAsAnswerInput!) { unmarkDiscussionCommentAsAnswer(input: \$input) { clientMutationId } }"
    const val CREATE_DISCUSSION = "mutation(\$input: CreateDiscussionInput!) { createDiscussion(input: \$input) { discussion { number } } }"

    fun discussionComment(discussionId: String, body: String, replyToId: String?): String = graphql(ADD_COMMENT, buildJsonObject {
        putJsonObject("input") {
            put("discussionId", discussionId)
            put("body", body)
            if (replyToId != null) put("replyToId", replyToId)
        }
    })

    fun subject(mutation: String, idField: String, id: String): String = graphql(mutation, buildJsonObject {
        putJsonObject("input") { put(idField, id) }
    })

    fun createDiscussion(repositoryId: String, categoryId: String, title: String, body: String): String = graphql(CREATE_DISCUSSION, buildJsonObject {
        putJsonObject("input") {
            put("repositoryId", repositoryId)
            put("categoryId", categoryId)
            put("title", title.trim())
            put("body", body)
        }
    })

    /** `POST /gists/{id}/comments`. */
    fun gistComment(body: String): String = buildJsonObject { put("body", body) }.toString()
}
