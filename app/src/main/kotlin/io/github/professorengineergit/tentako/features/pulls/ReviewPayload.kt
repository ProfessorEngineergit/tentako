package io.github.professorengineergit.tentako.features.pulls

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

enum class ReviewEvent(val api: String) { COMMENT("COMMENT"), APPROVE("APPROVE"), REQUEST_CHANGES("REQUEST_CHANGES") }

/** includes turning a refused review back into a draft */
object ReviewPayload {
    private fun anchorJson(anchor: CommentAnchor) = buildJsonObject {
        put("line", anchor.line)
        put("side", anchor.side.name)
        if (anchor.startLine != null) {
            put("start_line", anchor.startLine)
            put("start_side", (anchor.startSide ?: anchor.side).name)
        }
    }

    /** POST /repos/{o}/{r}/pulls/{n}/reviews. [commit] = the head that was read */
    fun review(draft: ReviewDraft, event: ReviewEvent, summary: String, commit: String = draft.commitId): String = buildJsonObject {
        put("commit_id", commit)
        put("event", event.api)
        if (summary.isNotBlank()) put("body", summary)
        putJsonArray("comments") {
            draft.comments.forEach { c ->
                add(buildJsonObject {
                    put("path", c.path)
                    put("body", c.body)
                    anchorJson(c.anchor).forEach { (k, v) -> put(k, v) }
                })
            }
        }
    }.toString()

    /** POST /repos/{o}/{r}/pulls/{n}/comments, single comment outside a review */
    fun comment(commitId: String, path: String, anchor: CommentAnchor, body: String): String = buildJsonObject {
        put("body", body)
        put("commit_id", commitId)
        put("path", path)
        anchorJson(anchor).forEach { (k, v) -> put(k, v) }
    }.toString()

    /** POST /repos/{o}/{r}/pulls/{n}/comments/{id}/replies */
    fun reply(body: String): String = buildJsonObject { put("body", body) }.toString()

    /** POST /graphql: adds the comments to the review already started on GitHub ([reviewId]) and submits that one */
    fun joined(draft: ReviewDraft, event: ReviewEvent, summary: String, reviewId: String, commit: String): String = buildJsonObject {
        val names = draft.comments.indices.map { "c$it" }
        // the first line is a comment to GitHub; it carries the commit for draftOf
        put("query", "$COMMIT$commit\nmutation(${names.joinToString("") { "\$$it: AddPullRequestReviewThreadInput!, " }}\$s: SubmitPullRequestReviewInput!) { " +
            names.joinToString("") { "$it: addPullRequestReviewThread(input: \$$it) { clientMutationId } " } +
            "s: submitPullRequestReview(input: \$s) { clientMutationId } }")
        put("variables", buildJsonObject {
            draft.comments.forEachIndexed { i, c ->
                put("c$i", buildJsonObject {
                    put("pullRequestReviewId", reviewId)
                    put("path", c.path)
                    put("body", c.body)
                    put("line", c.line)
                    put("side", c.side.name)
                    if (c.startLine != null) {
                        put("startLine", c.startLine)
                        put("startSide", (c.startSide ?: c.side).name)
                    }
                })
            }
            put("s", buildJsonObject {
                put("pullRequestReviewId", reviewId)
                put("event", event.api)
                if (summary.isNotBlank()) put("body", summary)
            })
        })
    }.toString()

    /** what a waiting or refused comment says, for the card that offers to retry it */
    fun textOf(body: String?): String? = root(body)?.text("body")?.takeIf { it.isNotBlank() }

    /** a single comment that didn't go out -> pending comment */
    fun commentOf(body: String?): DraftComment? = root(body)?.let { c -> comment(c)?.copy(commitId = c.text("commit_id")) }

    /** a field of a mutation's input, see [PullsQueries.mutation] */
    fun input(body: String?, name: String): String? = ((root(body)?.get("variables") as? JsonObject)?.get("input") as? JsonObject)?.text(name)

    private fun root(body: String?): JsonObject? = body?.let { runCatching { kotlinx.serialization.json.Json.parseToJsonElement(it).jsonObject }.getOrNull() }

    private fun comment(c: JsonObject): DraftComment? {
        fun side(vararg names: String) = names.firstNotNullOfOrNull { c.text(it) }?.let { s -> Side.entries.firstOrNull { it.name == s } }
        return DraftComment(
            path = c.text("path") ?: return null,
            line = c["line"]?.jsonPrimitive?.intOrNull ?: return null,
            side = side("side") ?: Side.RIGHT,
            startLine = (c["start_line"] ?: c["startLine"])?.jsonPrimitive?.intOrNull,
            startSide = side("start_side", "startSide"),
            body = c.text("body").orEmpty(),
        )
    }

    private const val COMMIT = "# commit "

    /** refused review -> draft again */
    fun draftOf(body: String?, repository: String, number: Int): ReviewDraft? {
        val root = root(body) ?: return null
        val query = root.text("query")
        if (query != null) {
            if (!query.startsWith(COMMIT)) return null
            val variables = root["variables"]?.jsonObject ?: return null
            val comments = variables.entries.filter { it.key != "s" }.mapNotNull { comment(it.value.jsonObject) }
            return ReviewDraft(repository, number, query.removePrefix(COMMIT).substringBefore('\n'), comments, variables["s"]?.jsonObject?.text("body").orEmpty())
        }
        val commit = root.text("commit_id") ?: return null
        val comments = root["comments"]?.jsonArray?.mapNotNull { (it as? JsonObject)?.let(::comment) }.orEmpty()
        return ReviewDraft(repository, number, commit, comments, root.text("body").orEmpty())
    }

    fun dismissal(reason: String): String = buildJsonObject { put("message", reason) }.toString()

    fun dismissalOf(body: String?): String? = root(body)?.text("message")

    /** POST or DELETE /requested_reviewers */
    fun reviewers(users: Collection<String>, teams: Collection<String>): String = buildJsonObject {
        put("reviewers", buildJsonArray { users.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        put("team_reviewers", buildJsonArray { teams.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
    }.toString()

    private fun JsonObject.text(name: String) = this[name]?.jsonPrimitive?.contentOrNull

    /** both kept, each comment with the commit it was written on */
    fun together(back: ReviewDraft, now: ReviewDraft?): ReviewDraft {
        if (now == null) return back
        fun pinned(d: ReviewDraft) = d.comments.map { it.copy(commitId = d.commitOf(it)) }
        return back.copy(comments = pinned(back) + pinned(now), summary = listOf(back.summary, now.summary).filter { it.isNotBlank() }.distinct().joinToString("\n\n"))
    }
}
