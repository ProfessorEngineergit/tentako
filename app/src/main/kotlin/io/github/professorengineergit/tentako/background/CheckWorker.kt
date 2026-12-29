package io.github.professorengineergit.tentako.background

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.data.Session
import java.io.IOException
import java.time.LocalTime
import kotlin.coroutines.cancellation.CancellationException

/** uses the cached ETag, so an unchanged inbox is free. Any trouble = do nothing, wait for the next run. Never notifies on failure */
class CheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (AppGraph.session.state.value != Session.Kind.ACCOUNT) return Result.success()
        // flush offline changes first, so a thread marked done isn't announced again
        try {
            AppGraph.outbox.flush()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // outbox retries on its own
        }
        val accounts = AppGraph.session.accounts.value
        val notifier = Notifier(applicationContext)
        val force = inputData.getBoolean(FORCE, false)
        for (account in accounts) {
            // all accounts notify; one failing doesn't stop the others
            check(account, notifier, force)
        }
        BackgroundSync.soon(applicationContext, AppGraph.settings.value, chained = inputData.getBoolean(CHAINED, false))
        return Result.success()
    }

    private suspend fun check(account: String, notifier: Notifier, force: Boolean) {
        val state = BackgroundState(applicationContext, account)
        val isActive = account == AppGraph.session.active.value
        val login = Session.loginOf(account).takeIf { account != Session.UNKNOWN }
        val api = AppGraph.apiFor(account)
        val now = System.currentTimeMillis()
        val interval = maxOf(api.pollIntervalSeconds, state.pollIntervalSeconds)
        if (!force && NotificationRules.tooSoon(now, state.lastCheck, interval)) return

        val loaded = try {
            api.notifications(includeRead = false, refresh = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            // incl. RateLimitException, OfflineException
            return
        }
        if (loaded.stale != null) return
        // switched or signed out meanwhile, the answer may be another account's
        if (isActive != (account == AppGraph.session.active.value) || account !in AppGraph.session.accounts.value) return
        state.lastCheck = now
        state.pollIntervalSeconds = api.pollIntervalSeconds

        val settings = AppGraph.settings.value
        val handled = AppGraph.outbox.state.value
            .filter { it.kind == Outbox.Kind.DONE || it.kind == Outbox.Kind.READ }
            .mapNotNullTo(HashSet()) { it.threadId }
        // written on every one, the active account may be another by the time it is tapped
        val items = if (login == null) loaded.value else loaded.value.map { it.copy(account = account) }
        val decision = NotificationRules.decide(
            items = items,
            notified = state.notified(),
            reasons = settings.notifyReasons,
            wanted = { NotificationRules.wanted(it, settings.notifyReasons, login, settings.notifyOwnRepos, settings.quietBots) },
            // no permission: only record, so granting it later doesn't flood
            firstCheck = state.firstCheck || !notifier.canPost(),
            skip = { it.id in handled || AppGraph.snoozes.isSnoozed(it) },
        )
        val silent = NotificationRules.isQuiet(LocalTime.now().hour, settings.quietFrom, settings.quietUntil)
        decision.gone.forEach(notifier::cancel)
        notifier.post(decision.post, silent, previews(api, decision.post))
        notifier.updateSummary(silent, added = decision.post.map { it.id }, removed = decision.gone)
        state.saveNotified(decision.notified)
    }

    companion object {
        const val FORCE = "force"
        const val CHAINED = "chained"
    }

    /** one small request per thread, newest few only. Failures just mean no text */
    private suspend fun previews(api: io.github.professorengineergit.tentako.core.GitHubApi, items: List<io.github.professorengineergit.tentako.core.Notification>): Map<String, io.github.professorengineergit.tentako.core.CommentPreview> {
        val out = HashMap<String, io.github.professorengineergit.tentako.core.CommentPreview>()
        for (item in items.sortedByDescending { it.updatedAt }.take(NotificationRules.MAX_PREVIEWS)) {
            val url = item.latestCommentUrl ?: continue
            try {
                api.latestComment(url)?.let { out[item.id] = it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        return out
    }
}
