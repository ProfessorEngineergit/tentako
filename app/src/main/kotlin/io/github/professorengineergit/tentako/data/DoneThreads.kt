package io.github.professorengineergit.tentako.data

import android.content.Context
import androidx.core.content.edit
import io.github.professorengineergit.tentako.core.Notification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Threads marked done here, for as long as GitHub's list (or the saved copy of it) still has them.
 * New activity brings a thread back.
 */
class DoneThreads(context: Context, private val clock: () -> Long = System::currentTimeMillis) {
    private val prefs = context.getSharedPreferences("done_threads", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(prefs.all.mapNotNull { (id, at) -> (at as? Long)?.let { id to it } }.toMap())
    /** thread id -> done up to this time */
    val state: StateFlow<Map<String, Long>> = current.asStateFlow()

    /** thread id -> state it was sent to GitHub once more for */
    private val again = context.getSharedPreferences("done_again", Context.MODE_PRIVATE)
    private val markedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun add(threads: Map<String, Long>) {
        val now = clock()
        threads.keys.forEach { markedAt[it] = now }
        save(trim(current.value + threads))
    }

    /**
     * [listed] is what GitHub still has in the inbox. What is done here should not be in it, so it didn't get through or
     * was undone there. @return those to send once more. Still unread after that: GitHub is right and the thread is back
     */
    @Synchronized
    fun unsettled(listed: List<Notification>, waiting: Set<String>): List<Notification> {
        val now = clock()
        val left = listed.filter { hides(it) && it.id !in waiting && now - (markedAt[it.id] ?: 0) > SETTLE_MS }
        val (tried, open) = left.partition { again.getLong(it.id, -1) == it.updatedAt }
        remove(tried.filter { it.unread }.mapTo(HashSet()) { it.id })
        val send = open.sortedByDescending { it.updatedAt }.take(MAX_AGAIN)
        again.edit {
            (again.all.keys - current.value.keys).forEach(::remove)
            send.forEach { putLong(it.id, it.updatedAt) }
        }
        send.forEach { markedAt[it.id] = now }
        return send
    }

    fun remove(ids: Set<String>) = save(current.value - ids)

    fun hides(item: Notification): Boolean = isDone(current.value, item)

    fun clear() {
        again.edit { clear() }
        markedAt.clear()
        save(emptyMap())
    }

    @Synchronized
    private fun save(next: Map<String, Long>) {
        val before = current.value
        if (next == before) return
        current.value = next
        prefs.edit {
            (before.keys - next.keys).forEach(::remove)
            next.forEach { (id, at) -> if (before[id] != at) putLong(id, at) }
        }
    }

    companion object {
        // the inbox loads 150 threads per account, older ones never show up again
        const val MAX = 1000

        // GitHub's list lags behind
        private const val SETTLE_MS = 3 * 60_000L
        // per load, GitHub slows down who writes too much at once
        private const val MAX_AGAIN = 20

        fun isDone(done: Map<String, Long>, item: Notification): Boolean = done[item.id]?.let { item.updatedAt <= it } == true

        fun trim(done: Map<String, Long>, max: Int = MAX): Map<String, Long> =
            if (done.size <= max) done else done.entries.sortedByDescending { it.value }.take(max).associate { it.toPair() }
    }
}
