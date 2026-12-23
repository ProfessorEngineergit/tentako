package io.github.professorengineergit.tentako.data

import android.content.Context
import androidx.core.content.edit
import io.github.professorengineergit.tentako.core.Notification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Threads marked done here. GitHub still lists them when read ones are asked for and doesn't say
 * they are done, so they are remembered. New activity brings a thread back.
 */
class DoneThreads(context: Context) {
    private val prefs = context.getSharedPreferences("done_threads", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(prefs.all.mapNotNull { (id, at) -> (at as? Long)?.let { id to it } }.toMap())
    /** thread id -> done up to this time */
    val state: StateFlow<Map<String, Long>> = current.asStateFlow()

    fun add(threads: Map<String, Long>) = save(trim(current.value + threads))

    fun remove(ids: Set<String>) = save(current.value - ids)

    fun hides(item: Notification): Boolean = isDone(current.value, item)

    fun clear() = save(emptyMap())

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

        fun isDone(done: Map<String, Long>, item: Notification): Boolean = done[item.id]?.let { item.updatedAt <= it } == true

        fun trim(done: Map<String, Long>, max: Int = MAX): Map<String, Long> =
            if (done.size <= max) done else done.entries.sortedByDescending { it.value }.take(max).associate { it.toPair() }
    }
}
