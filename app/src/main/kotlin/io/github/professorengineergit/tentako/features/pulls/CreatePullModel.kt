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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

data class CreateState(
    val form: NewPull = NewPull(),
    /** where the head branch lives */
    val repo: RepoInfo? = null,
    /** where it goes, the same unless this is a fork */
    val into: RepoInfo? = null,
    val branches: List<String> = emptyList(),
    val headBranches: List<String> = emptyList(),
    val labels: List<LabelInfo> = emptyList(),
    val people: List<String> = emptyList(),
    val template: String? = null,
    /** some of the lists didn't load */
    val partial: Boolean = false,
    val comparison: Loaded<Comparison>? = null,
    val comparing: Boolean = false,
    val compareFailure: Failure? = null,
    val sentId: String? = null,
    val sending: Outbox.Pending? = null,
    /** PR number once GitHub has it */
    val created: Int? = null,
) {
    /** on its way: changing the text now would change nothing */
    val locked: Boolean get() = sending != null && sending.error == null
}

class CreatePullModel(val repository: String, private val base: String?, head: String?) : ViewModel() {
    private val key = CreateLogic.draftKey(repository, head)
    private val json = Json { ignoreUnknownKeys = true }
    private val local = MutableStateFlow(CreateState(form = restore(head), sentId = PullsStore.creating().firstOrNull { it.draftKey == key }?.id))
    private var compareJob: Job? = null
    private var loadJob: Job? = null

    val state: StateFlow<CreateState> = combine(local, AppGraph.outbox.state, PullCreated.done) { l, items, done ->
        if (l.sentId == null) l else l.copy(sending = items.firstOrNull { it.id == l.sentId }, created = l.created ?: done[l.sentId])
    }.stateIn(viewModelScope, SharingStarted.Eagerly, local.value)

    private fun restore(head: String?): NewPull {
        fun saved(key: String) = AppGraph.drafts.get(key).takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString<NewPull>(it) }.getOrNull() }
        // the one without a branch in its name can be for the same branch
        val form = saved(key) ?: saved(CreateLogic.draftKey(repository, null))?.takeIf { head == null || it.head == head } ?: NewPull()
        // a link that names the base means this repository
        return form.copy(base = base ?: form.base, head = head ?: form.head, into = if (base != null) "" else form.into)
    }

    init {
        PullCreated.watch()
        load(false)
    }

    fun load(refresh: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val headBranches = async { PullsData.quietly { PullsData.branches(repository, refresh).value } }
            val repo = PullsData.quietly { PullsData.repository(repository, refresh).value }
            local.update { it.copy(repo = repo ?: it.repo, headBranches = headBranches.await() ?: it.headBranches) }
            loadTarget(CreateLogic.target(local.value.form, repo, repository, base), refresh, failed = repo == null || headBranches.await() == null)
        }
    }

    /** the other end of the fork: its branches, people, labels and template */
    fun choose(into: String) {
        if (into == local.value.form.into) return
        // the base belonged to the other one
        edit { it.copy(into = into, base = "", reviewers = emptySet(), labels = emptySet()) }
        local.update { it.copy(into = null, branches = emptyList(), labels = emptyList(), people = emptyList()) }
        loadJob?.cancel()
        loadJob = viewModelScope.launch { loadTarget(into, refresh = false, failed = false) }
    }

    private suspend fun loadTarget(into: String, refresh: Boolean, failed: Boolean) = kotlinx.coroutines.coroutineScope {
        val same = into == repository
        val branches = async { if (same) local.value.headBranches else PullsData.quietly { PullsData.branches(into, refresh).value } }
        val labels = async { PullsData.quietly { PullsData.labels(into, refresh).value } }
        val people = async { PullsData.collaborators(into).orEmpty() }
        val me = async { PullsData.viewer() }
        val template = async { PullsData.template(into) }
        val info = if (same) local.value.repo else PullsData.quietly { PullsData.repository(into, refresh).value }
        local.update { s ->
            val main = info?.defaultBranch ?: s.repo?.parentBranch.takeIf { into == s.repo?.parent }
            s.copy(into = info, form = s.form.copy(into = into, base = s.form.base.ifBlank { main.orEmpty() }))
        }
        compare()
        local.update { s ->
            val before = s.template
            val now = template.await()
            s.copy(
                branches = branches.await().orEmpty(), labels = labels.await().orEmpty(), people = people.await().filter { it != me.await() }, template = now,
                partial = failed || info == null || branches.await() == null || labels.await() == null,
                form = if (!s.locked && (s.form.body.isBlank() || s.form.body == before)) s.form.copy(body = now.orEmpty()) else s.form,
            )
        }
    }

    fun edit(change: (NewPull) -> NewPull) {
        if (state.value.locked) return
        val before = local.value.form
        val next = change(before)
        local.update { it.copy(form = next) }
        AppGraph.drafts.put(key, json.encodeToString(next))
        if (next.base != before.base || next.head != before.head || next.into != before.into) compare()
    }

    /** debounced so typing a branch name doesn't hit GitHub per key */
    fun compare(refresh: Boolean = false) {
        compareJob?.cancel()
        val form = local.value.form
        if (!CreateLogic.branches(form, repository)) {
            local.update { it.copy(comparison = null, comparing = false, compareFailure = null) }
            return
        }
        local.update { it.copy(comparing = true, compareFailure = null) }
        compareJob = viewModelScope.launch {
            delay(400)
            try {
                val c = PullsData.compare(form.into.ifEmpty { repository }, form.base, CreateLogic.head(form, repository), refresh, CreateLogic.headRepo(form, repository))
                local.update { s ->
                    val title = if (s.form.titleEdited) s.form.title else PullLogic.defaultTitle(form.head, c.value.commits)
                    s.copy(comparison = c, comparing = false, form = s.form.copy(title = title))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(comparison = null, comparing = false, compareFailure = e.failure()) }
            }
        }
    }

    fun create() {
        val form = local.value.form
        if (!CreateLogic.valid(form, repository) || state.value.locked) return
        if (PullsData.demo) {
            AppGraph.drafts.put(key, "")
            local.update { it.copy(created = 42) }
            return
        }
        // a second try takes the place of the refused one
        state.value.sending?.let(::discard)
        val into = form.into.ifEmpty { repository }
        // also what was filled in without typing, or it would be gone after a refusal and a restart
        AppGraph.drafts.put(key, json.encodeToString(form))
        val since = System.currentTimeMillis()
        val item = PullsOutbox.send(
            Change.CREATE, into, "POST", "/repos/$into/pulls", CreateLogic.body(form, repository), idempotent = false,
            snack = R.string.pulls_snack_creating, onUndo = { undone(it.id) },
        )
        local.update { it.copy(sentId = item.id) }
        PullCreated.follow(CreateWaiting(item.id, key, into, CreateLogic.head(form, repository), form, since))
    }

    private fun undone(id: String) {
        PullsStore.dropCreating(id)
        local.update { if (it.sentId == id) it.copy(sentId = null, sending = null) else it }
    }

    fun discard(item: Outbox.Pending) {
        if (PullsOutbox.take(item) != null) undone(item.id)
    }

    fun consumed() = local.update { it.copy(created = null, sentId = null, sending = null, form = NewPull(into = it.form.into, base = it.into?.defaultBranch.orEmpty())) }
}
