package io.github.professorengineergit.tentako.features.pulls

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CreateLogicTest {
    private val repo = PullParse.repo(Fixtures.read("repo.json"))
    private val fork = repo.copy(fullName = "me/app", parent = "octo/app", parentBranch = "main")
    private val form = NewPull(base = "main", head = "fix", title = " Fix it ", into = "octo/app")

    private fun json(form: NewPull, from: String) = Json.parseToJsonElement(CreateLogic.body(form, from)).jsonObject

    @Test
    fun aForksPullRequestGoesToTheOriginal() {
        assertEquals("octo/app", CreateLogic.target(NewPull(), fork, "me/app", null))
        // the link names a branch of the fork
        assertEquals("me/app", CreateLogic.target(NewPull(), fork, "me/app", "main"))
        // chosen by hand
        assertEquals("me/app", CreateLogic.target(NewPull(into = "me/app"), fork, "me/app", null))
        assertEquals("octo/app", CreateLogic.target(NewPull(into = "elsewhere/app"), fork, "me/app", null))
        assertEquals("o/r", CreateLogic.target(NewPull(), repo.copy(parent = null), "o/r", null))
        assertEquals("o/r", CreateLogic.target(NewPull(), null, "o/r", null))
    }

    @Test
    fun theBodyNamesTheForksBranch() {
        val body = json(form, "me/app")
        assertEquals("me:fix", body["head"]!!.jsonPrimitive.content)
        assertEquals("main", body["base"]!!.jsonPrimitive.content)
        assertEquals("Fix it", body["title"]!!.jsonPrimitive.content)
        assertNull(body["head_repo"])
        // both belong to one organisation
        assertEquals("app-fork", json(form, "octo/app-fork")["head_repo"]!!.jsonPrimitive.content)
        // inside one repository, and typed with a user
        assertEquals("fix", json(form.copy(into = ""), "o/r")["head"]!!.jsonPrimitive.content)
        assertEquals("fix", json(form, "octo/app")["head"]!!.jsonPrimitive.content)
        assertEquals("you:fix", json(form.copy(head = "you:fix"), "me/app")["head"]!!.jsonPrimitive.content)
    }

    @Test
    fun theSameBranchNameIsFineAcrossAFork() {
        val same = form.copy(head = "main")
        assertTrue(CreateLogic.valid(same, "me/app"))
        assertFalse(CreateLogic.valid(same.copy(into = ""), "me/app"))
        assertFalse(CreateLogic.valid(same, "octo/app"))
        assertFalse(CreateLogic.valid(form.copy(title = " "), "me/app"))
        assertFalse(CreateLogic.valid(form.copy(base = "you:main"), "me/app"))
    }

    @Test
    fun everyBranchHasItsOwnDraft() {
        assertNotEquals(CreateLogic.draftKey("o/r", "a"), CreateLogic.draftKey("o/r", "b"))
        // the one from earlier versions
        assertEquals("pulls:new:o/r", CreateLogic.draftKey("o/r", null))
    }

    @Test
    fun anUndoneOneIsNotTakenForAnOlderOne() {
        val since = 1_000_000L
        val older = PullStub(3, "me", since - 3_600_000)
        assertNull(CreateLogic.made(listOf(older), "me", since))
        assertNull(CreateLogic.made(listOf(PullStub(5, "you", since + 1000)), "me", since))
        assertEquals(4, CreateLogic.made(listOf(PullStub(4, "Me", since + 1000), older), "me", since))
        assertNull(CreateLogic.made(emptyList(), null, since))
    }

    @Test
    fun aWaitingOneSurvivesARestart() {
        val waiting = CreateWaiting("id", "key", "octo/app", "me:fix", form.copy(reviewers = setOf("hubot"), labels = setOf("bug")), 5)
        assertEquals(waiting, Json.decodeFromString<CreateWaiting>(Json.encodeToString(CreateWaiting.serializer(), waiting)))
        val stubs = PullParse.pullStubs("""[{"number":7,"user":{"login":"me"},"created_at":"2026-01-02T03:04:05Z"},{"number":6,"user":null,"created_at":"2026-01-01T00:00:00Z"}]""")
        assertEquals(listOf(7, 6), stubs.map { it.number })
        assertEquals("ghost", stubs[1].author)
    }
}
