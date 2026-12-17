package io.github.professorengineergit.tentako.features.repos

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommitBodyTest {
    private fun input(body: String): JsonObject =
        Json.parseToJsonElement(body).jsonObject["variables"]!!.jsonObject["input"]!!.jsonObject

    @Test
    fun renameIsOneAdditionAndOneDeletion() {
        val body = ReposEdits.commitBody("octo/hello", "main", "a".repeat(40), "Rename a to b\n\nBecause.", listOf("docs/b.md" to "hi".toByteArray()), listOf("a.md"))
        val input = input(body)
        assertTrue(Json.parseToJsonElement(body).jsonObject["query"]!!.jsonPrimitive.content.contains("createCommitOnBranch"))
        assertEquals("octo/hello", input["branch"]!!.jsonObject["repositoryNameWithOwner"]!!.jsonPrimitive.content)
        assertEquals("Rename a to b", input["message"]!!.jsonObject["headline"]!!.jsonPrimitive.content)
        assertEquals("Because.", input["message"]!!.jsonObject["body"]!!.jsonPrimitive.content)
        val changes = input["fileChanges"]!!.jsonObject
        val added = changes["additions"]!!.jsonArray.single().jsonObject
        assertEquals("docs/b.md", added["path"]!!.jsonPrimitive.content)
        assertEquals("aGk=", added["contents"]!!.jsonPrimitive.content)
        assertEquals("a.md", changes["deletions"]!!.jsonArray.single().jsonObject["path"]!!.jsonPrimitive.content)
    }

    @Test
    fun uploadHasNoDeletionsAndNoBody() {
        val input = input(ReposEdits.commitBody("o/r", "dev", "b".repeat(40), "Add files", listOf("x" to byteArrayOf(1), "y" to byteArrayOf(2)), emptyList()))
        assertFalse(input["message"]!!.jsonObject.containsKey("body"))
        assertEquals(2, (input["fileChanges"]!!.jsonObject["additions"] as JsonArray).size)
        assertFalse(input["fileChanges"]!!.jsonObject.containsKey("deletions"))
    }
}
