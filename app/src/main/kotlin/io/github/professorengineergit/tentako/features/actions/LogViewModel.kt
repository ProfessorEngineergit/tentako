package io.github.professorengineergit.tentako.features.actions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.core.Job
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job as Task

data class LogState(
    val job: Loaded<Job>? = null,
    val log: ParsedLog? = null,
    val text: String? = null,
    val truncated: Boolean = false,
    val loading: Boolean = false,
    val problem: Problem? = null,
    /** GitHub has no log until the job finishes */
    val running: Boolean = false,
)

/** downloaded once, parsed off the main thread */
class LogViewModel(val repository: String, val jobId: Long) : ViewModel() {
    private val current = MutableStateFlow(LogState())
    val state: StateFlow<LogState> = current.asStateFlow()
    private var task: Task? = null

    init {
        load(refresh = false)
    }

    fun load(refresh: Boolean) {
        task?.cancel()
        current.update { it.copy(loading = true, problem = null) }
        task = viewModelScope.launch {
            try {
                val job = ActionsData.job(repository, jobId, refresh)
                current.update { it.copy(job = job, running = job.value.state.isActive) }
                if (job.value.state.isActive) {
                    current.update { it.copy(loading = false) }
                    return@launch
                }
                val log = ActionsData.log(repository, job.value, refresh)
                val parsed = withContext(Dispatchers.Default) { LogParser.parse(log.text, job.value.steps) }
                current.update { it.copy(log = parsed, text = log.text, truncated = log.truncated, loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(loading = false, problem = e.problem(AppGraph.context)) }
            }
        }
    }
}
