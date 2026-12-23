package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.core.SavedFirst
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class FileComments(
    val threads: Map<Int, List<ReviewThread>> = emptyMap(),
    val drafts: Map<Int, List<DraftComment>> = emptyMap(),
    /** lines no longer in the current diff */
    val outdated: List<ReviewThread> = emptyList(),
    /** about the whole file */
    val onFile: List<ReviewThread> = emptyList(),
) {
    val anchored: Set<Int> = threads.keys + drafts.keys
    val count: Int get() = threads.values.sumOf { it.size } + outdated.size + onFile.size
}

data class FilesState(
    /** the version the diff on screen belongs to */
    val pull: PullInfo? = null,
    val files: Loaded<List<FileView>>? = null,
    /** pushed since; the diff waits for a tap */
    val newHead: String? = null,
    val threads: List<ReviewThread> = emptyList(),
    val meta: PullMeta? = null,
    /** comments or marks didn't load, "none" would be a lie */
    val partial: Boolean = false,
    val loading: Boolean = false,
    val failure: Failure? = null,
    val draft: ReviewDraft? = null,
    val localViewed: Map<String, String> = emptyMap(),
    val pending: List<Outbox.Pending> = emptyList(),
) {
    val head: String get() = pull?.headSha.orEmpty()

    fun viewed(file: FileChange): Boolean {
        val local = localViewed[file.filename]
        if (local != null) return local != PullsStore.UNVIEWED && (local.isEmpty() || local == file.sha.orEmpty())
        return meta?.viewed?.get(file.filename) == "VIEWED"
    }

    /** threads whose answer to resolve is still on its way */
    val resolving: Set<String> by lazy {
        pending.filter { PullsOutbox.change(it) == Change.RESOLVE && it.error == null }.mapNotNull { ReviewPayload.input(it.body, "threadId") }.toSet()
    }

    /** computed once per state, not on scroll */
    val comments: Map<String, FileComments> by lazy {
        val views = files?.value.orEmpty().associateBy { it.path }
        val threadsBy = threads.groupBy { it.root.path }
        val draftsBy = draft?.comments.orEmpty().filter { draft?.commitOf(it) == head }.groupBy { it.path }
        val out = HashMap<String, FileComments>()
        for (path in threadsBy.keys + draftsBy.keys) {
            val view = views[path] ?: continue
            val threadsHere = HashMap<Int, MutableList<ReviewThread>>()
            val outdated = ArrayList<ReviewThread>()
            val onFile = ArrayList<ReviewThread>()
            threadsBy[path]?.forEach { t ->
                val line = t.anchor?.let { Diff.place(view.hunks, it.side, it.line) }
                if (t.root.onFile) onFile += t
                else if (line == null || t.outdated) outdated += t
                else threadsHere.getOrPut(line.index) { ArrayList() } += t
            }
            val draftsHere = HashMap<Int, MutableList<DraftComment>>()
            draftsBy[path]?.forEach { d ->
                val line = Diff.place(view.hunks, d.side, d.line) ?: return@forEach
                draftsHere.getOrPut(line.index) { ArrayList() } += d
            }
            out[path] = FileComments(threadsHere, draftsHere, outdated, onFile)
        }
        out
    }

    /** pending comments no line of this diff shows */
    val strayDrafts: List<DraftComment> by lazy {
        if (files == null) return@lazy emptyList()
        val placed = comments.values.flatMap { c -> c.drafts.values.flatten() }.map { it.id }.toSet()
        draft?.comments.orEmpty().filter { it.id !in placed }
    }

    /** conversations on files the pull request no longer touches */
    val strayThreads: List<ReviewThread> by lazy {
        val paths = files?.value?.map { it.path }?.toSet() ?: return@lazy emptyList()
        threads.filter { it.root.path !in paths }
    }
}

class FilesModel(val repository: String, val number: Int) : ViewModel() {
    private val target = "$repository#$number"
    private val local = MutableStateFlow(FilesState())
    private var job: Job? = null
    private val demo get() = PullsData.demo

    // a rotation in the middle of a comment keeps it
    var selection by mutableStateOf<LineSelection?>(null)
    var composer by mutableStateOf<ComposerTarget?>(null)

    /** folds, scroll position and revealed lines survive rotation */
    var pane: DiffPaneState? = null
        private set

    /** viewed files start folded, like GitHub */
    fun pane(state: FilesState): DiffPaneState {
        val files = state.files?.value ?: return DiffPaneState()
        return pane ?: DiffPaneState(files.filter { state.viewed(it.file) }.map { it.path }.toSet()).also { pane = it }
    }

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
            var before = emptyMap<String, Outbox.Pending>()
            PullsOutbox.pending(target).collect { items ->
                val refused = items.filter { it.error != null }.map { it.id }.toSet()
                val now = items.filter { it.error == null }.associateBy { it.id }
                for ((id, item) in before) {
                    if (id in now) continue
                    val path = ReviewPayload.input(item.body, "path")
                    // GitHub's answer counts from here, also when it was no
                    if (PullsOutbox.change(item) == Change.VIEWED && path != null && now.values.none { ReviewPayload.input(it.body, "path") == path }) {
                        if (id !in refused) markLocally(path, "unmarkFileAsViewed" !in item.body.orEmpty())
                        PullsStore.dropViewed(repository, number, setOf(path))
                    }
                    if (PullsOutbox.change(item) == Change.RESOLVE && id in refused) setResolved(ReviewPayload.input(item.body, "threadId"), "unresolveReviewThread" in item.body.orEmpty())
                }
                val gone = before.values.filter { it.id !in now && it.id !in refused && PullsOutbox.change(it) in setOf(Change.COMMENT, Change.REPLY, Change.REVIEW) }
                if (gone.isNotEmpty() && !demo) loadTalk()
                before = now
            }
        }
    }

    private fun markLocally(path: String, viewed: Boolean) =
        local.update { s -> s.copy(meta = s.meta?.let { it.copy(viewed = it.viewed + (path to if (viewed) "VIEWED" else "UNVIEWED")) }) }

    private fun setResolved(threadId: String?, resolved: Boolean) {
        if (threadId == null) return
        local.update { s -> s.copy(threads = s.threads.map { if (it.threadId == threadId) it.copy(resolved = resolved) else it }) }
    }

    /**
     * [replace] false: looks whether anything is new, but a diff someone is reading stays until they ask for
     * the new one. The comments stay with it, theirs are the new diff's line numbers
     */
    fun load(refresh: Boolean, replace: Boolean = true) {
        job?.cancel()
        local.update { it.copy(loading = replace || it.files == null, failure = null) }
        job = viewModelScope.launch {
            try {
                if (!replace && local.value.files != null) {
                    val latest = PullsData.pull(repository, number, true).value
                    if (latest.headSha != local.value.head) {
                        local.update { it.copy(newHead = latest.headSha, loading = false) }
                        return@launch
                    }
                }
                val saved = !refresh && !demo && local.value.files == null && SavedFirst.fill({ PullsData.pull(repository, number, false) }) { fetch(false) }
                if (saved && local.value.files != null) {
                    // somebody may be reading already, a new diff waits until it is asked for
                    val latest = PullsData.pull(repository, number, false).value
                    if (latest.headSha != local.value.head) {
                        local.update { it.copy(newHead = latest.headSha) }
                        return@launch
                    }
                }
                fetch(refresh)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loading = false, failure = e.failure()) }
            }
        }
    }

    private suspend fun fetch(refresh: Boolean): Unit = coroutineScope {
        val comments = async { PullsData.quietly { PullsData.comments(repository, number, refresh).value } }
        val meta = async { PullsData.meta(repository, number)?.value }
        val loadingPull = async { PullsData.pull(repository, number, refresh).value }
        val files = PullsData.files(repository, number, refresh)
        var pull = loadingPull.await()
        // two answers, either can be an older copy. The files are what is read, so their head counts
        val head = PullLogic.headOf(files.value)
        if (head != null && head != pull.headSha) {
            if (!refresh && files.stale == null) {
                comments.cancel()
                meta.cancel()
                return@coroutineScope fetch(true)
            }
            pull = pull.copy(headSha = head)
        }
        val views = withContext(Dispatchers.Default) { files.value.map(::FileView) }
        val moved = local.value.head != pull.headSha
        val first = local.value.files == null
        if (first) {
            // the code first. The marks get a moment, they say what starts folded
            val early = withTimeoutOrNull(800) { meta.await() }
            local.update { it.copy(pull = pull, files = Loaded(views, files.fetchedAt, files.stale), meta = early) }
            if (early == null) launch {
                val seen = meta.await()?.viewed.orEmpty().filterValues { it == "VIEWED" }.keys
                pane?.let { it.collapsed += seen }
            }
        }
        val m = meta.await()
        val c = comments.await()
        local.update {
            it.copy(
                pull = pull, files = Loaded(views, files.fetchedAt, files.stale), meta = m ?: it.meta, newHead = null,
                threads = c?.let { list -> PullLogic.threads(list, m ?: it.meta) } ?: it.threads, loading = false,
                partial = c == null || (m == null && !AppGraph.session.guest),
            )
        }
        // its line numbers were the old diff's
        if (moved && !first) selection = null
        if (moved && !first) local.value.copy(localViewed = PullsStore.viewedFiles(repository, number)).let { now ->
            pane?.newHead(views.filter { now.viewed(it.file) }.map { it.path }.toSet())
        }
        PullsStore.setReadHead(repository, number, pull.headSha)
        placeDrafts()
    }

    /** only the conversations: ours was delivered, the diff is the same */
    private fun loadTalk() {
        viewModelScope.launch {
            val before = local.value
            val latest = PullsData.quietly { PullsData.pull(repository, number, true).value } ?: return@launch
            if (latest.headSha != before.head) {
                local.update { it.copy(newHead = latest.headSha) }
                return@launch
            }
            val comments = PullsData.quietly { PullsData.comments(repository, number, true).value }
            val meta = PullsData.meta(repository, number)?.value
            local.update { it.copy(threads = comments?.let { c -> PullLogic.threads(c, meta ?: it.meta) } ?: it.threads, meta = meta ?: it.meta, partial = comments == null) }
        }
    }

    /** pending comments follow their lines into the diff on screen */
    private fun placeDrafts() {
        val draft = PullsStore.review(repository, number) ?: return
        val views = local.value.files?.value ?: return
        val placed = DraftPlaces.move(draft, views, head)
        if (placed != draft) PullsStore.saveReview(placed, repository, number)
    }

    /** for the label on screen */
    val syncsViewed: Boolean get() = !demo && PullsSettings.value.syncViewed && local.value.meta != null

    fun setViewed(file: FileChange, viewed: Boolean) {
        PullsStore.setViewed(repository, number, file.filename, file.sha, viewed)
        val pull = local.value.pull ?: return
        if (syncsViewed && pull.nodeId.isNotEmpty()) {
            // only the last of several taps goes out
            AppGraph.outbox.state.value.filter { it.tag == PullsOutbox.tag(Change.VIEWED, target) && ReviewPayload.input(it.body, "path") == file.filename }
                .forEach { AppGraph.outbox.cancel(it.id) }
            PullsOutbox.mutation(Change.VIEWED, target, PullsQueries.viewed(pull.nodeId, file.filename, viewed))
        }
    }

    // The pending review

    private val head get() = local.value.head

    fun addDraft(target: ComposerTarget.New, body: String) = addDraft(
        DraftComment(
            path = target.path, line = target.anchor.line, side = target.anchor.side,
            startLine = target.anchor.startLine, startSide = target.anchor.startSide, body = body, commitId = target.commitId,
        ).let { c -> if (target.commitId == head) hunks(target.path)?.let { DraftPlaces.remember(c, it, head) } ?: c else c.copy(lines = target.lines.map { it.text }) },
    )

    fun addDraft(comment: DraftComment) {
        PullsStore.editReview(repository, number, comment.commitId ?: head) { d -> d.copy(comments = d.comments + comment) }
        placeDrafts()
    }

    private fun hunks(path: String) = local.value.files?.value?.firstOrNull { it.path == path }?.hunks

    fun editDraft(id: String, body: String) =
        PullsStore.editReview(repository, number, head) { d -> d.copy(comments = d.comments.map { if (it.id == id) it.copy(body = body) else it }) }

    fun deleteDraft(id: String) =
        PullsStore.editReview(repository, number, head) { d -> d.copy(comments = d.comments.filterNot { it.id == id }) }

    // sent immediately

    fun comment(target: ComposerTarget.New, body: String) {
        if (local.value.pull == null) return addDraft(target, body)
        if (demo) {
            addDemoComment(target.path, target.anchor, body, null)
            return
        }
        PullsOutbox.send(
            Change.COMMENT, this.target, "POST", "/repos/$repository/pulls/$number/comments",
            ReviewPayload.comment(target.commitId, target.path, target.anchor, body), idempotent = false, snack = R.string.snack_sending, onUndo = ::putBack,
        )
    }

    fun reply(thread: ReviewThread, body: String) {
        if (demo) {
            addDemoComment(thread.root.path, thread.anchor, body, thread.root.id)
            return
        }
        PullsOutbox.send(
            Change.REPLY, target, "POST", "/repos/$repository/pulls/$number/comments/${thread.root.id}/replies",
            ReviewPayload.reply(body), idempotent = false, snack = R.string.snack_sending, onUndo = ::putBack,
        )
    }

    fun resolve(thread: ReviewThread, resolve: Boolean) {
        if (thread.threadId != null && thread.threadId in state.value.resolving) return
        local.update { s -> s.copy(threads = s.threads.map { if (it.root.id == thread.root.id) it.copy(resolved = resolve) else it }) }
        if (demo || thread.threadId == null) return
        PullsOutbox.mutation(Change.RESOLVE, target, PullsQueries.resolve(thread.threadId, resolve))
    }

    fun discard(item: Outbox.Pending) {
        PullsOutbox.take(item)?.let(::putBack)
    }

    private fun putBack(item: Outbox.Pending) {
        PullsOutbox.putBack(item, repository, number)
        placeDrafts()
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
