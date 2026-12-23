package io.github.professorengineergit.tentako.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.screenshots.TestApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApplication::class)
class SessionTest {
    private class Memory(val map: MutableMap<String, String> = HashMap(), val broken: Boolean = false) : Tokens {
        val loads = java.util.concurrent.atomic.AtomicInteger()
        @Volatile var loadedOn: Thread? = null
        override fun has(name: String) = name in map
        override fun load(name: String): String? {
            loads.incrementAndGet()
            loadedOn = Thread.currentThread()
            return if (broken) null else map[name]
        }
        override fun save(name: String, token: String) { map[name] = token }
        override fun clear(name: String) { map.remove(name) }
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("session", 0)
    private val server = "https://ghe.example.com"

    @Before fun setUp() { prefs.edit().clear().commit() }
    @After fun tearDown() = Hosts.use(null)

    @Test fun sameLoginOnTwoServersStaysTwoAccounts() {
        val session = Session(context, Memory())
        val first = session.signIn("t1", "anna")
        val second = session.signIn("t2", "anna", "ghe.example.com")
        assertEquals("anna", first)
        assertNotEquals(first, second)
        assertEquals(listOf(first, second), session.accounts.value)
        assertEquals("t1", session.tokenFor(first))
        assertEquals("t2", session.token)
        assertEquals("anna", session.login)
        assertEquals(server, session.serverOf(second))
        assertNull(session.serverOf(first))

        assertTrue(session.switchTo(first))
        assertEquals("t1", session.token)
        assertFalse(Hosts.enterprise)
    }

    @Test fun signingInAgainRenewsTheSameAccount() {
        val session = Session(context, Memory())
        session.signIn("t1", "anna", server)
        val dotcom = session.signIn("t2", "anna")
        assertEquals("anna@github.com", dotcom)
        assertEquals("anna", session.signIn("t3", "anna", server))
        assertEquals(dotcom, session.signIn("t4", "anna"))
        assertEquals(2, session.accounts.value.size)
        assertEquals("t3", session.tokenFor("anna"))
    }

    @Test fun signInsOfOlderVersionsAreKept() {
        prefs.edit().putString("accounts", "bob\nanna").putString("active", "anna").putString("server:anna", server).commit()
        val session = Session(context, Memory(mutableMapOf("token:bob" to "b", "token:anna" to "a")))
        assertEquals(Session.Kind.ACCOUNT, session.state.value)
        assertEquals("a", session.token)
        assertEquals("b", session.tokenFor("bob"))
        assertEquals("anna", session.login)
        assertTrue(Hosts.enterprise)
        session.signIn("g", "anna")
        assertEquals(listOf("bob", "anna", "anna@github.com"), session.accounts.value)
        assertEquals("a", session.tokenFor("anna"))
    }

    @Test fun theSingleTokenOfTheFirstVersionsGetsItsName() {
        val tokens = Memory(mutableMapOf("token" to "old"))
        val session = Session(context, tokens)
        assertEquals(Session.Kind.ACCOUNT, session.state.value)
        assertNull(session.login)
        assertEquals("anna", session.rename(Session.UNKNOWN, "anna"))
        assertEquals("old", session.token)
        assertEquals(setOf("token:anna"), tokens.map.keys)
    }

    @Test fun signingOutLeavesTheOtherServersAccount() {
        val session = Session(context, Memory())
        session.signIn("t1", "anna")
        session.signIn("t2", "anna", server)
        assertTrue(session.signOut())
        assertEquals("anna", session.active.value)
        assertEquals("t1", session.token)
        assertFalse(Hosts.enterprise)
        assertFalse(session.signOut())
        assertEquals(Session.Kind.SIGNED_OUT, session.state.value)
        assertNull(session.token)
    }

    @Test fun theOwnerTellsServersApart() {
        val session = Session(context, Memory())
        session.signIn("t1", "anna")
        val before = session.owner
        session.signOut()
        session.signIn("t2", "anna", server)
        assertNotEquals(before, session.owner)
    }

    @Test fun startDoesNotDecryptOnTheCallingThread() {
        prefs.edit().putString("accounts", "anna").putString("active", "anna").commit()
        val tokens = Memory(mutableMapOf("token:anna" to "a"))
        val session = Session(context, tokens)
        assertEquals(Session.Kind.ACCOUNT, session.state.value)
        waitFor { tokens.loads.get() > 0 }
        assertNotEquals(Thread.currentThread(), tokens.loadedOn)
    }

    @Test fun anUnreadableTokenLeadsToSigningIn() {
        prefs.edit().putString("accounts", "anna").putString("active", "anna").commit()
        val session = Session(context, Memory(mutableMapOf("token:anna" to "a"), broken = true))
        waitFor { session.state.value == Session.Kind.SIGNED_OUT }
    }

    @Test fun fileNamesStayAndNeverMeet() {
        assertEquals("octo-cat", Session.fileName("octo-cat"))
        assertNotEquals(Session.fileName("annagheexamplecom"), Session.fileName("anna@ghe.example.com"))
        assertNotEquals(Session.fileName("anna@a.b"), Session.fileName("anna@a-b"))
    }

    private fun waitFor(done: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!done() && System.currentTimeMillis() < end) Thread.sleep(10)
        assertTrue(done())
    }
}
