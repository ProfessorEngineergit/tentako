package io.github.professorengineergit.tentako.core

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.withContext

/** What is saved on the phone right away, GitHub's answer when it is there. */
object SavedFirst {
    /** younger than this and nothing written since: no need to ask again, the lists preload what is about to be opened */
    const val FRESH_MS = 45_000L

    /**
     * Calls [show] once or twice. With [refresh] only GitHub's answer counts. Throws what [load] throws, unless a
     * saved copy is on screen and GitHub simply couldn't be reached: then that copy stays, marked as such.
     */
    suspend fun <T> run(
        refresh: Boolean,
        clock: () -> Long = System::currentTimeMillis,
        writtenAt: () -> Long = { Writes.lastAt },
        load: suspend (refresh: Boolean) -> Loaded<T>,
        show: (Loaded<T>) -> Unit,
    ) {
        val saved = if (refresh) null else saved(load)
        // something was sent since: it would flash the old state
        val usable = saved?.takeIf { it.second == null || it.second!! > writtenAt() }
        if (usable != null) {
            show(usable.first)
            val at = usable.second ?: return
            if (clock() - at in 0 until FRESH_MS) return
        }
        val answer = try {
            load(refresh)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val why = when (e) {
                is RateLimitException -> Staleness.RATE_LIMITED
                is OfflineException -> Staleness.OFFLINE
                else -> throw e
            }
            show((usable ?: throw e).first.copy(stale = why))
            return
        }
        show(answer)
    }

    /** the whole saved result and its age (null: it needs nothing from GitHub), or null if any part is missing */
    private suspend fun <T> saved(load: suspend (Boolean) -> Loaded<T>): Pair<Loaded<T>, Long?>? {
        val only = SavedOnly()
        val result = try {
            withContext(only) { load(false) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        if (only.missed) return null
        val oldest = only.oldest
        return (if (oldest == null) result else result.copy(fetchedAt = minOf(oldest, result.fetchedAt))) to oldest
    }
}
