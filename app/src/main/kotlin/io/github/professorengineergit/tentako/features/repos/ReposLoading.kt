package io.github.professorengineergit.tentako.features.repos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.SavedFirst
import io.github.professorengineergit.tentako.core.Staleness
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** keeps the last answer while refetching */
class LoadModel<T>(autoLoad: Boolean = true, private val loader: suspend (refresh: Boolean) -> Loaded<T>) : ViewModel() {
    data class State<T>(val loaded: Loaded<T>? = null, val loading: Boolean = false, val problem: Problem? = null)

    private val current = MutableStateFlow(State<T>())
    val state: StateFlow<State<T>> = current.asStateFlow()
    private var job: Job? = null

    init {
        if (autoLoad) load(false)
    }

    fun load(refresh: Boolean) {
        job?.cancel()
        current.update { it.copy(loading = true, problem = null) }
        job = viewModelScope.launch {
            try {
                // what is saved shows at once, GitHub's answer replaces it without a spinner
                SavedFirst.run(refresh, load = loader) { loaded -> current.update { it.copy(loaded = loaded, loading = false) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(loaded = it.loaded.takeUnless { e.isGone() }, loading = false, problem = e.problem(AppGraph.context)) }
            }
        }
    }

    val loadedAt: Long? get() = current.value.loaded?.fetchedAt

    // no spinner, old data stays on failure
    fun revalidate(refresh: Boolean) {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            try {
                val loaded = loader(refresh)
                current.update { s ->
                    // an offline copy never replaces fresher data
                    if (loaded.stale != null && s.loaded != null && s.loaded.stale == null) s
                    else s.copy(loaded = loaded, problem = null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (current.value.loaded == null) current.update { it.copy(problem = e.problem(AppGraph.context)) }
            }
        }
    }

    /** local only, e.g. demo mode */
    fun edit(change: (T) -> T) = current.update { s -> s.copy(loaded = s.loaded?.let { it.copy(value = change(it.value)) }) }
}

/** [total] known for searches */
class Chunk<T>(val items: List<T>, val total: Int? = null, val more: Boolean = items.size >= ReposSource.PAGE)

/** next page only fetched near the end */
class PagedModel<T>(private val loader: suspend (page: Int, refresh: Boolean) -> Loaded<Chunk<T>>) : ViewModel() {
    data class State<T>(
        val items: List<T> = emptyList(),
        val total: Int? = null,
        val loadedOnce: Boolean = false,
        val loading: Boolean = false,
        val end: Boolean = false,
        val problem: Problem? = null,
        /** [problem] came from a refresh, not from the next page */
        val refreshFailed: Boolean = false,
        val fetchedAt: Long? = null,
        val stale: Staleness? = null,
    )

    private val current = MutableStateFlow(State<T>())
    val state: StateFlow<State<T>> = current.asStateFlow()
    /** what makes two items the same, set by the list that shows them */
    var key: (T) -> Any? = { it }
    private var page = 0
    private var pageSize = ReposSource.PAGE
    private var checking = false
    private var wantsMore = false
    private var round = 0
    private var job: Job? = null

    init {
        refresh(false)
    }

    fun refresh(force: Boolean = true) {
        job?.cancel()
        current.update { it.copy(loading = true, problem = null, refreshFailed = false) }
        val mine = ++round
        checking = true
        wantsMore = false
        job = viewModelScope.launch {
            try {
                SavedFirst.run(force, load = { loader(1, it) }) { loaded ->
                    page = 1
                    show(loaded, loaded.value.items.distinctBy(key))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(loading = false, problem = e.problem(AppGraph.context), refreshFailed = true) }
            } finally {
                if (mine == round) {
                    checking = false
                    if (wantsMore) { wantsMore = false; more() }
                }
            }
        }
    }

    fun more() {
        val s = current.value
        if (s.loading || s.end || s.problem != null || !s.loadedOnce) return
        // a quiet reload in between would mix up the pages
        // the first page is still being checked with GitHub, the end of the list asks again when it is there
        if (checking) { wantsMore = true; return }
        job?.cancel()
        current.update { it.copy(loading = true) }
        job = viewModelScope.launch {
            try {
                while (true) {
                    val loaded = loader(page + 1, false)
                    page++
                    val before = current.value.items
                    // items move between pages when something new comes in at the top
                    val items = (before + loaded.value.items).distinctBy(key)
                    val news = items.size > before.size
                    current.update {
                        it.copy(
                            items = items, total = loaded.value.total ?: it.total, loading = !news && loaded.value.more,
                            end = !loaded.value.more, stale = it.stale ?: loaded.stale,
                        )
                    }
                    if (news || !loaded.value.more) break
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(loading = false, problem = e.problem(AppGraph.context), refreshFailed = false) }
            }
        }
    }

    /** quiet. a long list keeps its length and only its top is renewed */
    fun revalidate(refresh: Boolean) {
        if (job?.isActive == true) return
        if (page > 1 && !refresh) return
        job = viewModelScope.launch {
            try {
                val loaded = loader(1, refresh)
                val now = current.value
                if (loaded.stale != null && now.stale == null && now.loadedOnce) return@launch
                val fresh = loaded.value.items.distinctBy(key)
                val merged = if (page > 1) renewTop(now.items, fresh, key) else null
                if (merged == null) {
                    page = 1
                    show(loaded, fresh)
                } else {
                    // removed items pull the rest up, so the next page may have to overlap
                    page = (merged.size / pageSize).coerceIn(1, page)
                    current.update { it.copy(items = merged, total = loaded.value.total ?: it.total, end = it.end && merged.size >= now.items.size, fetchedAt = loaded.fetchedAt, stale = loaded.stale, problem = null) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun show(loaded: Loaded<Chunk<T>>, items: List<T>) {
        if (loaded.value.items.isNotEmpty()) pageSize = loaded.value.items.size
        current.update {
            State(items, loaded.value.total ?: it.total, loadedOnce = true, end = !loaded.value.more, fetchedAt = loaded.fetchedAt, stale = loaded.stale)
        }
    }

    /** whatever failed last */
    fun retry() {
        val s = current.value
        if (!s.loadedOnce || s.refreshFailed) return refresh(true)
        current.update { it.copy(problem = null) }
        more()
    }

    fun edit(change: (List<T>) -> List<T>) = current.update { it.copy(items = change(it.items)) }
}

/** deleted, or taken away from us: a saved copy must not go on showing it */
internal fun Exception.isGone() = this is GitHubException && code in setOf(404, 410, 451)

/** new first page on top of a longer list, null when they no longer touch */
internal fun <T> renewTop(old: List<T>, fresh: List<T>, key: (T) -> Any?): List<T>? {
    if (fresh.isEmpty()) return null
    val last = key(fresh.last())
    val at = old.indexOfFirst { key(it) == last }
    if (at < 0) return null
    return (fresh + old.drop(at + 1)).distinctBy(key)
}

fun <T> Loaded<List<T>>.chunk(): Loaded<Chunk<T>> = Loaded(Chunk(value), fetchedAt, stale)

// shared keys so Prefetch fills the same models
object RepoModels {
    fun repoKey(repo: String) = "repos:repo:$repo"
    fun countsKey(repo: String) = "repos:counts:$repo"
    fun readmeKey(repo: String) = "repos:readme:$repo"
    fun papersKey(repo: String) = "repos:papers:$repo"
    fun branchKey(repo: String, ref: String) = "repos:isbranch:$repo:$ref"

    fun repo(repo: String) = LoadModel { ReposSource.repo(repo, it) }
    fun counts(repo: String) = LoadModel { ReposSource.counts(repo) }
    fun isBranch(repo: String, ref: String) = LoadModel { Loaded(ReposSource.isBranch(repo, ref), System.currentTimeMillis(), null) }
    fun papers(repo: String, branch: String) = LoadModel { ReposSource.papers(repo, branch, it) }
    fun paper(repo: String, branch: String, path: String) = LoadModel { ReposSource.paper(repo, branch, path, it) }
    fun readme(repo: String) = LoadModel { ReposSource.readme(repo, it) }
}
