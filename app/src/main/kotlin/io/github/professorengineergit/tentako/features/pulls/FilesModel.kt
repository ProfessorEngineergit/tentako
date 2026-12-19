package io.github.professorengineergit.tentako.features.pulls

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class FileComments(
    val threads: Map<Int, List<ReviewThread>> = emptyMap(),
    val drafts: Map<Int, List<DraftComment>> = emptyMap(),
    /** lines no longer in the current diff */
    val outdated: List<ReviewThread> = emptyList(),
) {
    val anchored: Set<Int> get() = threads.keys + drafts.keys
}

data class FilesState(
    val pull: PullInfo? = null,
    val files: Loaded<List<FileView>>? = null,
    val threads: List<ReviewThread> = emptyList(),
    val meta: PullMeta? = null,
    val loading: Boolean = false,
    val failure: Failure? = null,
    val draft: ReviewDraft? = null,
    val localViewed: Map<String, String> = emptyMap(),
    val pending: List<Outbox.Pending> = emptyList(),
) {
    fun viewed(file: FileChange): Boolean {
        val local = localViewed[file.filename]
        if (local != null) return local != PullsStore.UNVIEWED && (local.isEmpty() || local == file.sha.orEmpty())
        return meta?.viewed?.get(file.filename) == "VIEWED"
    }

    /** computed once per state, not on scroll */
    val comments: Map<String, FileComments> by lazy {
        val views = files?.value.orEmpty().associateBy { it.path }
        val out = HashMap<String, FileComments>()
        for (view in views.values) {
            val threadsHere = HashMap<Int, MutableList<ReviewThread>>()
            val outdated = ArrayList<ReviewThread>()
            threads.filter { it.root.path == view.path }.forEach { t ->
                val line = t.anchor?.let { Diff.place(view.hunks, it.side, it.line) }
                if (line == null || t.outdated) outdated += t else threadsHere.getOrPut(line.index) { ArrayList() } += t
            }
            val draftsHere = HashMap<Int, MutableList<DraftComment>>()
            draft?.comments?.filter { it.path == view.path }?.forEach { d ->
                val line = Diff.place(view.hunks, d.side, d.line) ?: return@forEach
                draftsHere.getOrPut(line.index) { ArrayList() } += d
            }
            if (threadsHere.isNotEmpty() || draftsHere.isNotEmpty() || outdated.isNotEmpty()) out[view.path] = FileComments(threadsHere, draftsHere, outdated)
        }
        out
    }
}

class FilesModel(val repository: String, val number: Int) : ViewModel() {
    private val target = "$repository#$number"
    private val local = MutableStateFlow(FilesState())
    private var job: Job? = null
    private val demo get() = PullsData.demo

    val state: StateFlow<FilesState> = combine(local, PullsStore.reviews, PullsStore.viewed, PullsOutbox.pending(target)) { l, drafts, viewed, pending ->
        l.copy(
            draft = drafts[PullsStore.key(repository, number)],
            localViewed = viewed[PullsStore.key(repository, number)].orEmpty(),
            pending = pending.filter { PullsOutbox.change(it) in setOf(Change.COMMENT, Change.REPLY, Change.RESOLVE, Change.VIEWED, Change.REVIEW) },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, FilesState())

    init {
        PullsStore.viewedFiles(repository, number)
        load(false)
        viewModelScope.launch {
            var before = emptySet<String>()
            PullsOutbox.pending(target).collect { items ->
                val now = items.filter { it.error == null && PullsOutbox.change(it) != Change.VIEWED }.map { it.id }.toSet()
                if ((before - now).isNotEmpty() && !demo) load(true)
                before = now
            }
        }
    }

    fun load(refresh: Boolean) {
        job?.cancel()
        local.update { it.copy(loading = true, failure = null) }
        job = viewModelScope.launch {
            try {
                val comments = async { runCatching { PullsData.comments(repository, number, refresh).value }.getOrNull() }
                val meta = async { PullsData.meta(repository, number)?.value }
                val pull = PullsData.pull(repository, number, refresh).value
                val files = PullsData.files(repository, number, refresh)
                val views = withContext(Dispatchers.Default) { files.value.map(::FileView) }
                val m = meta.await()
                val c = comments.await()
                local.update {
                    it.copy(
                        pull = pull, files = Loaded(views, files.fetchedAt, files.stale), meta = m ?: it.meta,
                        threads = c?.let { list -> PullLogic.threads(list, m ?: it.meta) } ?: it.threads, loading = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loading = false, failure = e.failure()) }
            }
        }
    }

    /** for the label on screen */
    val syncsViewed: Boolean get() = !demo && PullsSettings.value.syncViewed && local.value.meta != null

    fun setViewed(file: FileChange, viewed: Boolean) {
        PullsStore.setViewed(repository, number, file.filename, file.sha, viewed)
        val pull = local.value.pull ?: return
        if (syncsViewed && pull.nodeId.isNotEmpty()) {
            PullsOutbox.mutation(Change.VIEWED, target, PullsQueries.viewed(pull.nodeId, file.filename, viewed))
        }
    }

    // The pending review

    private val head get() = local.value.pull?.headSha.orEmpty()

    fun addDraft(path: String, anchor: CommentAnchor, body: String) =
        PullsStore.editReview(repository, number, head) { d ->
            d.copy(comments = d.comments + DraftComment(path = path, line = anchor.line, side = anchor.side, startLine = anchor.startLine, startSide = anchor.startSide, body = body))
        }

    fun editDraft(id: String, body: String) =
        PullsStore.editReview(repository, number, head) { d -> d.copy(comments = d.comments.map { if (it.id == id) it.copy(body = body) else it }) }

    fun deleteDraft(id: String) =
        PullsStore.editReview(repository, number, head) { d -> d.copy(comments = d.comments.filterNot { it.id == id }) }

    // sent immediately

    fun comment(path: String, anchor: CommentAnchor, body: String, onUndo: (String) -> Unit) {
        val pull = local.value.pull ?: return
        if (demo) {
            addDemoComment(path, anchor, body, null)
            return
        }
        PullsOutbox.send(
            Change.COMMENT, target, "POST", "/repos/$repository/pulls/$number/comments",
            ReviewPayload.comment(pull.headSha, path, anchor, body), idempotent = false, snack = R.string.snack_sending,
        ) { onUndo(body) }
    }

    fun reply(thread: ReviewThread, body: String, onUndo: (String) -> Unit) {
        if (demo) {
            addDemoComment(thread.root.path, thread.anchor, body, thread.root.id)
            return
        }
        PullsOutbox.send(
            Change.REPLY, target, "POST", "/repos/$repository/pulls/$number/comments/${thread.root.id}/replies",
            ReviewPayload.reply(body), idempotent = false, snack = R.string.snack_sending,
        ) { onUndo(body) }
    }

    fun resolve(thread: ReviewThread, resolve: Boolean) {
        local.update { s -> s.copy(threads = s.threads.map { if (it.root.id == thread.root.id) it.copy(resolved = resolve) else it }) }
        if (demo || thread.threadId == null) return
        PullsOutbox.mutation(Change.RESOLVE, target, PullsQueries.resolve(thread.threadId, resolve))
    }

    fun discard(item: Outbox.Pending) {
        AppGraph.outbox.cancel(item.id)
        if (PullsOutbox.change(item) == Change.REVIEW) {
            val back = ReviewPayload.draftOf(item.body, repository, number) ?: return
            val now = PullsStore.review(repository, number)
            PullsStore.saveReview(back.copy(comments = back.comments + now?.comments.orEmpty()), repository, number)
        }
    }

    private fun addDemoComment(path: String, anchor: CommentAnchor?, body: String, replyTo: Long?) {
        val comment = ReviewComment(
            id = System.nanoTime(), nodeId = "", path = path, line = anchor?.line, originalLine = anchor?.line, startLine = anchor?.startLine,
            side = anchor?.side ?: Side.RIGHT, startSide = anchor?.startSide, body = body, author = "you", createdAt = System.currentTimeMillis(),
            inReplyTo = replyTo, diffHunk = "", htmlUrl = "",
        )
        local.update { s ->
            val all = s.threads.flatMap { it.comments } + comment
            s.copy(threads = PullLogic.threads(all, s.meta).map { t -> s.threads.firstOrNull { it.root.id == t.root.id }?.let { t.copy(resolved = it.resolved) } ?: t })
        }
    }
}
