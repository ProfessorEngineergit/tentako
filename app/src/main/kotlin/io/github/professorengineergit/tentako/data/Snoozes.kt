package io.github.professorengineergit.tentako.data

import android.content.Context
import androidx.core.content.edit
import io.github.professorengineergit.tentako.core.Notification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** GitHub has no snooze, so it's local. Back at the chosen time, or earlier on new activity. */
class Snoozes(context: Context, private val clock: () -> Long = System::currentTimeMillis) {
    private data class Entry(val until: Long, val updatedAt: Long)

    private val prefs = context.getSharedPreferences("snoozes", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(read())
    val state: StateFlow<Map<String, Long>> get() = untils
    private val untils = MutableStateFlow(current.value.mapValues { it.value.until })

    fun snooze(item: Notification, until: Long) = change { it + (item.id to Entry(until, item.updatedAt)) }

    fun wake(id: String) = change { it - id }

    fun isSnoozed(item: Notification): Boolean {
        val entry = current.value[item.id] ?: return false
        return entry.until > clock() && item.updatedAt <= entry.updatedAt
    }

    /** drops expired ones and threads that are gone */
    fun prune(present: Collection<Notification>) {
        val ids = present.map { it.id }.toSet()
        change { map -> map.filter { (id, e) -> id in ids && e.until > clock() } }
    }

    private fun change(block: (Map<String, Entry>) -> Map<String, Entry>) {
        val next = block(current.value)
        if (next == current.value) return
        current.value = next
        untils.value = next.mapValues { it.value.until }
        prefs.edit {
            clear()
            next.forEach { (id, e) -> putString(id, "${e.until}:${e.updatedAt}") }
        }
    }

    private fun read(): Map<String, Entry> = prefs.all.mapNotNull { (id, value) ->
        val parts = (value as? String)?.split(':') ?: return@mapNotNull null
        val until = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        id to Entry(until, parts.getOrNull(1)?.toLongOrNull() ?: 0)
    }.toMap()
}
