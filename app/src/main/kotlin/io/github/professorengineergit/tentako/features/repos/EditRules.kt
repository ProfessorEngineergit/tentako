package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.GitHubException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** a file as edited: LF only, no byte order mark. [encode] puts both back, so untouched lines stay byte for byte */
data class EditText(val text: String, val crlf: Boolean = false, val bom: Boolean = false) {
    fun encode(edited: String = text): ByteArray {
        // pasted text can bring its own CRLF
        val lines = if (crlf) edited.replace("\r\n", "\n").replace("\n", "\r\n") else edited
        return ((if (bom) BOM else "") + lines).toByteArray(Charsets.UTF_8)
    }

    companion object {
        private const val BOM = "\uFEFF"

        /** null when it can't be written back unchanged: other encodings, binary */
        fun decode(bytes: ByteArray): EditText? {
            if (bytes.any { it == 0.toByte() }) return null
            val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            val raw = runCatching { decoder.decode(ByteBuffer.wrap(bytes)).toString() }.getOrNull() ?: return null
            val bom = raw.startsWith(BOM)
            val text = raw.removePrefix(BOM)
            // mixed line endings stay as they are
            val breaks = text.count { it == '\n' }
            val pairs = text.indices.count { text[it] == '\r' && text.getOrNull(it + 1) == '\n' }
            val crlf = pairs > 0 && pairs == breaks && text.count { it == '\r' } == pairs
            return EditText(if (crlf) text.replace("\r\n", "\n") else text, crlf, bom)
        }
    }
}

/** the id git gives this content */
fun blobSha(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-1")
    digest.update("blob ${bytes.size}\u0000".toByteArray())
    return digest.digest(bytes).joinToString("") { "%02x".format(it) }
}

/** [base] = blob the edit started from, null if unknown. [other] = the version put aside after a conflict. [sent] = waiting commit */
@Serializable
data class EditDraft(val text: String, val base: String? = null, val name: String = "", val other: String? = null, val sent: String? = null) {
    fun store(): String = MARK + json.encodeToString(this)

    companion object {
        private const val MARK = "draft2:"
        private val json = Json { ignoreUnknownKeys = true }

        /** older drafts are the plain text, new files with the name on the first line */
        fun parse(stored: String, isNew: Boolean): EditDraft? = when {
            stored.isEmpty() -> null
            stored.startsWith(MARK) -> runCatching { json.decodeFromString<EditDraft>(stored.removePrefix(MARK)) }.getOrNull() ?: EditDraft(stored.removePrefix(MARK))
            isNew -> EditDraft(stored.substringAfter('\n', ""), name = stored.substringBefore('\n', ""))
            else -> EditDraft(stored)
        }
    }
}

enum class DraftState { NONE, SAME, CONFLICT }

/** what a kept draft means next to the file as it is on GitHub now */
fun draftState(draft: EditDraft?, remoteText: String, remoteSha: String): DraftState = when {
    draft == null -> DraftState.NONE
    // arrived already, or nothing was changed
    draft.text == remoteText && draft.other == null -> DraftState.NONE
    draft.base == remoteSha -> DraftState.SAME
    draft.text == remoteText -> DraftState.SAME
    else -> DraftState.CONFLICT
}

/** why GitHub refused a commit */
enum class CommitRefusal {
    CONFLICT, EXISTS, PROTECTED, OTHER;

    companion object {
        fun of(error: String): CommitRefusal {
            fun has(vararg parts: String) = parts.any { error.contains(it, ignoreCase = true) }
            return when {
                has("protected branch", "rule violation", "through a pull request", "protected ref") -> PROTECTED
                has("wasn't supplied", "already exists") -> EXISTS
                has("does not match", "but expected", "expected branch to point to", "not a fast forward", "GitHub answered 409") -> CONFLICT
                else -> OTHER
            }
        }
    }
}

/** state of branch and paths right before a commit */
data class CommitTarget(
    val repoId: String,
    /** tip of the branch or tag the edit started on */
    val head: String?,
    val isBranch: Boolean,
    val newBranchExists: Boolean,
    val source: GitEntry?,
    val targetExists: Boolean,
) {
    companion object {
        /** folders [target] lies in, without the file that moves away */
        fun parents(target: String, source: String?): List<String> {
            val parts = target.split('/').dropLast(1)
            return parts.indices.map { parts.take(it + 1).joinToString("/") }.filter { it != source }
        }

        fun parse(body: String, sourcePath: String?): CommitTarget {
            val repo = body.json().obj("data").obj("repository") ?: throw GitHubException(404, "Not Found")
            val entries = (repo.obj("folder")?.get("entries") as? JsonArray).orEmpty()
            val name = sourcePath?.substringAfterLast('/')
            val source = entries.firstOrNull { it.text("name") == name }?.let {
                fun int(key: String) = ((it as? JsonObject)?.get(key) as? JsonPrimitive)?.intOrNull ?: 0
                GitEntry(it.text("oid").orEmpty(), int("mode"), int("size"))
            }
            return CommitTarget(
                repoId = repo.text("id").orEmpty(),
                head = repo.obj("branch").obj("target").text("oid") ?: repo.obj("any").let { it.text("oid") ?: it.obj("target").text("oid") },
                isBranch = repo.obj("branch") != null,
                newBranchExists = repo.obj("fresh") != null,
                source = source,
                // a file where a folder would have to be counts as well
                targetExists = repo.obj("taken") != null || repo.keys.any { it.startsWith("parent") && repo.obj(it).text("__typename").let { t -> t != null && t != "Tree" } },
            )
        }
    }
}

data class GitEntry(val oid: String, val mode: Int, val size: Int = 0) {
    /** links and executables lose their mode in a commit through the API */
    val plain get() = mode == 33188 // 0100644
}

enum class CommitBlock { NO_BRANCH, NOT_A_BRANCH, BRANCH_EXISTS, TARGET_EXISTS, CHANGED, GONE, SPECIAL, TOO_LARGE }

object CommitRules {
    /** renaming [CommitTarget.source] on its branch */
    fun rename(t: CommitTarget): CommitBlock? = when {
        t.head == null -> CommitBlock.NO_BRANCH
        !t.isBranch -> CommitBlock.NOT_A_BRANCH
        t.source == null -> CommitBlock.GONE
        t.targetExists -> CommitBlock.TARGET_EXISTS
        !t.source.plain -> CommitBlock.SPECIAL
        t.source.size > ReposEdits.MAX_BYTES -> CommitBlock.TOO_LARGE
        else -> null
    }

    /** committing one file to a branch that is made for it. [base] null = the file is new */
    fun newBranch(t: CommitTarget, base: String?): CommitBlock? = when {
        t.head == null -> CommitBlock.NO_BRANCH
        t.newBranchExists -> CommitBlock.BRANCH_EXISTS
        base == null -> if (t.targetExists) CommitBlock.TARGET_EXISTS else null
        t.source == null -> CommitBlock.GONE
        t.source.oid != base -> CommitBlock.CHANGED
        !t.source.plain -> CommitBlock.SPECIAL
        else -> null
    }
}

private fun String.json(): JsonElement? = runCatching { Json.parseToJsonElement(this) }.getOrNull()
private fun JsonElement?.obj(key: String) = (this as? JsonObject)?.get(key) as? JsonObject
private fun JsonElement?.text(key: String) = ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.contentOrNull
