package io.github.professorengineergit.tentako.features.actions

import io.github.professorengineergit.tentako.core.RunState
import io.github.professorengineergit.tentako.core.SavedOnly
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import io.github.professorengineergit.tentako.core.ActionsApi
import io.github.professorengineergit.tentako.core.ActionsJson
import io.github.professorengineergit.tentako.core.Annotation
import io.github.professorengineergit.tentako.core.Artifact
import io.github.professorengineergit.tentako.core.Branch
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.Http
import io.github.professorengineergit.tentako.core.Job
import io.github.professorengineergit.tentako.core.JobLog
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.PendingDeployment
import io.github.professorengineergit.tentako.core.Workflow
import io.github.professorengineergit.tentako.core.WorkflowRun
import io.github.professorengineergit.tentako.data.AppGraph
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RunsPage(val runs: List<WorkflowRun>, val total: Int)

/** GitHub or [ActionsDemo]. Shared client, so ETag-cached and works offline */
object ActionsData {
    const val PER_PAGE = 30
    private val api get() = AppGraph.api
    private val demo get() = AppGraph.session.demo
    private fun now() = System.currentTimeMillis()
    private fun <T> demo(value: T) = Loaded(value, now(), null)

    /** logs skip the disk cache; finished ones are saved to files instead */
    private val logs by lazy { ActionsApi({ AppGraph.session.token }, Http.client(null, AppGraph.limits)) }
    // keyed by token so switching accounts never reuses the old login
    private var me: Pair<String?, String>? = null

    private fun check(repository: String) = require(GitHubLinks.isRepository(repository)) { "Not a repository: $repository" }

    suspend fun viewer(): String? {
        if (demo) return "you"
        val token = AppGraph.session.token
        me?.takeIf { it.first == token }?.let { return it.second }
        return try {
            api.viewer().also { me = token to it }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun workflows(repo: String, refresh: Boolean): Loaded<List<Workflow>> {
        check(repo)
        if (demo) return demo(ActionsDemo.workflows(repo))
        return api.readAll("/repos/$repo/actions/workflows?per_page=100", refresh, maxPages = 3) { ActionsJson.workflows(it) }
    }

    suspend fun runs(repo: String, filter: RunFilter, page: Int, refresh: Boolean): Loaded<RunsPage> {
        check(repo)
        if (demo) {
            val file = filter.workflowFile
            val all = ActionsDemo.runs(repo).filter { run ->
                (filter.workflowId == null || run.workflowId == filter.workflowId) &&
                    (file == null || run.path?.endsWith("/$file") == true) &&
                    (filter.branch == null || run.branch == filter.branch) &&
                    (filter.event == null || run.event == filter.event) &&
                    (filter.actor == null || run.actor == filter.actor) &&
                    (filter.status == null || run.state.name.equals(filter.status, ignoreCase = true) ||
                        (filter.status == "completed" && !run.state.isActive))
            }
            return demo(RunsPage(if (page == 1) all else emptyList(), all.size))
        }
        // API takes the workflow id or its file name
        val workflow = filter.workflowId?.toString() ?: filter.workflowFile?.let { URLEncoder.encode(it, "UTF-8") }
        val base = workflow?.let { "/repos/$repo/actions/workflows/$it/runs" } ?: "/repos/$repo/actions/runs"
        return api.read("$base?${filter.query(page, PER_PAGE)}", refresh) { RunsPage(ActionsJson.runs(it, repo), ActionsJson.runsTotal(it)) }
    }

    /** GitHub names no run in its notifications, only the workflow, the branch, how it ended and when. [about]: those, as in the link */
    suspend fun ended(repo: String, about: List<String>, refresh: Boolean): Loaded<Long?> {
        val at = about.getOrNull(2)?.toLongOrNull() ?: 0
        val filter = RunFilter.parse(about[0], null)
        var page = runs(repo, filter, 1, refresh)
        // from before it ended: an older run would look like the right one
        if (page.fetchedAt < at) {
            currentCoroutineContext()[SavedOnly]?.let { throw it.miss() }
            page = runs(repo, filter, 1, true)
        }
        return Loaded(endedRun(page.value.runs, about[1], at, about.getOrNull(3)), page.fetchedAt, page.stale)
    }

    internal fun endedRun(runs: List<WorkflowRun>, workflow: String, at: Long, outcome: String?): Long? {
        val mine = runs.filter { it.name == workflow && it.createdAt <= at }
        val ended = mine.filter { !it.state.isActive && it.updatedAt <= at + 60_000 && ended(it.state, outcome) }.maxByOrNull { it.updatedAt }
        if (ended != null && at - ended.updatedAt < 10 * 60_000) return ended.id
        // nothing ended around then: it was run again since, that moves its time
        return (mine.filter { it.updatedAt > at }.maxByOrNull { it.createdAt } ?: ended)?.id
    }

    private fun ended(state: RunState, outcome: String?) = when (outcome) {
        "failed" -> state.isFailure
        "succeeded" -> state == RunState.SUCCESS
        "cancelled" -> state == RunState.CANCELLED
        else -> true
    }

    /** what the run's page shows first. [all]: also the log somebody opens next */
    suspend fun warm(repo: String, id: Long, all: Boolean) = coroutineScope {
        launch { run(repo, id, null, false).let { artifacts(repo, it.value, false) } }
        val failed = jobs(repo, id, null, false).value.firstOrNull { it.state.isFailure } ?: return@coroutineScope
        annotations(repo, failed, false)
        if (!all) return@coroutineScope
        job(repo, failed.id, false)
        log(repo, failed, false)
    }

    suspend fun run(repo: String, id: Long, attempt: Int?, refresh: Boolean): Loaded<WorkflowRun> {
        check(repo)
        if (demo) return demo(ActionsDemo.runs(repo).firstOrNull { it.id == id } ?: ActionsDemo.runs(repo).first().copy(id = id))
        val path = if (attempt != null) "/repos/$repo/actions/runs/$id/attempts/$attempt" else "/repos/$repo/actions/runs/$id"
        return api.read(path, refresh) { ActionsJson.run(it, repo) }
    }

    suspend fun jobs(repo: String, run: WorkflowRun, attempt: Int?, refresh: Boolean) = jobs(repo, run.id, attempt, refresh)

    suspend fun jobs(repo: String, runId: Long, attempt: Int?, refresh: Boolean): Loaded<List<Job>> {
        check(repo)
        if (demo) return demo(ActionsDemo.jobs(repo, run(repo, runId, attempt, false).value))
        val path = if (attempt != null) "/repos/$repo/actions/runs/$runId/attempts/$attempt/jobs?per_page=100"
        else "/repos/$repo/actions/runs/$runId/jobs?per_page=100"
        return api.readAll(path, refresh, maxPages = 3) { ActionsJson.jobs(it) }
    }

    suspend fun job(repo: String, jobId: Long, refresh: Boolean): Loaded<Job> {
        check(repo)
        if (demo) {
            val all = ActionsDemo.runs(repo).flatMap { ActionsDemo.jobs(repo, it) }
            return demo(all.firstOrNull { it.id == jobId } ?: all.first { it.state.isFailure })
        }
        return api.read("/repos/$repo/actions/jobs/$jobId", refresh) { ActionsJson.job(it) }
    }

    suspend fun annotations(repo: String, job: Job, refresh: Boolean): List<Annotation> {
        if (demo) return ActionsDemo.annotations(repo, job)
        val checkRun = job.checkRunId ?: return emptyList()
        return api.read("/repos/$repo/check-runs/$checkRun/annotations?per_page=50", refresh) { ActionsJson.annotations(it) }.value
    }

    suspend fun artifacts(repo: String, run: WorkflowRun, refresh: Boolean): List<Artifact> {
        if (demo) return ActionsDemo.artifacts(run)
        return api.readAll("/repos/$repo/actions/runs/${run.id}/artifacts?per_page=100", refresh, maxPages = 3) { ActionsJson.artifacts(it) }.value
    }

    suspend fun pendingDeployments(repo: String, run: WorkflowRun, refresh: Boolean): List<PendingDeployment> {
        if (demo) return ActionsDemo.pendingDeployments(run)
        return api.read("/repos/$repo/actions/runs/${run.id}/pending_deployments", refresh) { ActionsJson.pendingDeployments(it) }.value
    }

    suspend fun branches(repo: String): Pair<List<Branch>, String?> {
        check(repo)
        if (demo) return ActionsDemo.branches() to "main"
        val default = runCatching { api.read("/repos/$repo") { ActionsJson.defaultBranch(it) }.value }.getOrNull()
        val branches = api.readAll("/repos/$repo/branches?per_page=100", false, maxPages = 3) { ActionsJson.branches(it) }.value
        return branches to default
    }

    suspend fun workflowFile(repo: String, path: String, ref: String?): String {
        check(repo)
        if (demo) return ActionsDemo.workflowFile(path)
        require(path.startsWith(".github/workflows/") && path.split('/').none { it == ".." }) { "Not a workflow file: $path" }
        val encoded = path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val query = ref?.let { "?ref=" + URLEncoder.encode(it, "UTF-8") }.orEmpty()
        return api.read("/repos/$repo/contents/$encoded$query", accept = GitHubApi.RAW) { it }.value
    }

    /** finished logs never change, so saved after the first download */
    suspend fun log(repo: String, job: Job, refresh: Boolean): JobLog {
        check(repo)
        if (demo) return JobLog(ActionsDemo.log(job), false, null)
        val maxBytes = ActionsSettingsStore.value.maxLogMegabytes * 1024L * 1024L
        val file = logFile(repo, job.id)
        if (!refresh) {
            withContext(Dispatchers.IO) { savedLog(file, maxBytes) }?.let { return it }
        }
        val log = logs.jobLog(repo, job.id, maxBytes)
        if (!job.state.isActive) {
            withContext(Dispatchers.IO) {
                runCatching { saveLog(file, log, maxBytes) }
                pruneLogs(file.parentFile)
            }
        }
        return log
    }

    private fun cutMarker(file: File) = File(file.path + ".cut")

    /** null when there is none, or when a higher limit would show more */
    internal fun savedLog(file: File, maxBytes: Long): JobLog? {
        if (!file.isFile) return null
        val marker = cutMarker(file)
        val cutAt = if (marker.isFile) runCatching { marker.readText().trim().toLong() }.getOrDefault(0L) else null
        if (cutAt != null && cutAt < maxBytes) return null
        return runCatching { JobLog(file.readText(), cutAt != null, null) }.getOrNull()
    }

    /** renamed once complete, half a log would look like all of it */
    internal fun saveLog(file: File, log: JobLog, maxBytes: Long) {
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        try {
            part.writeText(log.text)
            file.delete()
            if (log.truncated) cutMarker(file).writeText(maxBytes.toString()) else cutMarker(file).delete()
            if (!part.renameTo(file)) throw IOException("could not save the log")
        } finally {
            part.delete()
        }
    }

    /** private code can be in there, so gone with the account */
    fun clearLogs() {
        me = null
        logDir().deleteRecursively()
    }

    private fun logDir() = File(AppGraph.context.cacheDir, "actions-logs")

    private fun logFile(repo: String, jobId: Long): File {
        val hash = MessageDigest.getInstance("SHA-256").digest("${Hosts.web}/$repo".toByteArray()).take(8).joinToString("") { "%02x".format(it) }
        return File(logDir(), "$hash-$jobId.log")
    }

    /** newest only */
    private fun pruneLogs(dir: File?) {
        val files = dir?.listFiles { f -> f.name.endsWith(".log") }?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        files.forEachIndexed { i, f ->
            total += f.length()
            if (i >= 30 || total > 40L * 1024 * 1024) {
                f.delete()
                File(f.path + ".cut").delete()
            }
        }
    }
}
