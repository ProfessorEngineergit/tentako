package io.github.professorengineergit.tentako.features.people

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleBodiesTest {
    private fun json(s: String) = Json.parseToJsonElement(s).jsonObject

    @Test fun onlyChangedProfileFieldsAreSent() {
        val before = ProfileEdit(name = "Mona", bio = "Hi", twitter = "mona")
        assertNull(PeopleBodies.profile(before, before))
        val body = json(PeopleBodies.profile(before, before.copy(bio = "Hello ", twitter = "@", hireable = true))!!)
        assertEquals(setOf("bio", "twitter_username", "hireable"), body.keys)
        assertEquals("\"Hello\"", body["bio"].toString())
        assertEquals("null", body["twitter_username"].toString())
    }

    @Test fun statusClearsEmptyFields() {
        val input = json(PeopleBodies.status(StatusEdit(message = "Away", busy = true)))["variables"]!!.jsonObject["input"]!!.jsonObject
        assertEquals("null", input["emoji"].toString())
        assertEquals("\"Away\"", input["message"].toString())
        assertEquals("true", input["limitedAvailability"].toString())
    }

    @Test fun newGistSkipsEmptyFiles() {
        val body = json(PeopleBodies.newGist(" Notes ", false, listOf(GistFileEdit("a.md", "# A"), GistFileEdit("b.txt", " "), GistFileEdit("", "x"))))
        assertEquals("\"Notes\"", body["description"].toString())
        assertEquals("false", body["public"].toString())
        assertEquals(setOf("a.md", "file3.txt"), (body["files"] as JsonObject).keys)
    }

    @Test fun editGistRenamesChangesAddsAndRemoves() {
        val before = listOf(GistFile("keep.kt", null, 1, "same"), GistFile("old.kt", null, 1, "x"), GistFile("gone.kt", null, 1, "y"), GistFile("edit.kt", null, 1, "a"))
        val files = listOf(
            GistFileEdit("keep.kt", "same", "keep.kt"),
            GistFileEdit("new-name.kt", "x", "old.kt"),
            GistFileEdit("edit.kt", "b", "edit.kt"),
            GistFileEdit("added.kt", "z"),
        )
        val out = json(PeopleBodies.editGist("d", before, files))["files"]!!.jsonObject
        assertEquals(setOf("gone.kt", "old.kt", "edit.kt", "added.kt"), out.keys)
        assertEquals("null", out["gone.kt"].toString())
        assertEquals("\"new-name.kt\"", out["old.kt"]!!.jsonObject["filename"].toString())
        assertEquals("\"b\"", out["edit.kt"]!!.jsonObject["content"].toString())
    }

    @Test fun gistValidation() {
        assertFalse(PeopleBodies.canCreateGist(listOf(GistFileEdit("a", " "))))
        assertFalse(PeopleBodies.canCreateGist(listOf(GistFileEdit("a", "1"), GistFileEdit("a", "2"))))
        assertTrue(PeopleBodies.canCreateGist(listOf(GistFileEdit("", "1"))))
    }

    @Test fun replyCarriesItsParent() {
        val input = json(PeopleBodies.discussionComment("D1", "hi", "DC2"))["variables"]!!.jsonObject["input"]!!.jsonObject
        assertEquals("\"DC2\"", input["replyToId"].toString())
        val top = json(PeopleBodies.discussionComment("D1", "hi", null))["variables"]!!.jsonObject["input"]!!.jsonObject
        assertFalse("replyToId" in top)
    }

    @Test fun aQueuedOrganizationFollowShowsWhatItWillDo() {
        fun body(mutation: String) = PeopleBodies.subject(mutation, "organizationId", "O_1")
        assertTrue(followsAfter("POST", body(PeopleBodies.FOLLOW_ORG)))
        assertFalse(followsAfter("POST", body(PeopleBodies.UNFOLLOW_ORG)))
        assertTrue(followsAfter("PUT", null))
        assertFalse(followsAfter("DELETE", null))
    }
}
