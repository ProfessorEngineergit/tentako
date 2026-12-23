package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.Staleness
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.data.Outbox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RepoListsTest {
    private fun sent(method: String, path: String, at: Long = 0, body: String? = null, error: String? = null) =
        Outbox.Pending(id = "$method$path$at", kind = Outbox.Kind.REQUEST, createdAt = at, notBefore = 0, method = method, path = path, body = body, error = error, tag = "t")

    @Test fun branchesKnowTheirLastCommit() {
        val body = """{"data":{"repository":{
            "r0":{"target":{"committedDate":"2026-01-02T03:04:05Z","author":{"name":"Coral","user":{"login":"coral"}}},"associatedPullRequests":{"nodes":[{"number":42}]}},
            "r1":{"target":{"target":{"committedDate":"2026-01-02T03:04:05Z","author":{"name":"Drift","user":null}}}},
            "r2":null}}}"""
        val found = ReposJson.refDetails(body, listOf("main", "v1", "gone"))
        assertEquals(setOf("main", "v1"), found.keys)
        assertEquals("coral", found["main"]!!.author)
        assertEquals(42, found["main"]!!.pull)
        assertEquals("Drift", found["v1"]!!.author)
        assertEquals(emptyMap<String, RefDetail>(), ReposJson.refDetails("""{"data":{"repository":null}}""", listOf("main")))
    }

    @Test fun foundNamesComeWithoutPrefix() {
        assertEquals(listOf("v1", "v1.1"), ReposJson.foundRefs("""{"data":{"repository":{"refs":{"nodes":[{"name":"v1"},{"name":"v1.1"}]}}}}"""))
        assertEquals(emptyList<String>(), ReposJson.foundRefs("""{"data":{"repository":{"refs":null}}}"""))
    }

    @Test fun countingIsNotNothing() {
        assertEquals(Stat.Counting, InsightsSource.stat("{}", InsightsSource::weekly))
        assertEquals(Stat.Counting, InsightsSource.stat("", InsightsSource::weekly))
        assertEquals(Stat.Known(emptyList<Int>()), InsightsSource.stat("[]", InsightsSource::weekly))
        assertEquals(Stat.Known(listOf(3, 0)), InsightsSource.stat("""[{"total":3},{"total":0}]""", InsightsSource::weekly))
    }

    @Test fun joinedAnswersAreAsOldAsTheOldest() {
        val all = InsightsSource.joined("x", listOf(Loaded(1, 500, null), null, Loaded(2, 200, Staleness.OFFLINE)))
        assertEquals(200L, all.fetchedAt)
        assertEquals(Staleness.OFFLINE, all.stale)
    }

    @Test fun removedPeopleComeBackWhenInvitedAgain() {
        val path = "/repos/o/r/collaborators/"
        assertEquals(setOf("a"), RepoSettingsLogic.removed(listOf(sent("DELETE", path + "a"), sent("DELETE", path + "b", error = "no"), sent("DELETE", "/repos/o/x/collaborators/c")), "o/r"))
        assertEquals(emptySet<String>(), RepoSettingsLogic.removed(listOf(sent("PUT", path + "a", 2), sent("DELETE", path + "a", 1)), "o/r"))
    }

    @Test fun switchesStayWhereTheyWerePutUntilTheNextAnswer() {
        val change = sent("PATCH", "/repos/o/r", body = "x")
        val delivered = listOf(Freshness.Delivered(change, 100, emptySet()))
        assertEquals(listOf("x"), RepoSettingsLogic.bodies(emptyList(), delivered, loadedAt = 50, tag = "t"))
        assertEquals(emptyList<String>(), RepoSettingsLogic.bodies(emptyList(), delivered, loadedAt = 150, tag = "t"))
        assertEquals(emptyList<String>(), RepoSettingsLogic.bodies(listOf(change.copy(error = "no")), emptyList(), 0, "t"))
    }

    @Test fun aRenamedRepositoryKeepsItsPlace() {
        val state = ReposHistory.State(
            pinned = listOf("a/b", "o/old"), visited = listOf(VisitedRepo("o/new", at = 9), VisitedRepo("o/old", at = 5)), stats = mapOf("o/old" to RepoStats(stars = 3)),
        )
        val next = ReposHistory.renamed(state, "o/old", "o/new")
        assertEquals(listOf("a/b", "o/new"), next.pinned)
        assertEquals(listOf("o/new"), next.visited.map { it.fullName })
        assertEquals(9L, next.visited.single().at)
        assertEquals(mapOf("o/new" to RepoStats(stars = 3)), next.stats)
        assertEquals(state, ReposHistory.renamed(state, "x/y", "x/z"))
    }

    @Test fun releaseFallsBackToTagAndDefaultBranch() {
        val body = ReleaseForm(tag = "v1", notes = " ").body("trunk")
        assertTrue(body.contains("\"target_commitish\":\"trunk\"") && body.contains("\"name\":\"v1\""))
        assertFalse(body.contains("\"body\""))
        assertTrue(ReleaseForm(tag = "a/v1").validTag)
        assertFalse(ReleaseForm(tag = "a b").validTag || ReleaseForm(tag = "v1/").validTag || ReleaseForm().validTag)
    }

    @Test fun botsLoseTheirBrackets() {
        assertEquals("dependabot", shownLogin("dependabot[bot]"))
        assertTrue(isBot("dependabot[bot]"))
        assertFalse(isBot("robot"))
    }

    @Test fun avatarsAreAskedForInAFewSizes() {
        val picture = "https://avatars.githubusercontent.com/u/1?v=4"
        assertEquals("$picture&s=128", avatarUrl("coral", picture, 84))
        assertEquals("$picture&s=460", avatarUrl("coral", picture, 900))
        assertEquals("$picture&s=40", avatarUrl("coral", "$picture&s=40", 84))
        assertEquals("https://ghe.example.com/a.png", avatarUrl("coral", "https://ghe.example.com/a.png", 84))
        assertTrue(avatarUrl("dependabot[bot]", null, 60).endsWith("/dependabot.png?size=64"))
    }

    private val names = setOf("pinned", "visited")

    @Test fun entriesFromBeforeGoToTheActiveAccount() {
        val old = mapOf("pinned" to "p", "visited" to "v")
        assertEquals(mapOf("@coral/pinned" to "p", "@coral/visited" to "v"), AccountSlots.settled(old, names, "@coral", "coral", listOf("coral", "drift")))
        assertEquals(mapOf("guest/pinned" to "p", "guest/visited" to "v"), AccountSlots.settled(old, names, "guest", null, emptyList()))
        // nobody is signed in any more, so nobody gets them
        assertEquals(emptyMap<String, String>(), AccountSlots.settled(old, names, "nobody", null, emptyList()))
    }

    @Test fun signedOutAccountsLeaveNothing() {
        val stored = mapOf("@coral/pinned" to "a", "@drift/pinned" to "b", "guest/pinned" to "c")
        assertEquals(stored - "@coral/pinned", AccountSlots.settled(stored, names, "@drift", "drift", listOf("drift")))
        assertEquals(mapOf("guest/pinned" to "c"), AccountSlots.settled(stored, names, "nobody", null, emptyList()))
        // the list and the active one change one after the other
        assertEquals(stored, AccountSlots.settled(stored, names, "@coral", "coral", listOf("drift")))
    }

    @Test fun anAccountThatGetsItsNameKeepsItsEntries() {
        val stored = mapOf("@?/pinned" to "a")
        assertEquals(stored, AccountSlots.settled(stored, names, "@?", "?", listOf("?")))
        assertEquals(mapOf("@coral/pinned" to "a"), AccountSlots.settled(stored, names, "@coral", "coral", listOf("coral")))
    }
}
