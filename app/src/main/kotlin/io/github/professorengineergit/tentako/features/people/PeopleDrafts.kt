package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** gives a text that was not sent back to the place it was written in */
internal object PeopleDrafts {
    val json = Json { ignoreUnknownKeys = true }

    fun gist(id: String?) = if (id == null) "gist:new" else "gist:edit:$id"
    fun sentGist(id: String) = "gist:sent:$id"
    fun comment(tag: String, replyTo: String?) = "$tag:${replyTo ?: "top"}"
    fun edit(tag: String, comment: String) = "$tag:edit:$comment"
    fun subject(key: String) = "$key:title"
    const val STATUS = "profile:status"
    const val PROFILE = "profile:edit"

    /** draft key -> text */
    fun of(item: Outbox.Pending): Map<String, String> {
        val tag = item.tag ?: return emptyMap()
        val mutation = OwnMutation.of(item.body)
        fun plain() = runCatching { GitHubApi.decoder.parseToJsonElement(item.body.orEmpty()) as JsonObject }.getOrNull()
        return when {
            mutation?.query == PeopleBodies.ADD_COMMENT -> mapOf(comment(tag, mutation["replyToId"]) to mutation["body"].orEmpty())
            mutation?.query == PeopleBodies.EDIT_COMMENT -> mapOf(edit(tag, mutation["commentId"].orEmpty()) to mutation["body"].orEmpty())
            mutation?.query == PeopleBodies.EDIT_DISCUSSION -> edit(tag, mutation["discussionId"].orEmpty()).let {
                mapOf(it to mutation["body"].orEmpty(), subject(it) to mutation["title"].orEmpty())
            }
            mutation?.query == PeopleBodies.CREATE_DISCUSSION -> {
                val prefix = "discussion:new:" + tag.removePrefix("discussion-create:")
                mapOf("$prefix:category" to mutation["categoryId"].orEmpty(), "$prefix:title" to mutation["title"].orEmpty(), "$prefix:body" to mutation["body"].orEmpty())
            }
            tag.startsWith("gist-comment:") && item.method == "POST" -> mapOf(tag to (plain()?.get("body") as? JsonPrimitive)?.content.orEmpty())
            tag.startsWith("gist-comment:") && item.method == "PATCH" -> mapOf(edit(tag, item.path.orEmpty().substringAfterLast('/')) to item.sentText().orEmpty())
            tag == "gist-create" -> plain()?.let { mapOf(gist(null) to json.encodeToString(newGist(it))) }.orEmpty()
            else -> emptyMap()
        }.filterValues { it.isNotBlank() }
    }

    private fun newGist(body: JsonObject) = GistDraft(
        (body["description"] as? JsonPrimitive)?.content.orEmpty(), (body["public"] as? JsonPrimitive)?.booleanOrNull ?: false,
        (body["files"] as? JsonObject).orEmpty().map { (name, file) -> DraftFile(name, ((file as? JsonObject)?.get("content") as? JsonPrimitive)?.content.orEmpty()) },
    )

    /** never over something written since */
    fun restore(item: Outbox.Pending) {
        val drafts = AppGraph.drafts
        of(item).forEach { (key, text) -> if (drafts.get(key).isBlank()) drafts.put(key, text) }
        val gist = item.tag?.takeIf { it.startsWith("gist-edit:") }?.removePrefix("gist-edit:") ?: return
        if (drafts.get(gist(gist)).isBlank()) drafts.put(gist(gist), drafts.get(sentGist(gist)))
        drafts.put(sentGist(gist), "")
    }
}
