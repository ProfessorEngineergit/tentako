package io.github.professorengineergit.tentako.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.professorengineergit.tentako.screenshots.TestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApplication::class)
class DraftsTest {
    private val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("drafts-test", 0)
    private var login: String? = "ann"
    private val drafts = Drafts(prefs).also { it.owner = { login } }

    @Test fun eachAccountHasItsOwn() {
        drafts.put("k", "from ann")
        login = "bob"
        assertEquals("", drafts.get("k"))
        assertFalse(drafts.any())
        drafts.put("k", "from bob")
        drafts.clear("bob")
        login = "ann"
        assertEquals("from ann", drafts.get("k"))
    }

    @Test fun draftsOfOlderVersionsAreFound() {
        prefs.edit().putString("k", "old").commit()
        assertTrue(drafts.any())
        assertEquals("old", drafts.get("k"))
        drafts.put("k", "")
        assertEquals("", drafts.get("k"))
    }
}
