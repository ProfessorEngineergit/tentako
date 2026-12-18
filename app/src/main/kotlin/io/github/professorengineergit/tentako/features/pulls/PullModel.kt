package io.github.professorengineergit.tentako.features.pulls

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A branch that merges through a queue, and where this pull request stands in it. */
data class MergeQueueInfo(val inQueue: Boolean, val position: Int?)

data class PullState(
    val pull: Loaded<PullInfo>? = null,
    val repo: RepoInfo? = null,
    val reviews: List<ReviewInfo> = emptyList(),
    val checks: List<CheckItem>? = null,
    val viewer: String? = null,
    val loading: Boolean = false,
    val failure: Failure? = null,
    /** Changes of this pull request that are not on GitHub yet. */
    val pending: List<Outbox.Pending> = emptyList(),
    val draft: ReviewDraft? = null,
    /** The base branch's merge queue; null when it has none (or GitHub did not say). */
    val queue: MergeQueueInfo? = null,
) {
    /** The pull request as it will be once the pending changes are sent. */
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
            return p
        }

    val merging: Boolean get() = pending.any { PullsOutbox.change(it) == Change.MERGE && it.error == null }
    val counts: CheckCounts? get() = checks?.let(PullLogic::counts)
    val reviewers: List<ReviewerStatus> get() = shown?.let { PullLogic.reviewers(reviews, it) }.orEmpty()
    val isAuthor: Boolean get() = viewer != null && viewer == pull?.value?.author
}

/** Everything the pull request header shows and does. */
class PullModel(val repository: String, val number: Int) : ViewModel() {
    private val target = "$repository#$number"
    private val local = MutableStateFlow(PullState())
    private var job: Job? = null
    private val demo get() = PullsData.demo

    val state: StateFlow<PullState> = combine(local, PullsOutbox.pending(target), PullsStore.reviews) { l, pending, drafts ->
        l.copy(pending = pending, draft = drafts[PullsStore.key(repository, number)])
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PullState())

    /** The identity of the last thread object the issue screen showed; a new one means it reloaded. */
    var seenThread: Int? = null

    init {
        load(false)
        // Once one of our changes has reached GitHub, show GitHub's version.
        viewModelScope.launch {
            var before = emptySet<String>()
            PullsOutbox.pending(target).collect { items ->
                val now = items.filter { it.error == null }.map { it.id }.toSet()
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
                val repo = async { runCatching { PullsData.repository(repository, refresh).value }.getOrNull() }
                val reviews = async { runCatching { PullsData.reviews(repository, number, refresh).value }.getOrNull() }
                val viewer = async { PullsData.viewer() }
                val queue = async { runCatching { mergeQueue() }.getOrNull() }
                val pull = PullsData.pull(repository, number, refresh)
                local.update { it.copy(pull = pull) }
                val checks = runCatching { PullsData.checks(repository, pull.value.headSha, refresh).value }.getOrNull()
                local.update {
                    it.copy(
                        repo = repo.await() ?: it.repo, reviews = reviews.await() ?: it.reviews, checks = checks ?: it.checks,
                        viewer = viewer.await() ?: it.viewer, queue = queue.await(), loading = false,
                    )
                }
                afterLoad(pull.value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loading = false, failure = e.failure()) }
            }
        }
    }

    /** Deletes the head branch once a merge that asked for it has gone through. */
    private fun afterLoad(pull: PullInfo) {
        val branch = PullsStore.deleteAfterMerge(repository, number) ?: return
        when {
            pull.merged -> {
                PullsStore.setDeleteAfterMerge(repository, number, null)
                sendDeleteBranch(branch)
            }
            !pull.open -> PullsStore.setDeleteAfterMerge(repository, number, null)
        }
    }

    private val pull get() = local.value.pull?.value

    private fun demoChange(change: (PullInfo) -> PullInfo) =
        local.update { s -> s.copy(pull = s.pull?.let { it.copy(value = change(it.value)) }) }

    fun merge(method: MergeMethod, title: String, message: String, deleteBranch: Boolean) {
        val p = pull ?: return
        if (demo) {
            demoChange { it.copy(merged = true, open = false) }
            return
        }
        val body = buildJsonObject {
            put("merge_method", method.api)
            put("sha", p.headSha) // GitHub refuses if someone pushed meanwhile
            if (method != MergeMethod.REBASE && title.isNotBlank()) put("commit_title", title)
            if (method != MergeMethod.REBASE && message.isNotBlank()) put("commit_message", message)
        }.toString()
        if (deleteBranch && p.headRepo != null) PullsStore.setDeleteAfterMerge(repository, number, "${p.headRepo}:${p.headRef}")
        PullsOutbox.send(
            Change.MERGE, target, "PUT", "/repos/$repository/pulls/$number/merge", body, idempotent = false,
            snack = R.string.pulls_snack_merging,
        ) { PullsStore.setDeleteAfterMerge(repository, number, null) }
    }

    fun autoMerge(method: MergeMethod?, title: String = "", message: String = "") {
        val p = pull ?: return
        if (demo) {
            demoChange { it.copy(autoMerge = method != null) }
            return
        }
        PullsOutbox.send(
            Change.AUTO_MERGE, target, "POST", "/graphql", PullsQueries.autoMerge(p.nodeId, method, title, message), idempotent = true,
            snack = if (method != null) R.string.pulls_snack_auto_merge_on else R.string.pulls_snack_auto_merge_off,
        )
    }

    private suspend fun mergeQueue(): MergeQueueInfo? {
        if (demo) return null
        val (owner, name) = repository.split('/')
        val answer = io.github.professorengineergit.tentako.data.AppGraph.api.query(
            "query(\$o: String!, \$n: String!, \$num: Int!) { repository(owner: \$o, name: \$n) { pullRequest(number: \$num) { " +
                "isInMergeQueue mergeQueueEntry { position } baseRef { name } } } }",
            buildJsonObject { put("o", owner); put("n", name); put("num", number) },
            "pulls:queue-entry:$target",
        ).value
        val pr = kotlinx.serialization.json.Json.parseToJsonElement(answer).let { it as? kotlinx.serialization.json.JsonObject }
            ?.get("data")?.let { it as? kotlinx.serialization.json.JsonObject }
            ?.get("repository")?.let { it as? kotlinx.serialization.json.JsonObject }
            ?.get("pullRequest") as? kotlinx.serialization.json.JsonObject ?: return null
        val base = (pr["baseRef"] as? kotlinx.serialization.json.JsonObject)?.get("name")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } ?: return null
        val inQueue = (pr["isInMergeQueue"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "true"
        val position = ((pr["mergeQueueEntry"] as? kotlinx.serialization.json.JsonObject)?.get("position") as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull()
        // Whether the base branch has a queue at all: asked separately, older servers do not know the field.
        val queued = inQueue || runCatching {
            val q = io.github.professorengineergit.tentako.data.AppGraph.api.query(
                "query(\$o: String!, \$n: String!, \$b: String!) { repository(owner: \$o, name: \$n) { mergeQueue(branch: \$b) { id } } }",
                buildJsonObject { put("o", owner); put("n", name); put("b", base) },
                "pulls:queue:$repository:$base",
            ).value
            q.contains("\"mergeQueue\":{")
        }.getOrDefault(false)
        return if (queued) MergeQueueInfo(inQueue, position) else null
    }

    /** Adds the pull request to the base branch's merge queue, or takes it out ([add] false). */
    fun queue(add: Boolean) {
        val p = pull ?: return
        if (demo) return
        PullsOutbox.send(
            Change.QUEUE, target, "POST", "/graphql",
            if (add) PullsQueries.mutation("enqueuePullRequest", buildJsonObject { put("pullRequestId", p.nodeId) })
            else PullsQueries.mutation("dequeuePullRequest", buildJsonObject { put("id", p.nodeId) }),
            idempotent = true,
            snack = if (add) R.string.pulls_snack_queued else R.string.pulls_snack_dequeued,
        )
    }

    /** Opens a pull request that undoes this merged one. */
    fun revert() {
        val p = pull ?: return
        if (demo) return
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
        if (demo || p.headRepo == null) return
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

    /** Sends the pending review. Undo or a refusal puts it back as a draft. */
    fun submitReview(event: ReviewEvent, summary: String) {
        val p = pull ?: return
        val draft = (PullsStore.review(repository, number) ?: ReviewDraft(repository, number, p.headSha)).copy(summary = summary)
        PullsStore.saveReview(null, repository, number)
        if (demo) {
            local.update { s -> s.copy(reviews = s.reviews + ReviewInfo(System.nanoTime(), "you", event.state(), System.currentTimeMillis(), summary)) }
            return
        }
        PullsOutbox.send(
            Change.REVIEW, target, "POST", "/repos/$repository/pulls/$number/reviews", ReviewPayload.review(draft, event, summary),
            idempotent = false, snack = R.string.pulls_snack_review_sent,
        ) { removed -> restoreDraft(removed) }
    }

    fun discard(item: Outbox.Pending) {
        AppGraph.outbox.cancel(item.id)
        when (PullsOutbox.change(item)) {
            Change.REVIEW -> restoreDraft(item)
            Change.MERGE -> PullsStore.setDeleteAfterMerge(repository, number, null)
            else -> Unit
        }
    }

    private fun restoreDraft(item: Outbox.Pending) {
        val back = ReviewPayload.draftOf(item.body, repository, number) ?: return
        val now = PullsStore.review(repository, number)
        PullsStore.saveReview(back.copy(comments = back.comments + now?.comments.orEmpty()), repository, number)
    }

    private fun ReviewEvent.state() = when (this) {
        ReviewEvent.APPROVE -> ReviewState.APPROVED
        ReviewEvent.REQUEST_CHANGES -> ReviewState.CHANGES_REQUESTED
        ReviewEvent.COMMENT -> ReviewState.COMMENTED
    }
}
