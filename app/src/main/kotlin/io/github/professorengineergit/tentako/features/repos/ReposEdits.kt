package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import java.util.Base64
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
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

    fun tag(repo: String, path: String) = "repos:file:$repo:$path"

    fun draftKey(repo: String, ref: String, path: String, isNew: Boolean) = "repos:${if (isNew) "new" else "edit"}:$repo@$ref:$path"

    /** [base] = blob the edit started from, null for a new file. GitHub refuses when the file is another one by now */
    fun commitFile(repo: String, branch: String, path: String, bytes: ByteArray, base: String?, message: String): Outbox.Pending? {
        if (demo()) return null
        val body = buildJsonObject {
            put("message", message)
            put("content", Base64.getEncoder().encodeToString(bytes))
            put("branch", branch)
            if (base != null) put("sha", base)
        }.toString()
        val pending = graph.outbox.add(
            Outbox.Kind.REQUEST, undoMillis, method = "PUT", path = "/repos/$repo/contents/${RepoPaths.encodePath(path)}",
            body = body, idempotent = false, tag = tag(repo, path),
        )
        undoSnack(R.string.repos_snack_committing, pending.id, path.substringAfterLast('/'))
        return pending
    }

    /** branch and commit in one request, so an undo or a refusal never leaves half of it. the commit only goes on top of [from] */
    fun commitToNewBranch(repo: String, repoId: String, from: String, newBranch: String, path: String, bytes: ByteArray, message: String): Outbox.Pending? {
        if (demo()) return null
        val pending = graph.outbox.add(
            Outbox.Kind.REQUEST, undoMillis, method = "POST", path = "/graphql",
            body = newBranchBody(repo, repoId, from, newBranch, message, listOf(path to bytes)),
            idempotent = false, tag = tag(repo, path),
        )
        undoSnack(R.string.repos_snack_committing, pending.id, path.substringAfterLast('/'))
        return pending
    }

    private fun demo(): Boolean = graph.session.demo.also { if (it) Snacks.show(Snack(R.string.repos_demo_not_sent)) }

    /** true once GitHub has it, false when it was taken back or discarded. waits while it is pending or refused */
    suspend fun delivered(id: String): Boolean {
        graph.outbox.state.first { items -> items.none { it.id == id } }
        return withTimeoutOrNull(400) { Freshness.recent.first { sent -> sent.any { it.item.id == id } } } != null
    }

    /** one commit via `createCommitOnBranch`. [head] must still be the tip, so nothing pushed in between gets overwritten */
    fun commitChanges(
        repo: String, branch: String, head: String, message: String,
        additions: List<Pair<String, ByteArray>>, deletions: List<String>, undoText: Int, arg: String,
    ): Outbox.Pending? {
        if (demo()) return null
        val pending = graph.outbox.add(
            Outbox.Kind.REQUEST, undoMillis, method = "POST", path = "/graphql",
            body = commitBody(repo, branch, head, message, additions, deletions),
            idempotent = false, tag = tag(repo, (additions.map { it.first } + deletions).firstOrNull().orEmpty()),
        )
        undoSnack(undoText, pending.id, arg)
        return pending
    }

    internal fun commitBody(
        repo: String, branch: String, head: String, message: String,
        additions: List<Pair<String, ByteArray>>, deletions: List<String>,
    ): String = buildJsonObject {
        put("query", "mutation(\$input: CreateCommitOnBranchInput!) { createCommitOnBranch(input: \$input) { commit { oid } } }")
        putJsonObject("variables") { put("input", commitInput(repo, branch, head, message, additions, deletions)) }
    }.toString()

    internal fun newBranchBody(repo: String, repoId: String, from: String, branch: String, message: String, additions: List<Pair<String, ByteArray>>): String = buildJsonObject {
        put(
            "query", "mutation(\$ref: CreateRefInput!, \$input: CreateCommitOnBranchInput!) { " +
                "createRef(input: \$ref) { ref { name } } createCommitOnBranch(input: \$input) { commit { oid } } }",
        )
        putJsonObject("variables") {
            putJsonObject("ref") { put("repositoryId", repoId); put("name", "refs/heads/$branch"); put("oid", from) }
            put("input", commitInput(repo, branch, from, message, additions, emptyList()))
        }
    }.toString()

    private fun commitInput(
        repo: String, branch: String, head: String, message: String,
        additions: List<Pair<String, ByteArray>>, deletions: List<String>,
    ) = buildJsonObject {
        val rest = message.substringAfter('\n', "").trim()
        putJsonObject("branch") { put("repositoryNameWithOwner", repo); put("branchName", branch) }
        putJsonObject("message") { put("headline", message.substringBefore('\n').trim()); if (rest.isNotEmpty()) put("body", rest) }
        put("expectedHeadOid", head)
        putJsonObject("fileChanges") {
            if (additions.isNotEmpty()) putJsonArray("additions") {
                additions.forEach { (path, bytes) -> addJsonObject { put("path", path); put("contents", Base64.getEncoder().encodeToString(bytes)) } }
            }
            if (deletions.isNotEmpty()) putJsonArray("deletions") { deletions.forEach { addJsonObject { put("path", it) } } }
        }
    }

    fun deleteFile(repo: String, branch: String, path: String, sha: String) {
        if (demo()) return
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
        undoSnack(R.string.repos_snack_deleting, pending.id, name)
    }

    fun compareUrl(repo: String, base: String, branch: String) =
        "${Hosts.web}/$repo/compare/${RepoPaths.encodePath(base)}...${RepoPaths.encodePath(branch)}?expand=1"

    private fun undoSnack(text: Int, id: String, arg: String) {
        Snacks.show(
            Snack(text, listOf(arg), action = if (undoMillis > 0) R.string.undo else null) {
                if (graph.outbox.cancel(id) == null) Snacks.show(Snack(R.string.too_late_to_undo))
            },
        )
    }

    fun blockText(block: CommitBlock): Int = when (block) {
        CommitBlock.NO_BRANCH -> R.string.repos_block_no_branch
        CommitBlock.NOT_A_BRANCH -> R.string.repos_block_not_branch
        CommitBlock.BRANCH_EXISTS -> R.string.repos_block_branch_exists
        CommitBlock.TARGET_EXISTS -> R.string.repos_block_target_exists
        CommitBlock.CHANGED -> R.string.repos_conflict
        CommitBlock.GONE -> R.string.repos_block_gone
        CommitBlock.SPECIAL -> R.string.repos_block_special
        CommitBlock.TOO_LARGE -> R.string.repos_too_large_to_commit
    }
}
