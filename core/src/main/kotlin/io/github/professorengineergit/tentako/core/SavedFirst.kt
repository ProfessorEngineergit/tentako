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
        writtenAt: (() -> Long)? = null,
        load: suspend (refresh: Boolean) -> Loaded<T>,
        show: (Loaded<T>) -> Unit,
    ) {
        val usable = if (refresh) null else copy(writtenAt, load)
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

    /**
     * For screens put together from many answers: runs [fill] once with only what is saved on the phone, so it is on
     * screen before GitHub is asked. [main] is the answer that decides: without a saved copy of it, or with something
     * written since, nothing is shown. Parts that are missing have to be taken as such by [fill].
     */
    suspend fun fill(main: suspend () -> Loaded<*>, writtenAt: (() -> Long)? = null, fill: suspend () -> Unit): Boolean {
        copy(writtenAt) { main() } ?: return false
        return try {
            withContext(SavedOnly()) { fill() }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    /** the saved copy, or null if there is none, it is incomplete, or something was written since */
    suspend fun <T> saved(writtenAt: (() -> Long)? = null, load: suspend (Boolean) -> Loaded<T>): Loaded<T>? =
        copy(writtenAt, load)?.first

    /**
     * The whole saved result and its age (null: it needs nothing from GitHub). Null if any part is missing, or if we
     * changed something in it since: it would flash the old state.
     */
    private suspend fun <T> copy(writtenAt: (() -> Long)?, load: suspend (Boolean) -> Loaded<T>): Pair<Loaded<T>, Long?>? {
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
        if (oldest != null && (if (writtenAt != null) oldest <= writtenAt() else only.outdated)) return null
        return (if (oldest == null) result else result.copy(fetchedAt = minOf(oldest, result.fetchedAt))) to oldest
    }
}
