package io.github.professorengineergit.tentako.features.pulls

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** saved as a draft while typing */
@Serializable
data class NewPull(
    val base: String = "",
    val head: String = "",
    val title: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val reviewers: Set<String> = emptySet(),
    val labels: Set<String> = emptySet(),
    /** so a new comparison doesn't overwrite a typed title */
    val titleEdited: Boolean = false,
    /** repository it goes to: a fork's pull requests usually go to the original. Empty = not chosen */
    val into: String = "",
)

/** a pull request on its way. Reviewers and labels can only follow once it has a number, maybe after a restart */
@Serializable
data class CreateWaiting(
    /** of the outbox item */
    val id: String,
    val draftKey: String,
    val into: String,
    /** as GitHub knows it, "user:branch" from a fork */
    val head: String,
    val form: NewPull,
    val since: Long,
)

data class PullStub(val number: Int, val author: String, val createdAt: Long)

/** [from] is the repository the screen was opened for, where the head branch lives */
object CreateLogic {
    /** one draft per branch a link asked for */
    fun draftKey(from: String, head: String?) = "pulls:new:$from" + head?.let { ":$it" }.orEmpty()

    /** into the original, like github.com, unless a link names a branch of the fork itself */
    fun target(form: NewPull, repo: RepoInfo?, from: String, base: String?): String = when {
        form.into.isNotEmpty() && (form.into == from || form.into == repo?.parent) -> form.into
        repo?.parent != null && base == null -> repo.parent
        else -> from
    }

    fun valid(form: NewPull, from: String): Boolean = form.title.isNotBlank() && branches(form, from)

    /** the same name on both sides is fine across a fork */
    fun branches(form: NewPull, from: String): Boolean = PullsRoutes.isBranch(form.base) && ':' !in form.base && PullsRoutes.isBranch(form.head) &&
        (form.into.isNotEmpty() && form.into != from || form.base != form.head)

    fun head(form: NewPull, from: String): String =
        if (form.into.isEmpty() || form.into == from || ':' in form.head) form.head else from.substringBefore('/') + ":" + form.head

    /** a fork next to its original: the owner alone doesn't say which one */
    fun headRepo(form: NewPull, from: String): String? = from.substringAfter('/').takeIf {
        form.into.isNotEmpty() && form.into != from && form.into.substringBefore('/') == from.substringBefore('/') && ':' !in form.head
    }

    fun body(form: NewPull, from: String): String = buildJsonObject {
        put("title", form.title.trim())
        put("head", head(form, from))
        headRepo(form, from)?.let { put("head_repo", it) }
        put("base", form.base)
        put("body", form.body)
        put("draft", form.draft)
    }.toString()

    /** ours among those for the same branches. An older one was there before, then ours was never sent */
    fun made(pulls: List<PullStub>, me: String?, since: Long): Int? =
        pulls.filter { it.createdAt >= since - 60_000 && (me == null || it.author.equals(me, ignoreCase = true)) }.maxByOrNull { it.createdAt }?.number
}
