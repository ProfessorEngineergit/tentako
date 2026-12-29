package io.github.professorengineergit.tentako.data

import android.content.Context
import androidx.core.content.edit
import io.github.professorengineergit.tentako.core.Notification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** GitHub has no snooze, so it's local. Back at the chosen time, or earlier on new activity. */
class Snoozes(context: Context, private val clock: () -> Long = System::currentTimeMillis) {
    /** [account] null: saved before accounts were told apart */
    private data class Entry(val until: Long, val updatedAt: Long, val account: String?)

    /** the active account, for threads that don't name theirs */
    @Volatile var owner: () -> String? = { null }

    private val prefs = context.getSharedPreferences("snoozes", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(read())
    val state: StateFlow<Map<String, Long>> get() = untils
    private val untils = MutableStateFlow(current.value.mapValues { it.value.until })

    fun snooze(item: Notification, until: Long) = change { it + (item.id to Entry(until, item.updatedAt, item.account ?: owner())) }

    fun wake(id: String) = change { it - id }

    fun isSnoozed(item: Notification): Boolean {
        val entry = current.value[item.id] ?: return false
        return entry.until > clock() && item.updatedAt <= entry.updatedAt
    }

    /**
     * Drops expired ones, and threads that are gone. Only for accounts in [complete]: an inbox that failed, wasn't asked
     * for or has more pages says nothing about the threads it doesn't list.
     */
    fun prune(present: Collection<Notification>, complete: Set<String> = emptySet()) {
        val ids = present.mapTo(HashSet()) { it.id }
        change { map -> map.filter { (id, e) -> e.until > clock() && (id in ids || e.account !in complete) } }
    }

    private fun change(block: (Map<String, Entry>) -> Map<String, Entry>) {
        val next = block(current.value)
        if (next == current.value) return
        current.value = next
        untils.value = next.mapValues { it.value.until }
        prefs.edit {
            clear()
            next.forEach { (id, e) -> putString(id, listOfNotNull(e.until, e.updatedAt, e.account).joinToString(":")) }
        }
    }

    /** from a settings file. What is snoozed here already stays as it is */
    fun bring(saved: Map<String, Any>) = change { here -> parse(saved).filterValues { it.until > clock() } + here }

    private fun read(): Map<String, Entry> = parse(prefs.all)

    private fun parse(saved: Map<String, *>): Map<String, Entry> = saved.mapNotNull { (id, value) ->
        val parts = (value as? String)?.split(':', limit = 3) ?: return@mapNotNull null
        val until = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        id to Entry(until, parts.getOrNull(1)?.toLongOrNull() ?: 0, parts.getOrNull(2))
    }.toMap()

    companion object {
        /** no time, only new activity brings it back */
        const val UNTIL_NEWS = Long.MAX_VALUE
    }
}
