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

    /** POST /repos/{o}/{r}/pulls/{n}/reviews */
    fun review(draft: ReviewDraft, event: ReviewEvent, summary: String): String = buildJsonObject {
        put("commit_id", draft.commitId)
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

    /** refused review -> draft again */
    fun draftOf(body: String?, repository: String, number: Int): ReviewDraft? {
        val root = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(body ?: return null).jsonObject }.getOrNull() ?: return null
        val commit = root.text("commit_id") ?: return null
        val comments = root["comments"]?.jsonArray?.mapNotNull { element ->
            val c = element as? JsonObject ?: return@mapNotNull null
            DraftComment(
                path = c.text("path") ?: return@mapNotNull null,
                line = c["line"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null,
                side = c.text("side")?.let { s -> Side.entries.firstOrNull { it.name == s } } ?: Side.RIGHT,
                startLine = c["start_line"]?.jsonPrimitive?.intOrNull,
                startSide = c.text("start_side")?.let { s -> Side.entries.firstOrNull { it.name == s } },
                body = c.text("body").orEmpty(),
            )
        }.orEmpty()
        return ReviewDraft(repository, number, commit, comments, root.text("body").orEmpty())
    }

    /** POST or DELETE /requested_reviewers */
    fun reviewers(users: Collection<String>, teams: Collection<String>): String = buildJsonObject {
        put("reviewers", buildJsonArray { users.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        put("team_reviewers", buildJsonArray { teams.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
    }.toString()

    private fun JsonObject.text(name: String) = this[name]?.jsonPrimitive?.contentOrNull
}
