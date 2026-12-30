package io.github.professorengineergit.tentako.features.repos

import android.content.Context
import androidx.core.content.edit
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Session
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** whose entries lie under which name in a file on this device */
object AccountSlots {
    const val GUEST = "guest"
    const val DEMO = "demo"
    const val NOBODY = "nobody"

    fun of(kind: Session.Kind, active: String?): String = when (kind) {
        Session.Kind.ACCOUNT -> if (active == null) NOBODY else "@$active"
        Session.Kind.GUEST -> GUEST
        Session.Kind.DEMO -> DEMO
        Session.Kind.SIGNED_OUT -> NOBODY
    }

    fun key(slot: String, name: String) = "$slot/$name"

    /** [stored] without what belongs to accounts that are gone. Entries from before accounts were told apart go to the active one */
    fun settled(stored: Map<String, String>, names: Set<String>, slot: String, active: String?, accounts: List<String>): Map<String, String> {
        // in the middle of a change, the next look settles it
        if (active != null && active !in accounts) return stored
        val owner = active?.let { "@$it" } ?: slot
        val result = stored.toMutableMap()
        fun move(from: (String) -> String) = names.forEach { name ->
            result.remove(from(name))?.let { if (owner != NOBODY) result.putIfAbsent(key(owner, name), it) }
        }
        move { it }
        // the login was not known yet
        if (active != null && Session.UNKNOWN !in accounts) move { key("@${Session.UNKNOWN}", it) }
        return result.filterKeys { !it.startsWith("@") || it.drop(1).substringBeforeLast('/') in accounts }
    }
}

/** [T] for each account by itself: nothing of one shows up under another or after signing out */
internal class PerAccount<T>(private val file: String, private val names: Set<String>, private val read: ((String) -> String?) -> T, private val write: (T) -> Map<String, String>) {
    private val prefs by lazy { AppGraph.context.getSharedPreferences(file, Context.MODE_PRIVATE) }
    private var slot = ""
    private val current by lazy {
        slot = AppGraph.session.run { AccountSlots.of(state.value, active.value) }
        settle()
        MutableStateFlow(load(slot)).also {
            AppGraph.scope.launch { AppGraph.session.run { combine(state, active, accounts) { _, _, _ -> } }.collect { follow() } }
        }
    }
    val state: StateFlow<T> get() = current

    @Synchronized
    fun update(change: (T) -> T) {
        follow()
        val next = change(current.value)
        if (next == current.value) return
        current.value = next
        save(slot, next)
    }

    /** what lies under [name], for every account */
    @Synchronized
    fun stored(name: String): Map<String, String> {
        follow()
        return prefs.all.mapNotNull { (key, value) -> if (key.endsWith("/$name") && value is String) key.removeSuffix("/$name") to value else null }.toMap()
    }

    /** also for an account that is not the active one */
    @Synchronized
    fun updateSlot(of: String, change: (T) -> T) {
        follow()
        if (of == slot) update(change) else save(of, change(load(of)))
    }

    /** for every account on this device */
    @Synchronized
    fun updateAll(change: (T) -> T) {
        update(change)
        prefs.all.keys.filter { '/' in it }.map { it.substringBeforeLast('/') }.toSet().minus(slot).forEach { save(it, change(load(it))) }
    }

    @Synchronized
    private fun follow() {
        val state = current
        val now = AppGraph.session.run { AccountSlots.of(this.state.value, active.value) }
        settle()
        if (now == slot) return
        slot = now
        state.value = load(now)
    }

    private fun settle() {
        val stored = prefs.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()
        val next = AppGraph.session.run { AccountSlots.settled(stored, names, AccountSlots.of(state.value, active.value), active.value, accounts.value) }
        if (next == stored) return
        prefs.edit {
            (stored.keys - next.keys).forEach { remove(it) }
            next.forEach { (key, value) -> if (stored[key] != value) putString(key, value) }
        }
    }

    private fun load(slot: String): T = read { prefs.getString(AccountSlots.key(slot, it), null) }

    private fun save(slot: String, value: T) = prefs.edit { write(value).forEach { (name, text) -> putString(AccountSlots.key(slot, name), text) } }
}
