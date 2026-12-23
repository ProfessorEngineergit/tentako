package io.github.professorengineergit.tentako.features.pulls

import kotlinx.coroutines.coroutineScope
import io.github.professorengineergit.tentako.core.SavedFirst
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class MergeQueueInfo(val inQueue: Boolean, val position: Int?)

data class PullState(
    val pull: Loaded<PullInfo>? = null,
    val repo: RepoInfo? = null,
    val reviews: List<ReviewInfo> = emptyList(),
    val checks: List<CheckItem>? = null,
    val viewer: String? = null,
    val loading: Boolean = false,
    val failure: Failure? = null,
    /** some of it didn't load; what is missing is not "none" */
    val partial: Boolean = false,
    /** close or reopen on its way, sent from the thread screen */
    val closing: Outbox.Pending? = null,
    val access: PullAccess? = null,
    /** not on GitHub yet */
    val pending: List<Outbox.Pending> = emptyList(),
    val draft: ReviewDraft? = null,
    /** null if none (or GitHub didn't say) */
    val queue: MergeQueueInfo? = null,
) {
    /** as it'll be once pending changes are sent */
    val shown: PullInfo?
        get() {
            var p = pull?.value ?: return null
            for (item in pending.filter { it.error == null }) {
                when (PullsOutbox.change(item)) {
                    Change.DRAFT -> p = p.copy(draft = item.body?.contains("convertPullRequestToDraft") == true)
                    Change.AUTO_MERGE -> p = p.copy(autoMerge = item.body?.contains("enablePullRequestAutoMerge") == true)
                    else -> Unit
                }
            }
            if (closing != null && !p.merged) p = p.copy(open = closing.kind == Outbox.Kind.REOPEN)
            return p
        }

    /** sent or about to be; its button waits too */
    fun waiting(change: Change): Boolean = pending.any { PullsOutbox.change(it) == change && it.error == null }

    fun dismissing(review: ReviewInfo): Boolean =
        pending.any { it.error == null && PullsOutbox.change(it) == Change.DISMISS_REVIEW && it.path?.contains("/reviews/${review.id}/") == true }

    val merging: Boolean get() = waiting(Change.MERGE)
    val canPush: Boolean get() = repo?.canPush == true
    val canEdit: Boolean get() = canPush || isAuthor
    val canDeleteBranch: Boolean get() = shown?.let { PullLogic.canDeleteBranch(it, repo, access) } == true && !waiting(Change.DELETE_BRANCH)
    val startedElsewhere: ReviewInfo? get() = PullLogic.startedElsewhere(reviews)
    val counts: CheckCounts? get() = checks?.let(PullLogic::counts)
    val reviewers: List<ReviewerStatus> get() = shown?.let { PullLogic.reviewers(reviews, it) }.orEmpty()
    val isAuthor: Boolean get() = viewer != null && viewer == pull?.value?.author
}

class PullModel(val repository: String, val number: Int) : ViewModel() {
    private val target = "$repository#$number"
    private val local = MutableStateFlow(PullState())
    private var job: Job? = null
    private val demo get() = PullsData.demo

    val state: StateFlow<PullState> = combine(local, PullsOutbox.pending(target), PullsStore.reviews, PullsOutbox.closing(repository, number)) { l, pending, drafts, closing ->
        l.copy(pending = pending, draft = drafts[PullsStore.key(repository, number)], closing = closing)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PullState())

    /** identity of the last thread object the issue screen showed; changes on reload */
    var seenThread: Int? = null

    init {
        PullCreated.watch()
        load(false)
        // once one of our changes reached GitHub, show GitHub's version
        viewModelScope.launch {
            var before = emptySet<String>()
            PullsOutbox.pending(target).collect { items ->
                val now = items.filter { it.error == null && PullsOutbox.change(it) !in QUIET }.map { it.id }.toSet()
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
                if (!refresh && !demo && local.value.pull == null) {
                    SavedFirst.fill({ PullsData.pull(repository, number, false) }) { fetch(false, saved = true) }
                }
                val pull = fetch(refresh)
                afterLoad(pull)
                askAgain(pull)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loading = false, failure = e.failure()) }
            }
        }
    }

    /** [saved]: only from the phone, what is missing there is still on its way */
    private suspend fun fetch(refresh: Boolean, saved: Boolean = false): PullInfo = coroutineScope {
        val repo = async { PullsData.quietly { PullsData.repository(repository, refresh).value } }
        val reviews = async { PullsData.quietly { PullsData.reviews(repository, number, refresh).value } }
        val viewer = async { PullsData.viewer() }
        val access = async { PullsData.access(repository, number) }
        // the slowest doesn't hold back the others
        launch { repo.await()?.let { r -> local.update { it.copy(repo = r) } } }
        launch { reviews.await()?.let { v -> local.update { it.copy(reviews = v) } } }
        val pull = PullsData.pull(repository, number, refresh)
        local.update { it.copy(pull = pull) }
        val checks = async { PullsData.quietly { PullsData.checks(repository, pull.value.headSha, refresh).value } }
        launch { checks.await()?.let { c -> local.update { it.copy(checks = c) } } }
        val a = access.await()
        val queued = a?.base != null && (a.inQueue || (pull.value.open && PullsData.hasQueue(repository, a.base)))
        val r = repo.await()
        val v = reviews.await()
        val c = checks.await()
        local.update {
            it.copy(
                repo = r ?: it.repo, reviews = v ?: it.reviews, viewer = viewer.await() ?: it.viewer, access = a ?: it.access,
                loading = saved && (r == null || v == null || c == null),
                // another commit's checks say nothing about this one
                checks = c ?: it.checks.takeIf { _ -> checkedSha == pull.value.headSha },
                queue = if (queued) MergeQueueInfo(a!!.inQueue, a.position) else null,
                partial = !saved && (r == null || v == null || c == null),
            )
        }
        if (c != null) checkedSha = pull.value.headSha
        pull.value
    }

    private var checkedSha: String? = null

    /** GitHub works out whether it can merge only once somebody asks */
    private suspend fun askAgain(first: PullInfo) {
        var pull = first
        for (seconds in listOf(2L, 4L, 8L)) {
            if (demo || !pull.open || pull.mergeable != null) return
            delay(seconds * 1000)
            val next = PullsData.quietly { PullsData.pull(repository, number, true) } ?: return
            pull = next.value
            local.update { it.copy(pull = next) }
        }
    }

    /** after a merge that asked for it */
    private fun afterLoad(pull: PullInfo) {
        // until then a refusal or an undo finds them where they were
        if (pull.merged) dropMergeDrafts()
        val branch = PullsStore.deleteAfterMerge(repository, number) ?: return
        when {
            pull.merged -> {
                PullsStore.setDeleteAfterMerge(repository, number, null)
                // refused here and merged by someone else: not ours to clean up
                val refused = state.value.pending.any { PullsOutbox.change(it) == Change.MERGE && it.error != null }
                if (!refused) sendDeleteBranch(branch)
            }
            !pull.open -> PullsStore.setDeleteAfterMerge(repository, number, null)
        }
    }

    private val pull get() = local.value.pull?.value

    internal fun demoState(change: (PullState) -> PullState) = local.update(change)

    private fun demoChange(change: (PullInfo) -> PullInfo) =
        local.update { s -> s.copy(pull = s.pull?.let { it.copy(value = change(it.value)) }) }

    private fun mergeKey(method: String, part: String) = "pulls:merge:$target:$method:$part"

    /** by name of the method, only those with one */
    fun mergeDrafts(part: String): Map<String, String> =
        MergeMethod.entries.associate { it.name to AppGraph.drafts.get(mergeKey(it.name, part)) }.filterValues { it.isNotBlank() }

    fun keepMergeDraft(method: MergeMethod, part: String, text: String) = AppGraph.drafts.put(mergeKey(method.name, part), text)

    private fun dropMergeDrafts() {
        for (part in listOf(TITLE, MESSAGE)) mergeDrafts(part).keys.forEach { AppGraph.drafts.put(mergeKey(it, part), "") }
    }

    /** null [title] or [message]: GitHub writes it */
    fun merge(method: MergeMethod, title: String?, message: String?, deleteBranch: Boolean) {
        val p = pull ?: return
        if (demo) {
            demoChange { it.copy(merged = true, open = false) }
            dropMergeDrafts()
            return
        }
        val body = buildJsonObject {
            put("merge_method", method.api)
            put("sha", p.headSha) // GitHub refuses if someone pushed meanwhile
            if (method != MergeMethod.REBASE && !title.isNullOrBlank()) put("commit_title", title)
            if (method != MergeMethod.REBASE && message != null) put("commit_message", message)
        }.toString()
        if (PullsOutbox.waiting(Change.MERGE, target)) return
        if (deleteBranch && p.headRepo != null) PullsStore.setDeleteAfterMerge(repository, number, "${p.headRepo}:${p.headRef}")
        PullsOutbox.send(
            Change.MERGE, target, "PUT", "/repos/$repository/pulls/$number/merge", body, idempotent = false,
            snack = R.string.pulls_snack_merging,
        ) { PullsStore.setDeleteAfterMerge(repository, number, null) }
    }

    fun autoMerge(method: MergeMethod?, title: String? = null, message: String? = null) {
        val p = pull ?: return
        if (demo) {
            demoChange { it.copy(autoMerge = method != null) }
            return
        }
        PullsOutbox.send(
            Change.AUTO_MERGE, target, "POST", "/graphql", PullsQueries.autoMerge(p.nodeId, method, title, message, p.headSha), idempotent = true,
            snack = if (method != null) R.string.pulls_snack_auto_merge_on else R.string.pulls_snack_auto_merge_off,
        )
    }

    /** [add] false takes it out */
    fun queue(add: Boolean) {
        val p = pull ?: return
        if (demo) return
        PullsOutbox.send(
            Change.QUEUE, target, "POST", "/graphql",
            if (add) PullsQueries.mutation("enqueuePullRequest", buildJsonObject { put("pullRequestId", p.nodeId); put("expectedHeadOid", p.headSha) })
            else PullsQueries.mutation("dequeuePullRequest", buildJsonObject { put("id", p.nodeId) }),
            idempotent = true,
            snack = if (add) R.string.pulls_snack_queued else R.string.pulls_snack_dequeued,
        )
    }

    /** revert PR */
    fun revert() {
        val p = pull ?: return
        if (demo || PullsOutbox.waiting(Change.CREATE, target)) return
        PullsOutbox.send(
            Change.CREATE, target, "POST", "/graphql",
            PullsQueries.mutation("revertPullRequest", buildJsonObject { put("pullRequestId", p.nodeId) }),
            idempotent = false, snack = R.string.pulls_snack_reverting,
        )
    }

    fun updateBranch() {
        val p = pull ?: return
        if (demo) {
            demoChange { it.copy(mergeableState = "blocked") }
            return
        }
        val body = buildJsonObject { put("expected_head_sha", p.headSha) }.toString()
        PullsOutbox.send(Change.UPDATE_BRANCH, target, "PUT", "/repos/$repository/pulls/$number/update-branch", body, idempotent = true, snack = R.string.pulls_snack_updating)
    }

    fun setDraft(toDraft: Boolean) {
        val p = pull ?: return
        if (demo) {
            demoChange { it.copy(draft = toDraft, mergeableState = if (toDraft) "draft" else "blocked") }
            return
        }
        PullsOutbox.send(
            Change.DRAFT, target, "POST", "/graphql", PullsQueries.draft(p.nodeId, toDraft), idempotent = true,
            snack = if (toDraft) R.string.pulls_snack_to_draft else R.string.pulls_snack_ready,
        )
    }

    fun requestReviewers(users: Collection<String>, teams: Collection<String>) {
        if (users.isEmpty() && teams.isEmpty()) return
        if (demo) {
            demoChange { it.copy(requestedReviewers = (it.requestedReviewers + users).distinct(), requestedTeams = (it.requestedTeams + teams).distinct()) }
            return
        }
        PullsOutbox.send(
            Change.REVIEWERS, target, "POST", "/repos/$repository/pulls/$number/requested_reviewers",
            ReviewPayload.reviewers(users, teams), idempotent = true, snack = R.string.pulls_snack_reviewers,
        )
    }

    fun removeReviewer(name: String, team: Boolean) {
        if (demo) {
            demoChange { it.copy(requestedReviewers = it.requestedReviewers - name, requestedTeams = it.requestedTeams - name) }
            return
        }
        PullsOutbox.send(
            Change.REVIEWERS, target, "DELETE", "/repos/$repository/pulls/$number/requested_reviewers",
            if (team) ReviewPayload.reviewers(emptyList(), listOf(name)) else ReviewPayload.reviewers(listOf(name), emptyList()),
            idempotent = true, snack = R.string.pulls_snack_reviewer_removed,
        )
    }

    fun deleteBranch() {
        val p = pull ?: return
        if (demo || !state.value.canDeleteBranch) return
        sendDeleteBranch("${p.headRepo}:${p.headRef}")
    }

    private fun sendDeleteBranch(target: String) {
        val repo = target.substringBefore(':')
        val ref = target.substringAfter(':')
        if (!PullsRoutes.isBranch(ref)) return
        PullsOutbox.send(
            Change.DELETE_BRANCH, this.target, "DELETE", "/repos/$repo/git/refs/heads/${PullsRoutes.encodeRef(ref)}", null,
            idempotent = true, snack = R.string.pulls_snack_branch_deleted,
        )
    }

    /** the head a review is about: the diff last read here, not what was pushed since */
    fun readHead(): String {
        val current = pull?.headSha.orEmpty()
        val draft = PullsStore.review(repository, number)
        return PullsStore.readHead(repository, number) ?: draft?.comments?.firstOrNull()?.let(draft::commitOf) ?: current
    }

    /** Undo or a refusal puts it back as a draft. [join]: goes into the review started on GitHub, there can only be one */
    fun submitReview(event: ReviewEvent, summary: String, join: ReviewInfo? = null) {
        val p = pull ?: return
        val read = readHead()
        val draft = (PullsStore.review(repository, number) ?: ReviewDraft(repository, number, read)).copy(summary = summary)
        if (draft.stray(read).isNotEmpty() || PullsOutbox.waiting(Change.REVIEW, target)) return
        PullsStore.saveReview(null, repository, number)
        if (demo) {
            local.update { s -> s.copy(reviews = s.reviews + ReviewInfo(System.nanoTime(), "you", event.state(), System.currentTimeMillis(), summary)) }
            return
        }
        val body = if (join != null) ReviewPayload.joined(draft, event, summary, join.nodeId, read) else ReviewPayload.review(draft, event, summary, read)
        PullsOutbox.send(
            Change.REVIEW, target, "POST", if (join != null) "/graphql" else "/repos/$repository/pulls/${p.number}/reviews", body,
            idempotent = false, snack = R.string.pulls_snack_review_sent,
        ) { removed -> PullsOutbox.putBack(removed, repository, number) }
    }

    /** takes somebody's approval or request for changes out of the count. GitHub wants a reason */
    fun dismissReview(review: ReviewInfo, message: String) {
        if (demo) {
            local.update { s -> s.copy(reviews = s.reviews.map { if (it.id == review.id) it.copy(state = ReviewState.DISMISSED) else it }) }
            return
        }
        PullsOutbox.send(
            Change.DISMISS_REVIEW, target, "PUT", "/repos/$repository/pulls/$number/reviews/${review.id}/dismissals", ReviewPayload.dismissal(message),
            idempotent = true, snack = R.string.pulls_snack_review_dismissed,
        ) { removed -> PullsOutbox.putBack(removed, repository, number) }
    }

    /** the one started on GitHub, with its comments */
    fun discardStarted(review: ReviewInfo) {
        PullsOutbox.send(Change.DISCARD_REVIEW, target, "DELETE", "/repos/$repository/pulls/$number/reviews/${review.id}", null, idempotent = true, snack = R.string.pulls_snack_review_discarded)
    }

    fun discard(item: Outbox.Pending) {
        val taken = PullsOutbox.take(item) ?: return
        PullsOutbox.putBack(taken, repository, number)
        if (PullsOutbox.change(taken) == Change.MERGE) PullsStore.setDeleteAfterMerge(repository, number, null)
    }

    /** true when it goes out again as it was. False: it names a commit that isn't the newest any more and would only be refused again */
    fun retry(item: Outbox.Pending): Boolean {
        val stale = PullsOutbox.change(item) in PINNED && pull?.headSha?.let { it !in item.body.orEmpty() } == true
        if (stale) discard(item) else AppGraph.outbox.retry(item.id)
        return !stale
    }

    private fun ReviewEvent.state() = when (this) {
        ReviewEvent.APPROVE -> ReviewState.APPROVED
        ReviewEvent.REQUEST_CHANGES -> ReviewState.CHANGES_REQUESTED
        ReviewEvent.COMMENT -> ReviewState.COMMENTED
    }

    companion object {
        const val TITLE = "title"
        const val MESSAGE = "message"

        /** nothing on the card changes with these */
        private val QUIET = setOf(Change.VIEWED, Change.RESOLVE, Change.COMMENT, Change.REPLY)
        private val PINNED = setOf(Change.MERGE, Change.AUTO_MERGE, Change.QUEUE, Change.UPDATE_BRANCH)
    }
}
