package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import java.util.Base64
import java.util.Collections
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** contents API, one commit per change, via the outbox. Never auto-resent (GitHub would 409 on the same base anyway) */
object ReposEdits {
    /** contents API limit, bigger needs real git */
    const val MAX_BYTES = 1_000_000

    private val graph get() = AppGraph
    private val undoMillis get() = graph.settings.value.undoSeconds * 1000L
    /** undone via snackbar, to tell "undone" from "sent" */
    val undone: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    fun tag(repo: String, path: String) = "repos:file:$repo:$path"

    fun draftKey(repo: String, ref: String, path: String, isNew: Boolean) = "repos:${if (isNew) "new" else "edit"}:$repo@$ref:$path"

    /** [sha] = blob the edit started from, null for a new file. With [newBranch], branches off [fromSha] first */
    fun commitFile(
        repo: String, branch: String, path: String, bytes: ByteArray, sha: String?, message: String,
        newBranch: String? = null, fromSha: String? = null, main: MainViewModel? = null, undoText: Int = R.string.repos_snack_committing,
    ): Outbox.Pending? {
        if (graph.session.demo) {
            Snacks.show(Snack(R.string.repos_demo_not_sent))
            return null
        }
        val target = newBranch ?: branch
        val ids = mutableListOf<String>()
        if (newBranch != null && fromSha != null) {
            val body = buildJsonObject { put("ref", "refs/heads/$newBranch"); put("sha", fromSha) }.toString()
            ids += graph.outbox.add(
                Outbox.Kind.REQUEST, undoMillis, method = "POST", path = "/repos/$repo/git/refs", body = body,
                idempotent = false, tag = ReposActions.branchTag(repo),
            ).id
        }
        val body = buildJsonObject {
            put("message", message)
            put("content", Base64.getEncoder().encodeToString(bytes))
            put("branch", target)
            if (sha != null) put("sha", sha)
        }.toString()
        val pending = graph.outbox.add(
            Outbox.Kind.REQUEST, undoMillis, method = "PUT", path = "/repos/$repo/contents/${RepoPaths.encodePath(path)}",
            body = body, idempotent = false, tag = tag(repo, path),
        )
        ids += pending.id
        undoSnack(undoText, ids, path.substringAfterLast('/'))
        if (newBranch != null && main != null) offerPullRequest(repo, branch, newBranch, pending.id, main)
        return pending
    }

    /** one commit via `createCommitOnBranch`. [head] must still be the tip, so nothing pushed in between gets overwritten */
    fun commitChanges(
        repo: String, branch: String, head: String, message: String,
        additions: List<Pair<String, ByteArray>>, deletions: List<String>, undoText: Int, arg: String,
    ): Outbox.Pending? {
        if (graph.session.demo) {
            Snacks.show(Snack(R.string.repos_demo_not_sent))
            return null
        }
        val pending = graph.outbox.add(
            Outbox.Kind.REQUEST, undoMillis, method = "POST", path = "/graphql",
            body = commitBody(repo, branch, head, message, additions, deletions),
            idempotent = false, tag = tag(repo, (additions.map { it.first } + deletions).firstOrNull().orEmpty()),
        )
        undoSnack(undoText, listOf(pending.id), arg)
        return pending
    }

    internal fun commitBody(
        repo: String, branch: String, head: String, message: String,
        additions: List<Pair<String, ByteArray>>, deletions: List<String>,
    ): String {
        val headline = message.substringBefore('\n').trim()
        val rest = message.substringAfter('\n', "").trim()
        val input = buildJsonObject {
            putJsonObject("branch") { put("repositoryNameWithOwner", repo); put("branchName", branch) }
            putJsonObject("message") { put("headline", headline); if (rest.isNotEmpty()) put("body", rest) }
            put("expectedHeadOid", head)
            putJsonObject("fileChanges") {
                if (additions.isNotEmpty()) putJsonArray("additions") {
                    additions.forEach { (path, bytes) -> addJsonObject { put("path", path); put("contents", Base64.getEncoder().encodeToString(bytes)) } }
                }
                if (deletions.isNotEmpty()) putJsonArray("deletions") { deletions.forEach { addJsonObject { put("path", it) } } }
            }
        }
        return buildJsonObject {
            put("query", "mutation(\$input: CreateCommitOnBranchInput!) { createCommitOnBranch(input: \$input) { commit { oid } } }")
            putJsonObject("variables") { put("input", input) }
        }.toString()
    }

    fun deleteFile(repo: String, branch: String, path: String, sha: String) {
        if (graph.session.demo) {
            Snacks.show(Snack(R.string.repos_demo_not_sent))
            return
        }
        val name = path.substringAfterLast('/')
        val body = buildJsonObject {
            put("message", "Delete $name")
            put("sha", sha)
            put("branch", branch)
        }.toString()
        val pending = graph.outbox.add(
            Outbox.Kind.REQUEST, undoMillis, method = "DELETE", path = "/repos/$repo/contents/${RepoPaths.encodePath(path)}",
            body = body, idempotent = false, tag = tag(repo, path),
        )
        undoSnack(R.string.repos_snack_deleting, listOf(pending.id), name)
    }

    /** offers a PR once the commit on the new branch landed */
    private fun offerPullRequest(repo: String, base: String, branch: String, id: String, main: MainViewModel) {
        graph.scope.launch {
            val gone = graph.outbox.state.first { items -> items.none { it.id == id && it.error == null } }
            if (gone.any { it.id == id } || id in undone) return@launch
            val compare = "https://github.com/$repo/compare/${RepoPaths.encodePath(base)}...${RepoPaths.encodePath(branch)}?expand=1"
            Snacks.show(Snack(R.string.repos_committed_branch, listOf(branch), R.string.repos_open_pull_request) { main.openLink(compare) })
        }
    }

    private fun undoSnack(text: Int, ids: List<String>, arg: String) {
        Snacks.show(
            Snack(text, listOf(arg), action = if (undoMillis > 0) R.string.undo else null) {
                val cancelled = ids.mapNotNull { graph.outbox.cancel(it) }
                if (cancelled.isEmpty()) Snacks.show(Snack(R.string.too_late_to_undo)) else undone += ids
            },
        )
    }

    /** file changed since it was opened */
    fun isConflict(error: String?): Boolean = error != null &&
        (error.contains("does not match", ignoreCase = true) || error.contains("409") || error.contains("conflict", ignoreCase = true))
}
