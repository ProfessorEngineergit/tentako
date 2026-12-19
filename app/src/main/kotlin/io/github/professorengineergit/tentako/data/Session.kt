package io.github.professorengineergit.tentako.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Signed-in accounts (one active) or the demo, which never talks to GitHub. Tokens encrypted in [TokenStore]. */
class Session(context: Context) {
    enum class Kind { SIGNED_OUT, DEMO, ACCOUNT }

    private val tokens = TokenStore(context)
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private val accountList = MutableStateFlow(prefs.getString(ACCOUNTS, null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty())
    private val activeLogin = MutableStateFlow(prefs.getString(ACTIVE, null))

    init {
        // pre multi-account there was one token without a login. Keep it, login gets filled in later ([rename])
        if (accountList.value.isEmpty()) {
            tokens.load(TokenStore.LEGACY)?.let { legacy ->
                tokens.save(TokenStore.nameOf(UNKNOWN), legacy)
                tokens.clear(TokenStore.LEGACY)
                saveAccounts(listOf(UNKNOWN), UNKNOWN)
            }
        }
    }

    @Volatile var token: String? = activeLogin.value?.let { tokens.load(TokenStore.nameOf(it)) }
        private set
    private val current = MutableStateFlow(
        when {
            token != null -> Kind.ACCOUNT
            prefs.getBoolean("demo", false) -> Kind.DEMO
            else -> Kind.SIGNED_OUT
        },
    )
    val state: StateFlow<Kind> = current.asStateFlow()
    val demo: Boolean get() = current.value == Kind.DEMO

    /** in the order added */
    val accounts: StateFlow<List<String>> = accountList.asStateFlow()
    /** [UNKNOWN] until the login is known */
    val active: StateFlow<String?> = activeLogin.asStateFlow()

    fun tokenFor(login: String): String? = if (login == activeLogin.value) token else tokens.load(TokenStore.nameOf(login))

    /** while a sign-in is being checked, before saving */
    fun tryToken(value: String?) {
        token = value
    }

    /** also renews; makes it active */
    fun signIn(value: String, login: String) {
        tokens.save(TokenStore.nameOf(login), value)
        token = value
        prefs.edit { putBoolean("demo", false) }
        // signing in again with the old single token just names that account
        val stale = if (UNKNOWN in accountList.value && tokens.load(TokenStore.nameOf(UNKNOWN)) == value) {
            tokens.clear(TokenStore.nameOf(UNKNOWN)); setOf(UNKNOWN)
        } else emptySet()
        saveAccounts(accountList.value.filter { it != login && it !in stale } + login, login)
        current.value = Kind.ACCOUNT
    }

    /** caller clears what belonged to the previous account */
    fun switchTo(login: String): Boolean {
        if (login !in accountList.value || login == activeLogin.value) return false
        val value = tokens.load(TokenStore.nameOf(login)) ?: return false
        token = value
        saveAccounts(accountList.value, login)
        return true
    }

    /** names the legacy single-token account once its login is known */
    fun rename(from: String, to: String) {
        if (from !in accountList.value || to.isEmpty()) return
        val value = tokens.load(TokenStore.nameOf(from)) ?: return
        tokens.save(TokenStore.nameOf(to), value)
        tokens.clear(TokenStore.nameOf(from))
        val list = accountList.value.map { if (it == from) to else it }.distinct()
        saveAccounts(list, if (activeLogin.value == from) to else activeLogin.value)
    }

    fun startDemo() {
        prefs.edit { putBoolean("demo", true) }
        current.value = Kind.DEMO
    }

    /** Returns whether another account took over. */
    fun signOut(): Boolean {
        val gone = activeLogin.value
        if (gone != null) tokens.clear(TokenStore.nameOf(gone))
        val left = accountList.value - listOfNotNull(gone).toSet()
        val next = left.firstOrNull()
        saveAccounts(left, next)
        token = next?.let { tokens.load(TokenStore.nameOf(it)) }
        prefs.edit { putBoolean("demo", false) }
        current.value = if (token != null) Kind.ACCOUNT else Kind.SIGNED_OUT
        return token != null
    }

    private fun saveAccounts(list: List<String>, active: String?) {
        prefs.edit {
            putString(ACCOUNTS, list.joinToString("\n"))
            if (active == null) remove(ACTIVE) else putString(ACTIVE, active)
        }
        accountList.value = list
        activeLogin.value = active
    }

    companion object {
        /** not a valid GitHub login, so it can stand in for an unknown one */
        const val UNKNOWN = "?"
        private const val ACCOUNTS = "accounts"
        private const val ACTIVE = "active"
    }
}
