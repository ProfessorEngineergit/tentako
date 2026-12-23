package io.github.professorengineergit.tentako.features.actions

import io.github.professorengineergit.tentako.core.SavedFirst
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.core.Job
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job as Task

data class LogState(
    val job: Loaded<Job>? = null,
    val log: ParsedLog? = null,
    val places: Map<Int, LinePlace> = emptyMap(),
    val firstError: Int? = null,
    val truncated: Boolean = false,
    val loading: Boolean = false,
    val problem: Problem? = null,
    /** GitHub has no log until the job finishes */
    val running: Boolean = false,
)

/** line numbers that contain [query] */
data class LogMatches(val query: String = "", val lines: List<Int> = emptyList())

/** downloaded once, parsed off the main thread */
class LogViewModel(val repository: String, val jobId: Long) : ViewModel() {
    private val current = MutableStateFlow(LogState())
    val state: StateFlow<LogState> = current.asStateFlow()
    private var task: Task? = null

    private val query = MutableStateFlow("")

    /** a big log takes a moment to search, so not for every letter and not on the main thread */
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val matches: StateFlow<LogMatches> = combine(current.map { it.log }.distinctUntilChanged { a, b -> a === b }, query) { log, text -> log to text }
        .debounce { (_, text) -> if (text.isBlank()) 0L else 150L }
        .mapLatest { (log, text) -> LogMatches(text, if (log == null) emptyList() else LogRows.search(log, text)) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, LogMatches())

    init {
        load(refresh = false)
    }

    fun search(text: String) {
        query.value = text
    }

    /** the end of the log, up to [limit] characters, and whether that is not all of it */
    suspend fun shareText(limit: Int): Pair<String, Boolean>? {
        val log = current.value.log ?: return null
        return withContext(Dispatchers.Default) { LogRows.tail(log, limit) }
    }

    /** [quiet] looks again whether the job is done */
    fun load(refresh: Boolean, quiet: Boolean = false) {
        if (quiet && task?.isActive == true) return
        task?.cancel()
        if (!quiet) current.update { it.copy(loading = true, problem = null) }
        task = viewModelScope.launch {
            try {
                // a finished job never changes, a rerun gets a number of its own
                val job = (if (refresh) null else SavedFirst.saved({ 0 }) { ActionsData.job(repository, jobId, it) }?.takeIf { !it.value.state.isActive })
                    ?: ActionsData.job(repository, jobId, refresh)
                current.update { it.copy(job = job, running = job.value.state.isActive) }
                if (job.value.state.isActive) {
                    current.update { it.copy(loading = false, problem = null) }
                    return@launch
                }
                val log = ActionsData.log(repository, job.value, refresh)
                val done = withContext(Dispatchers.Default) {
                    val parsed = LogParser.parse(log.text, job.value.steps)
                    LogState(job, parsed, LogRows.places(parsed), LogRows.firstError(parsed), log.truncated)
                }
                current.value = done
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // a missed look at a running job is no news, the next one is seconds away
                current.update { if (quiet && it.running) it.copy(loading = false) else it.copy(loading = false, problem = e.problem(AppGraph.context)) }
            }
        }
    }
}
