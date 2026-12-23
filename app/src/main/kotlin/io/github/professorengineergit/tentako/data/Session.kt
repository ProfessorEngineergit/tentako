package io.github.professorengineergit.tentako.data

import android.content.Context
import androidx.core.content.edit
import io.github.professorengineergit.tentako.core.Hosts
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Signed-in accounts (one active) or the demo, which never talks to GitHub. Tokens encrypted in [TokenStore].
 *
 * An account goes by its key: the login, or "login@host" when that login is already taken by an account on
 * another server. Keys never change while the account is signed in. For people and for GitHub use [loginOf].
 */
class Session(context: Context, private val tokens: Tokens = TokenStore(context)) {
    /** GUEST: real GitHub without a token, public repositories only, 60 requests an hour */
    enum class Kind { SIGNED_OUT, DEMO, ACCOUNT, GUEST }

    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private val accountList = MutableStateFlow(prefs.getString(ACCOUNTS, null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty())
    private val activeKey = MutableStateFlow(prefs.getString(ACTIVE, null))

    init {
        // pre multi-account there was one token without a login. Keep it, login gets filled in later ([rename])
        if (accountList.value.isEmpty() && tokens.has(TokenStore.LEGACY)) {
            tokens.load(TokenStore.LEGACY)?.let { legacy ->
                tokens.save(TokenStore.nameOf(UNKNOWN), legacy)
                tokens.clear(TokenStore.LEGACY)
                saveAccounts(listOf(UNKNOWN), UNKNOWN)
            }
        }
        Hosts.use(activeKey.value?.let(::serverOf))
    }

    /** of the active account. The first call may have to wait for the Keystore */
    val token: String? get() = activeKey.value?.let(::tokenFor)

    /** GitHub Enterprise Server of that account, null for github.com */
    fun serverOf(account: String): String? = prefs.getString("server:$account", null)

    private val current = MutableStateFlow(
        if (activeKey.value?.let { tokens.has(TokenStore.nameOf(it)) } == true) Kind.ACCOUNT else withoutAccount(),
    )
    val state: StateFlow<Kind> = current.asStateFlow()
    val demo: Boolean get() = current.value == Kind.DEMO
    val guest: Boolean get() = current.value == Kind.GUEST

    /** keys, in the order added */
    val accounts: StateFlow<List<String>> = accountList.asStateFlow()

    /** key, [UNKNOWN] until the login is known */
    val active: StateFlow<String?> = activeKey.asStateFlow()

    /** key of the active account, null while its login is unknown */
    val account: String? get() = activeKey.value?.takeIf { it != UNKNOWN }

    /** what GitHub calls the active account, null while unknown */
    val login: String? get() = account?.let(::loginOf)

    /** tells accounts apart even if one login was signed out on one server and in again on another */
    val owner: String? get() = activeKey.value?.let { "$it ${serverOf(it).orEmpty()}" }

    init {
        // decrypt before the first request asks for it, but not on the main thread
        val key = activeKey.value
        if (current.value == Kind.ACCOUNT && key != null) {
            thread(name = "token") {
                // the Keystore lost its key, only signing in again helps
                if (tokenFor(key) == null && activeKey.value == key) current.compareAndSet(Kind.ACCOUNT, withoutAccount())
            }
        }
    }

    private fun withoutAccount() = when {
        prefs.getBoolean("demo", false) -> Kind.DEMO
        prefs.getBoolean("guest", false) -> Kind.GUEST
        else -> Kind.SIGNED_OUT
    }

    fun tokenFor(account: String): String? = tokens.load(TokenStore.nameOf(account))

    /** also renews; makes it active. Returns the account's key */
    fun signIn(value: String, login: String, server: String? = null): String {
        val normalized = Hosts.normalize(server)
        // the old single token was for github.com, signing in with it again just names that account
        val stale = if (UNKNOWN in accountList.value && tokenFor(UNKNOWN) == value) setOf(UNKNOWN) else emptySet()
        val others = accountList.value - stale
        val key = keyFor(login, normalized, others.associateWith(::serverOf))
        tokens.save(TokenStore.nameOf(key), value)
        stale.forEach { tokens.clear(TokenStore.nameOf(it)) }
        prefs.edit {
            if (normalized == null) remove("server:$key") else putString("server:$key", normalized)
            putBoolean("demo", false)
            putBoolean("guest", false)
        }
        Hosts.use(normalized)
        saveAccounts(others - key + key, key)
        current.value = Kind.ACCOUNT
        return key
    }

    /** caller clears what belonged to the previous account */
    fun switchTo(account: String): Boolean {
        if (account !in accountList.value || account == activeKey.value) return false
        if (tokenFor(account) == null) return false
        Hosts.use(serverOf(account))
        saveAccounts(accountList.value, account)
        return true
    }

    /** names the legacy single-token account once its login is known. Returns its key */
    fun rename(from: String, login: String): String? {
        if (from !in accountList.value || login.isEmpty()) return null
        val value = tokenFor(from) ?: return null
        val server = serverOf(from)
        val key = keyFor(login, server, (accountList.value - from).associateWith(::serverOf))
        tokens.save(TokenStore.nameOf(key), value)
        tokens.clear(TokenStore.nameOf(from))
        if (server != null) prefs.edit { remove("server:$from"); putString("server:$key", server) }
        saveAccounts(accountList.value.map { if (it == from) key else it }.distinct(), if (activeKey.value == from) key else activeKey.value)
        return key
    }

    fun startDemo() {
        prefs.edit { putBoolean("demo", true); putBoolean("guest", false) }
        current.value = Kind.DEMO
    }

    fun startGuest() {
        prefs.edit { putBoolean("guest", true); putBoolean("demo", false) }
        current.value = Kind.GUEST
    }

    /** back to the sign-in screen */
    fun leaveGuest() {
        prefs.edit { putBoolean("guest", false) }
        current.value = if (token != null) Kind.ACCOUNT else Kind.SIGNED_OUT
    }

    /** Returns whether another account took over. */
    fun signOut(): Boolean {
        val gone = activeKey.value
        val left = accountList.value - setOfNotNull(gone)
        // one whose token can't be read any more would leave the app signed in without one
        val next = left.firstOrNull { tokenFor(it) != null } ?: left.firstOrNull()
        Hosts.use(next?.let(::serverOf))
        saveAccounts(left, next)
        if (gone != null) {
            tokens.clear(TokenStore.nameOf(gone))
            prefs.edit { remove("server:$gone") }
        }
        prefs.edit { putBoolean("demo", false); putBoolean("guest", false) }
        current.value = if (token != null) Kind.ACCOUNT else Kind.SIGNED_OUT
        return token != null
    }

    private fun saveAccounts(list: List<String>, active: String?) {
        prefs.edit {
            putString(ACCOUNTS, list.joinToString("\n"))
            if (active == null) remove(ACTIVE) else putString(ACTIVE, active)
        }
        accountList.value = list
        activeKey.value = active
    }

    companion object {
        /** not a valid GitHub login, so it can stand in for an unknown one */
        const val UNKNOWN = "?"
        private const val ACCOUNTS = "accounts"
        private const val ACTIVE = "active"

        /** the name GitHub knows, from an account's key */
        fun loginOf(account: String): String = account.substringBefore('@')

        /** [taken]: keys in use and their servers. Accounts from before two servers were possible keep their bare login */
        internal fun keyFor(login: String, server: String?, taken: Map<String, String?>): String {
            taken.entries.firstOrNull { loginOf(it.key).equals(login, ignoreCase = true) && it.value == server }?.let { return it.key }
            if (taken.keys.none { it.equals(login, ignoreCase = true) }) return login
            return login + "@" + (server ?: Hosts.DOTCOM_WEB).substringAfter("://")
        }

        /** part of a file name. Plain logins keep the names older versions gave them */
        fun fileName(account: String): String {
            val login = loginOf(account).filter { it.isLetterOrDigit() || it == '-' }
            val host = account.substringAfter('@', "")
            // no login has a '_' left at this point, so it can't be mistaken for another account
            return if (host.isEmpty()) login else login + "_" + host.map { if (it.isLetterOrDigit() || it == '-') it else '_' }.joinToString("")
        }
    }
}
