package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.data.Outbox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseEditTest {
    private val release = Release("v1", "One", "Notes", draft = false, prerelease = false, publishedAt = 1, author = "a", assets = emptyList(), webUrl = "", id = 7)

    private fun item(method: String, body: String?, id: Long = 7, error: String? = null) =
        Outbox.Pending(id = "$method$body", kind = Outbox.Kind.REQUEST, method = method, body = body, tag = ReposActions.releaseTag("o/r", id), error = error, createdAt = 0, notBefore = 0)

    @Test fun onlyWhatChangedIsSent() {
        val form = ReleaseEdit.of(release, "v1")
        assertEquals("{}", form.body(release).toString())
        assertEquals("""{"name":"Uno","body":"More"}""", form.copy(title = "Uno ", notes = "More\n").body(release).toString())
        assertEquals("""{"name":"v1"}""", form.copy(title = " ").body(release).toString())
        assertEquals("""{"make_latest":"true"}""", ReleaseEdit.of(release, "v2").copy(latest = true).body(release).toString())
        // a pre-release cannot be the latest one
        assertEquals("""{"prerelease":true}""", form.copy(prerelease = true, latest = false).body(release).toString())
        // the latest one became known while the sheet was open
        assertEquals("{}", ReleaseEdit.of(release, null).body(release).toString())
        val draft = release.copy(draft = true)
        assertEquals("{}", ReleaseEdit.of(draft, "v2").copy(latest = true).body(draft).toString())
    }

    @Test fun showsWhatIsOnItsWay() {
        fun shown(vararg items: Outbox.Pending) = ReposActions.shownRelease(release, items.toList(), emptyList(), "o/r", 100)
        assertEquals(release, shown())
        assertEquals("Uno", shown(item("PATCH", """{"name":"Uno"}"""))?.name)
        assertEquals("Notes", shown(item("PATCH", """{"name":"Uno"}"""))?.body)
        assertNull(shown(item("DELETE", null)))
        assertEquals(release, shown(item("DELETE", null, error = "no")))
        assertEquals(release, shown(item("DELETE", null, id = 70)))
    }

    @Test fun arrivedCountsUntilItIsLoadedAgain() {
        val sent = listOf(Freshness.Delivered(item("PATCH", """{"draft":false}"""), 200, emptySet()))
        val draft = release.copy(draft = true)
        assertEquals(false, ReposActions.shownRelease(draft, emptyList(), sent, "o/r", 100)?.draft)
        assertEquals(true, ReposActions.shownRelease(draft, emptyList(), sent, "o/r", 300)?.draft)
    }

    @Test fun forkGoesWhereItWasSent() {
        assertEquals("{}", ReposActions.forkBody(null, null))
        assertEquals("""{"organization":"org","name":"copy"}""", ReposActions.forkBody("org", "copy"))
    }
}
