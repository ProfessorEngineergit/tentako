package io.github.professorengineergit.tentako.features.pulls

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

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
) {
    val valid: Boolean get() = title.isNotBlank() && PullsRoutes.isBranch(base) && PullsRoutes.isBranch(head) && base != head
}

data class CreateState(
    val form: NewPull = NewPull(),
    val repo: RepoInfo? = null,
    val branches: List<String> = emptyList(),
    val labels: List<LabelInfo> = emptyList(),
    val people: List<String> = emptyList(),
    val template: String? = null,
    val comparison: Loaded<Comparison>? = null,
    val comparing: Boolean = false,
    val compareFailure: Failure? = null,
    val sending: Outbox.Pending? = null,
    /** PR number once GitHub has it */
    val created: Int? = null,
)

class CreatePullModel(val repository: String, base: String?, head: String?) : ViewModel() {
    private val key = "pulls:new:$repository"
    private val json = Json { ignoreUnknownKeys = true }
    private val local = MutableStateFlow(CreateState(form = restore(base, head)))
    private var compareJob: Job? = null
    private var sentId: String? = null

    val state: StateFlow<CreateState> = combine(local, PullsOutbox.pending(repository)) { l, pending ->
        l.copy(sending = pending.firstOrNull { it.id == sentId } ?: pending.firstOrNull { PullsOutbox.change(it) == Change.CREATE })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, CreateState())

    private fun restore(base: String?, head: String?): NewPull {
        val saved = AppGraph.drafts.get(key).takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString<NewPull>(it) }.getOrNull() } ?: NewPull()
        return saved.copy(base = base ?: saved.base, head = head ?: saved.head)
    }

    init {
        viewModelScope.launch {
            val repo = runCatching { PullsData.repository(repository, false).value }.getOrNull()
            local.update { s -> s.copy(repo = repo, form = if (s.form.base.isBlank() && repo != null) s.form.copy(base = repo.defaultBranch) else s.form) }
            compare()
            val branches = runCatching { PullsData.branches(repository, false).value }.getOrNull().orEmpty()
            val labels = runCatching { PullsData.labels(repository, false).value }.getOrNull().orEmpty()
            val people = PullsData.collaborators(repository).orEmpty()
            val me = PullsData.viewer()
            val template = PullsData.template(repository)
            local.update { s ->
                s.copy(
                    branches = branches, labels = labels, people = people.filter { it != me }, template = template,
                    form = if (s.form.body.isBlank() && template != null) s.form.copy(body = template) else s.form,
                )
            }
        }
    }

    fun edit(change: (NewPull) -> NewPull) {
        val before = local.value.form
        val next = change(before)
        local.update { it.copy(form = next) }
        AppGraph.drafts.put(key, json.encodeToString(next))
        if (next.base != before.base || next.head != before.head) compare()
    }

    /** debounced so typing a branch name doesn't hit GitHub per key */
    fun compare(refresh: Boolean = false) {
        compareJob?.cancel()
        val form = local.value.form
        if (!PullsRoutes.isBranch(form.base) || !PullsRoutes.isBranch(form.head) || form.base == form.head) {
            local.update { it.copy(comparison = null, comparing = false, compareFailure = null) }
            return
        }
        compareJob = viewModelScope.launch {
            delay(400)
            local.update { it.copy(comparing = true, compareFailure = null) }
            try {
                val c = PullsData.compare(repository, form.base, form.head, refresh)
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
        if (!form.valid || state.value.sending != null) return
        if (PullsData.demo) {
            AppGraph.drafts.put(key, "")
            local.update { it.copy(created = 42) }
            return
        }
        val body = buildJsonObject {
            put("title", form.title.trim())
            put("head", form.head)
            put("base", form.base)
            put("body", form.body)
            put("draft", form.draft)
        }.toString()
        val item = PullsOutbox.send(Change.CREATE, repository, "POST", "/repos/$repository/pulls", body, idempotent = false, snack = R.string.pulls_snack_creating)
        sentId = item.id
        viewModelScope.launch { follow(item.id, form) }
    }

    private suspend fun follow(id: String, form: NewPull) {
        val gone = AppGraph.outbox.state.first { items -> items.none { it.id == id } || items.any { it.id == id && it.error != null } }
        if (gone.any { it.id == id }) return // refused: the screen shows the reason
        // the outbox answer has the new number; only search if it wasn't kept
        val answer = AppGraph.outbox.results.value[id]
        val number = answer?.let { runCatching { json.parseToJsonElement(it).jsonObject["number"]?.jsonPrimitive?.intOrNull }.getOrNull() }
            ?: runCatching { PullsData.findPull(repository, form.base, form.head) }.getOrNull() ?: return
        val target = "$repository#$number"
        if (form.reviewers.isNotEmpty()) {
            PullsOutbox.send(Change.REVIEWERS, target, "POST", "/repos/$repository/pulls/$number/requested_reviewers", ReviewPayload.reviewers(form.reviewers, emptyList()), idempotent = true)
        }
        if (form.labels.isNotEmpty()) {
            val labels = buildJsonObject { put("labels", buildJsonArray { form.labels.forEach { add(JsonPrimitive(it)) } }) }.toString()
            PullsOutbox.send(Change.LABELS, target, "POST", "/repos/$repository/issues/$number/labels", labels, idempotent = true)
        }
        AppGraph.drafts.put(key, "")
        local.update { it.copy(created = number) }
    }

    fun discard(item: Outbox.Pending) {
        AppGraph.outbox.cancel(item.id)
        sentId = null
    }

    fun consumed() = local.update { it.copy(created = null, form = NewPull(base = it.repo?.defaultBranch.orEmpty())) }
}
