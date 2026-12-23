package io.github.professorengineergit.tentako.background

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.professorengineergit.tentako.MainActivity
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.ActionsJson
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.Job
import io.github.professorengineergit.tentako.core.RateLimitException
import io.github.professorengineergit.tentako.core.RunState
import io.github.professorengineergit.tentako.core.WorkflowRun
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.actions.label
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Follows one Actions run as a live notification until it finishes. On Android 16 it's a promoted Live Update:
 * one segment per job in the job's colour, the running step as text and a short "3/5" chip in the status bar.
 * Older versions get an ongoing notification with a progress bar. When the run ends it turns into a normal
 * notification that says how it went.
 */
class RunFollower(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val repo = inputData.getString(REPO)?.takeIf(GitHubLinks::isRepository) ?: return Result.failure()
        val runId = inputData.getLong(RUN, 0L).takeIf { it != 0L } ?: return Result.failure()
        val account = inputData.getString(ACCOUNT)
        val id = notificationId(runId)
        ensureChannel(applicationContext)
        // the system may stop and restart this work, that doesn't start the time again
        val started = inputData.getLong(STARTED, 0L).takeIf { it > 0 } ?: System.currentTimeMillis()
        var failures = 0
        var last: Pair<WorkflowRun, List<Job>>? = null
        while (System.currentTimeMillis() - started < MAX_MILLIS) {
            // signed out meanwhile, nobody else may ask for it. A switch changes nothing
            if (account != null && account !in AppGraph.session.accounts.value) return Result.success()
            val now = try {
                load(repo, runId, account, last)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // gone, no access any more or token expired: asking again won't help
                if (e is GitHubException && e !is RateLimitException && e.code in 401..499) break
                null
            }
            if (now == null) {
                if (++failures >= MAX_FAILURES) break
            } else {
                failures = 0
                last = now
                val (run, jobs) = now
                if (!run.state.isActive) {
                    finished(run, jobs, id)
                    return Result.success()
                }
                try {
                    setForeground(ForegroundInfo(id, live(run, jobs), foregroundType()))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: IllegalStateException) {
                    // not allowed when started again from the background. Goes on unseen, the result still comes
                }
            }
            delay(pause(System.currentTimeMillis() - started, failures))
        }
        // gave up following, the run itself may still be going
        last?.let { (run, jobs) -> stale(run, jobs, id) }
        return Result.success()
    }

    /** null = only a saved copy. The jobs alone say enough until all known ones are done */
    private suspend fun load(repo: String, runId: Long, account: String?, last: Pair<WorkflowRun, List<Job>>?): Pair<WorkflowRun, List<Job>>? {
        val api = if (account != null) AppGraph.apiFor(account) else AppGraph.api
        val path = "/repos/$repo/actions/runs/$runId"
        val jobs = api.readAll("$path/jobs?per_page=100", refresh = true, maxPages = 3) { ActionsJson.jobs(it) }
        if (jobs.stale != null) return null
        if (last != null && jobs.value.any { it.state.isActive }) return last.first to jobs.value
        val run = api.read(path, refresh = true) { ActionsJson.run(it, repo) }
        return if (run.stale != null) null else run.value to jobs.value
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val runId = inputData.getLong(RUN, 0L)
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_tentako)
            .setContentTitle(applicationContext.getString(R.string.live_run_starting))
            .setOngoing(true)
            .build()
        return ForegroundInfo(notificationId(runId), n, foregroundType())
    }

    private fun foregroundType() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0

    private fun live(run: WorkflowRun, jobs: List<Job>): Notification {
        val context = applicationContext
        val done = jobs.count { !it.state.isActive }
        val total = jobs.size.coerceAtLeast(1)
        val running = jobs.firstOrNull { it.state == RunState.IN_PROGRESS }
        val step = running?.steps?.firstOrNull { it.state == RunState.IN_PROGRESS }?.name
        val failed = jobs.count { it.state.isFailure }
        val title = context.getString(R.string.live_run_title, run.name, run.number)
        val text = when {
            step != null && running != null -> context.getString(R.string.live_run_step, running.name, step)
            running != null -> running.name
            else -> context.getString(R.string.live_run_queued)
        }
        val stop = PendingIntent.getBroadcast(
            context, notificationId(run.id),
            Intent(context, NotificationActions::class.java).setAction(ACTION_STOP).putExtra(RUN, run.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (Build.VERSION.SDK_INT >= 36) {
            val style = Notification.ProgressStyle()
                .setStyledByProgress(false)
                .setProgress(done)
                .setProgressSegments(jobs.ifEmpty { null }?.map { Notification.ProgressStyle.Segment(1).setColor(color(it.state)) }
                    ?: listOf(Notification.ProgressStyle.Segment(1).setColor(QUEUED_COLOR)))
            if (failed > 0) style.setProgressIndeterminate(false)
            val builder = Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_tentako)
                .setContentTitle(title)
                .setContentText(text)
                .setSubText(run.repository)
                .setStyle(style)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open(run))
                .addAction(Notification.Action.Builder(null, context.getString(R.string.live_run_stop), stop).build())
                .setShortCriticalText("$done/$total")
            builder.extras.putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true)
            return builder.build()
        }
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_tentako)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(run.repository)
            .setProgress(total, done, jobs.isEmpty())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open(run))
            .addAction(0, context.getString(R.string.live_run_stop), stop)
            .build()
    }

    private fun finished(run: WorkflowRun, jobs: List<Job>, id: Int) {
        val context = applicationContext
        val failed = jobs.count { it.state.isFailure }
        val text = when {
            run.state == RunState.SUCCESS && jobs.isNotEmpty() -> context.resources.getQuantityString(R.plurals.bg_run_passed, jobs.size, jobs.size)
            run.state.isFailure && failed > 0 -> context.resources.getQuantityString(R.plurals.bg_run_failed, failed, failed)
            else -> context.getString(run.state.label())
        }
        val n = NotificationCompat.Builder(context, RESULT_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_tentako)
            .setColor(color(run.state))
            .setContentTitle(context.getString(R.string.live_run_title, run.name, run.number))
            .setContentText(text)
            .setSubText(run.repository)
            .setContentIntent(open(run))
            .setAutoCancel(true)
            .addExtras(Notifier.owned(inputData.getString(ACCOUNT)))
            .build()
        post(id + 1, n)
    }

    private fun stale(run: WorkflowRun, jobs: List<Job>, id: Int) {
        val context = applicationContext
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_tentako)
            .setContentTitle(context.getString(R.string.live_run_title, run.name, run.number))
            .setContentText(context.getString(R.string.live_run_stopped_following, jobs.count { !it.state.isActive }, jobs.size))
            .setContentIntent(open(run))
            .setAutoCancel(true)
            .addExtras(Notifier.owned(inputData.getString(ACCOUNT)))
            .setSilent(true)
            .build()
        post(id + 1, n)
    }

    @android.annotation.SuppressLint("MissingPermission") // checked by canPost
    private fun post(id: Int, n: Notification) {
        if (Notifier(applicationContext).canPost()) NotificationManagerCompat.from(applicationContext).notify(id, n)
    }

    private fun open(run: WorkflowRun): PendingIntent {
        val context = applicationContext
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(run.webUrl)).setClass(context, MainActivity::class.java).setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .forAccount(context, inputData.getString(ACCOUNT))
            .ours(context)
        return PendingIntent.getActivity(context, notificationId(run.id), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun color(state: RunState): Int = when (state) {
        RunState.SUCCESS -> SUCCESS_COLOR
        RunState.FAILURE, RunState.TIMED_OUT, RunState.STARTUP_FAILURE -> FAILURE_COLOR
        RunState.IN_PROGRESS, RunState.ACTION_REQUIRED -> RUNNING_COLOR
        else -> QUEUED_COLOR
    }

    companion object {
        private const val REPO = "repo"
        private const val RUN = "run"
        private const val ACCOUNT = "account"
        private const val STARTED = "started"
        private const val TAG = "follow-run"

        /** progress, never a sound */
        private const val CHANNEL = "live_runs"

        /** how it went, the moment somebody follows a run for */
        private const val RESULT_CHANNEL = "run_results"
        const val ACTION_STOP = "io.github.professorengineergit.tentako.action.STOP_FOLLOWING"
        private const val MAX_MILLIS = 2 * 60 * 60 * 1000L

        /** about ten minutes without an answer */
        private const val MAX_FAILURES = 12

        /** most runs are over within minutes, a long one is asked less and less often */
        internal fun pause(ageMs: Long, failures: Int): Long = when {
            failures > 0 -> (failures * 20_000L).coerceAtMost(60_000L)
            ageMs < 5 * 60_000L -> 8_000L
            ageMs < 20 * 60_000L -> 15_000L
            else -> 30_000L
        }

        private val SUCCESS_COLOR = Color.rgb(0x2D, 0xA4, 0x4E)
        private val FAILURE_COLOR = Color.rgb(0xCF, 0x22, 0x2E)
        private val RUNNING_COLOR = Color.rgb(0xD2, 0x99, 0x22)
        private val QUEUED_COLOR = Color.rgb(0x6E, 0x76, 0x81)

        private fun notificationId(runId: Long) = 0x4C000000 + (runId % 0xFFFFF).toInt() * 2
        private fun workName(runId: Long) = "follow-run-$runId"

        fun follow(context: Context, repository: String, runId: Long) {
            val account = AppGraph.session.active.value
            val request = OneTimeWorkRequestBuilder<RunFollower>()
                .setInputData(workDataOf(REPO to repository, RUN to runId, ACCOUNT to account, STARTED to System.currentTimeMillis()))
                .addTag(TAG)
                .addTag("$TAG:$account")
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(workName(runId), ExistingWorkPolicy.KEEP, request)
        }

        fun stop(context: Context, runId: Long) = WorkManager.getInstance(context).cancelUniqueWork(workName(runId))

        /** runs followed as [account], null = all */
        fun stopAll(context: Context, account: String? = null) {
            WorkManager.getInstance(context).cancelAllWorkByTag(if (account == null) TAG else "$TAG:$account")
        }

        fun following(context: Context, runId: Long): Flow<Boolean> =
            WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(workName(runId)).map { infos -> infos.any { !it.state.isFinished } }

        internal fun onStop(context: Context, intent: Intent) {
            val runId = intent.getLongExtra(RUN, 0L)
            if (runId != 0L) stop(context, runId)
        }

        private fun ensureChannel(context: Context) {
            NotificationManagerCompat.from(context).createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.live_run_channel))
                    .setSound(null, null)
                    .setVibrationEnabled(false)
                    .build(),
            )
            NotificationManagerCompat.from(context).createNotificationChannel(
                NotificationChannelCompat.Builder(RESULT_CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.live_run_result_channel))
                    .build(),
            )
        }
    }
}
