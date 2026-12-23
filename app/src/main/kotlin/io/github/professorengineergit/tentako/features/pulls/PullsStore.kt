package io.github.professorengineergit.tentako.features.pulls

import android.content.Context
import androidx.core.content.edit
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Session
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** waits in the pending review until it's submitted */
@Serializable
data class DraftComment(
    val id: String = UUID.randomUUID().toString(),
    val path: String,
    val line: Int,
    val side: Side,
    val startLine: Int? = null,
    val startSide: Side? = null,
    val body: String,
    /** head of the diff it was written on. null = the review's */
    val commitId: String? = null,
    /** what the lines said, to find them again after a push */
    val lines: List<String>? = null,
    val before: String? = null,
    val after: String? = null,
) {
    val anchor: CommentAnchor get() = CommentAnchor(line, side, startLine, startSide)
}

/** device-only until sent */
@Serializable
data class ReviewDraft(
    val repository: String,
    val number: Int,
    /** head of the diff the review was started on */
    val commitId: String,
    val comments: List<DraftComment> = emptyList(),
    val summary: String = "",
) {
    fun commitOf(comment: DraftComment): String = comment.commitId ?: commitId

    /** comments that can't go out with a review of [commit]: their lines were never found there */
    fun stray(commit: String): List<DraftComment> = comments.filter { commitOf(it) != commit }
}

/** `<kind>:<login>|<owner/repo#1>`. '|' can be in neither a login nor a repository name */
internal object StoreKeys {
    fun of(kind: String, account: String, key: String) = "$kind$account|$key"

    /** null if it's another kind or another account's */
    fun parse(kind: String, account: String, stored: String): String? =
        stored.removePrefix("$kind$account|").takeIf { it != stored }

    /** before there were accounts here, or before the login was known: old name -> new name */
    fun adopt(stored: Collection<String>, kinds: List<String>, account: String, unknown: String): Map<String, String> = buildMap {
        for (name in stored) {
            val kind = kinds.firstOrNull { name.startsWith(it) } ?: continue
            val rest = name.removePrefix(kind)
            val key = when {
                '|' !in rest -> rest
                account != unknown && rest.startsWith("$unknown|") -> rest.substringAfter('|')
                else -> continue
            }
            val target = of(kind, account, key)
            if (target !in stored) put(name, target)
        }
    }
}

/** pending reviews, viewed files, branches to delete after merge. Per account, survives app restarts */
object PullsStore {
    private val prefs by lazy { AppGraph.context.getSharedPreferences("pulls_store", Context.MODE_PRIVATE) }
    private val json = Json { ignoreUnknownKeys = true }

    internal val account: String
        get() = AppGraph.session.let { if (it.demo) DEMO else if (it.guest) GUEST else it.active.value ?: Session.UNKNOWN }

    private val reviewFlow by lazy { MutableStateFlow(readAll()) }
    /** of the active account */
    val reviews: StateFlow<Map<String, ReviewDraft>> get() = reviewFlow.asStateFlow()

    fun key(repository: String, number: Int) = "$repository#$number"

    private fun name(kind: String, key: String) = StoreKeys.of(kind, account, key)

    private fun readAll(): Map<String, ReviewDraft> {
        val me = account
        if (AppGraph.session.state.value == Session.Kind.ACCOUNT) {
            val moves = StoreKeys.adopt(prefs.all.keys, listOf(REVIEW, VIEWED, DELETE), me, Session.UNKNOWN)
            if (moves.isNotEmpty()) prefs.edit {
                moves.forEach { (from, to) -> putString(to, prefs.getString(from, null)); remove(from) }
            }
        }
        return prefs.all.keys.mapNotNull { stored ->
            val key = StoreKeys.parse(REVIEW, me, stored) ?: return@mapNotNull null
            decode(prefs.getString(stored, null))?.let { key to it }
        }.toMap()
    }

    fun review(repository: String, number: Int): ReviewDraft? = reviewFlow.value[key(repository, number)]

    fun saveReview(draft: ReviewDraft?, repository: String, number: Int) {
        val k = key(repository, number)
        val empty = draft == null || (draft.comments.isEmpty() && draft.summary.isBlank())
        reviewFlow.value = if (empty) reviewFlow.value - k else reviewFlow.value + (k to draft!!)
        prefs.edit { if (empty) remove(name(REVIEW, k)) else putString(name(REVIEW, k), json.encodeToString(draft!!)) }
    }

    fun editReview(repository: String, number: Int, headSha: String, change: (ReviewDraft) -> ReviewDraft) {
        val before = review(repository, number) ?: ReviewDraft(repository, number, headSha)
        saveReview(change(before), repository, number)
    }

    fun encode(draft: ReviewDraft): String = json.encodeToString(draft)
    fun decode(text: String?): ReviewDraft? = text?.let { runCatching { json.decodeFromString<ReviewDraft>(it) }.getOrNull() }

    /** head of the diff last read here; an approval is for that one, not for whatever was pushed since */
    fun readHead(repository: String, number: Int): String? = prefs.getString(name(READ, key(repository, number)), null)

    fun setReadHead(repository: String, number: Int, sha: String) = prefs.edit { putString(name(READ, key(repository, number)), sha) }

    // path -> blob SHA when marked; a later change un-marks it, like GitHub

    private val viewedFlow = MutableStateFlow<Map<String, Map<String, String>>>(emptyMap())
    val viewed: StateFlow<Map<String, Map<String, String>>> get() = viewedFlow.asStateFlow()

    fun viewedFiles(repository: String, number: Int): Map<String, String> {
        val k = key(repository, number)
        viewedFlow.value[k]?.let { return it }
        // moves entries from before accounts first
        reviewFlow.value
        val stored = prefs.getString(name(VIEWED, k), null)?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() }.orEmpty()
        viewedFlow.value = viewedFlow.value + (k to stored)
        return stored
    }

    /** [UNVIEWED] when un-marked here (beats GitHub's mark) */
    fun setViewed(repository: String, number: Int, path: String, sha: String?, viewed: Boolean) =
        saveViewed(repository, number, viewedFiles(repository, number) + (path to if (viewed) sha.orEmpty() else UNVIEWED))

    /** GitHub's own mark counts again */
    fun dropViewed(repository: String, number: Int, paths: Set<String>) {
        val before = viewedFiles(repository, number)
        if (paths.any { it in before }) saveViewed(repository, number, before - paths)
    }

    private fun saveViewed(repository: String, number: Int, next: Map<String, String>) {
        val k = key(repository, number)
        viewedFlow.value = viewedFlow.value + (k to next)
        prefs.edit { if (next.isEmpty()) remove(name(VIEWED, k)) else putString(name(VIEWED, k), json.encodeToString(next)) }
    }

    // by PR: "owner/repo:branch"

    fun deleteAfterMerge(repository: String, number: Int): String? = prefs.getString(name(DELETE, key(repository, number)), null)

    fun setDeleteAfterMerge(repository: String, number: Int, target: String?) = prefs.edit {
        val k = name(DELETE, key(repository, number))
        if (target == null) remove(k) else putString(k, target)
    }

    // pull requests on their way, by outbox id

    fun creating(): List<CreateWaiting> = prefs.all.filterKeys { StoreKeys.parse(CREATE, account, it) != null }.values
        .mapNotNull { v -> runCatching { json.decodeFromString<CreateWaiting>(v as String) }.getOrNull() }

    fun saveCreating(waiting: CreateWaiting) = prefs.edit { putString(name(CREATE, waiting.id), json.encodeToString(waiting)) }

    fun dropCreating(id: String) = prefs.edit { remove(name(CREATE, id)) }

    /** another account took over: only what was loaded goes, everyone's drafts stay on the phone */
    fun clear() {
        viewedFlow.value = emptyMap()
        reviewFlow.value = readAll()
    }

    /** sign-out: nothing of [login] stays. null = the one whose name was never known */
    fun forget(login: String?) {
        val who = login ?: Session.UNKNOWN
        prefs.edit { prefs.all.keys.filter { it.substringBefore('|').substringAfter(':') == who && '|' in it }.forEach(::remove) }
        DiffResume.forget(who)
        clear()
    }

    const val UNVIEWED = "-"
    private const val REVIEW = "review:"
    private const val VIEWED = "viewed:"
    private const val DELETE = "delete:"
    private const val READ = "read:"
    private const val CREATE = "create:"
    // no valid logins
    private const val DEMO = "*demo"
    private const val GUEST = "*guest"
}
