package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.features.issues.Reaction
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** a GraphQL body of ours, taken apart again */
internal class OwnMutation(val query: String, private val input: JsonObject) {
    operator fun get(field: String): String? = (input[field] as? JsonPrimitive)?.takeIf { it.isString }?.content

    companion object {
        fun of(body: String?): OwnMutation? = runCatching {
            val root = GitHubApi.decoder.parseToJsonElement(body.orEmpty()) as JsonObject
            OwnMutation((root["query"] as JsonPrimitive).content, (root["variables"] as JsonObject)["input"] as JsonObject)
        }.getOrNull()
    }
}

/**
 * Our votes, reactions, answers and edits on top of what GitHub last said. The loaded data stays untouched, so whatever is
 * undone or refused is gone by itself. Applying one GitHub already knows changes nothing.
 */
internal fun Discussion.with(bodies: List<String?>): Discussion = bodies.mapNotNull(OwnMutation::of).fold(this) { d, m -> d.with(m) }

private fun Discussion.with(m: OwnMutation): Discussion {
    val id = m["subjectId"] ?: m["commentId"] ?: m["id"] ?: m["discussionId"] ?: return this
    return when (m.query) {
        PeopleBodies.ADD_UPVOTE, PeopleBodies.REMOVE_UPVOTE -> {
            val up = m.query == PeopleBodies.ADD_UPVOTE
            val step = if (up) 1 else -1
            if (id == this.id) if (viewerHasUpvoted == up) this else copy(viewerHasUpvoted = up, upvotes = upvotes + step)
            else change(id) { if (it.viewerHasUpvoted == up) it else it.copy(viewerHasUpvoted = up, upvotes = it.upvotes + step) }
        }
        PeopleBodies.REACT, PeopleBodies.UNREACT -> {
            val reaction = Reaction.entries.firstOrNull { it.name == m["content"] } ?: return this
            val add = m.query == PeopleBodies.REACT
            if (id == this.id) copy(reactions = reactions.toggled(reaction, add))
            else change(id) { it.copy(reactions = it.reactions.toggled(reaction, add)) }
        }
        // one answer at most
        PeopleBodies.MARK_ANSWER -> copy(answered = true, comments = comments.map {
            val can = it.viewerCanMarkAsAnswer || it.viewerCanUnmarkAsAnswer
            it.copy(isAnswer = it.id == id, viewerCanMarkAsAnswer = can && it.id != id, viewerCanUnmarkAsAnswer = can && it.id == id)
        })
        PeopleBodies.UNMARK_ANSWER -> {
            val left = comments.map { if (it.id == id) it.copy(isAnswer = false, viewerCanMarkAsAnswer = true, viewerCanUnmarkAsAnswer = false) else it }
            copy(answered = left.any { it.isAnswer }, comments = left)
        }
        PeopleBodies.EDIT_COMMENT -> change(id) { it.copy(body = m["body"] ?: it.body, edited = true) }
        // GitHub keeps a deleted comment as long as it has replies
        PeopleBodies.DELETE_COMMENT -> copy(comments = comments.filter { it.id != id || it.replies.isNotEmpty() }.map { c -> c.copy(replies = c.replies.filter { it.id != id }) })
        PeopleBodies.EDIT_DISCUSSION -> copy(title = m["title"] ?: title, body = m["body"] ?: body, edited = true)
        PeopleBodies.CLOSE_DISCUSSION -> copy(closed = true, closeReason = m["reason"], viewerCanClose = false, viewerCanReopen = true)
        PeopleBodies.REOPEN_DISCUSSION -> copy(closed = false, closeReason = null, viewerCanClose = true, viewerCanReopen = false)
        else -> this
    }
}

private fun DiscussionComment.isAt(comment: String) = url?.substringAfter('#', "") == "discussioncomment-$comment"

/** where a linked comment stands in the list on screen, null if it was not loaded. [waiting]: replies of ours below a comment */
internal fun Discussion.rowOf(comment: String, waiting: (String) -> Int): Int? {
    // the question comes first
    var row = 1
    comments.forEachIndexed { index, c ->
        if (missing > 0 && index == gap) row++
        if (c.isAt(comment)) return row
        val reply = c.replies.indexOfFirst { it.isAt(comment) }
        if (reply >= 0) return row + 1 + reply
        // and the line with the reply button
        row += 1 + c.replies.size + waiting(c.id) + 1
    }
    return null
}

private fun Discussion.change(id: String, how: (DiscussionComment) -> DiscussionComment) = copy(comments = comments.map { c ->
    if (c.id == id) how(c) else if (c.replies.any { it.id == id }) c.copy(replies = c.replies.map { if (it.id == id) how(it) else it }) else c
})

/** the start and the newest of a long list, and how many are missing between them */
internal fun joinEnds(first: List<DiscussionComment>, last: List<DiscussionComment>, total: Int): Triple<List<DiscussionComment>, Int, Int> {
    val known = first.map { it.id }.toSet()
    val rest = last.filter { it.id !in known }
    return Triple(first + rest, first.size, (total - first.size - rest.size).coerceAtLeast(0))
}
