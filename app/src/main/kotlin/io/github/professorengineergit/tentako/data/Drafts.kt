package io.github.professorengineergit.tentako.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** unsent text survives closing the app and belongs to the account it was written with */
class Drafts(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("drafts", Context.MODE_PRIVATE))

    /** active login, null for guests and while unknown */
    @Volatile var owner: () -> String? = { null }

    private fun own(key: String, login: String? = owner()) = if (login == null) key else "$MARK$login$MARK$key"

    /** drafts from before accounts were kept apart have no mark and go to whoever opens them first */
    fun get(key: String): String = prefs.getString(own(key), null) ?: prefs.getString(key, "").orEmpty()

    private val bumps = MutableStateFlow(0)
    /** bumps on every change, so screens can show "continue draft" right away */
    val changes: StateFlow<Int> = bumps

    /** [login]: whose draft, for text coming back from the outbox */
    fun put(key: String, text: String, login: String? = owner()) {
        prefs.edit {
            remove(key)
            if (text.isBlank()) remove(own(key, login)) else putString(own(key, login), text)
        }
        bumps.update { it + 1 }
    }

    fun any(): Boolean = prefs.all.keys.any { mine(it, owner()) }

    /** one account's, null = everyone's */
    fun clear(login: String?) {
        val gone = prefs.all.keys.filter { login == null || mine(it, login) }
        prefs.edit { gone.forEach(::remove) }
        bumps.update { it + 1 }
    }

    /** the ones the active account sees */
    fun clearMine() {
        val gone = prefs.all.keys.filter { mine(it, owner()) }
        prefs.edit { gone.forEach(::remove) }
        bumps.update { it + 1 }
    }

    private fun mine(name: String, login: String?) = !name.startsWith(MARK) || (login != null && name.startsWith("$MARK$login$MARK"))

    companion object {
        // can't be part of a login or a key
        private const val MARK = "\u0001"

        fun comment(repository: String, number: Int) = "comment:$repository#$number"
    }
}
