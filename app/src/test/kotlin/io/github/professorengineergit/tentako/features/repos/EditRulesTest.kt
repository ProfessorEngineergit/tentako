package io.github.professorengineergit.tentako.features.repos

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditRulesTest {
    @Test
    fun otherEncodingsAndBinaryAreRefused() {
        assertNull(EditText.decode("Grüße".toByteArray(Charsets.ISO_8859_1)))
        assertNull(EditText.decode("hi".toByteArray(Charsets.UTF_16LE)))
        assertNull(EditText.decode(byteArrayOf(1, 0, 2)))
        assertEquals("", EditText.decode(ByteArray(0))!!.text)
    }

    @Test
    fun untouchedTextComesBackByteForByte() {
        listOf("a\nb\n", "a\r\nb\r\n", "a\r\nb\nc", "a\rb", "\uFEFFa\r\nb", "ä 漢字 🎉", "\r\r\n", "").forEach {
            val bytes = it.toByteArray()
            assertArrayEquals(it, bytes, EditText.decode(bytes)!!.encode())
        }
    }

    @Test
    fun newLinesFollowAWindowsFile() {
        val file = EditText.decode("a\r\nb".toByteArray())!!
        assertEquals("a\nb", file.text)
        assertEquals("a\r\nx\r\nb", String(file.encode("a\nx\nb")))
        assertEquals("a\r\nx\r\nb", String(file.encode("a\r\nx\nb")))
    }

    @Test
    fun blobShaIsGits() {
        assertEquals("e69de29bb2d1d6434b8b29ae775ad8c2e48c5391", blobSha(ByteArray(0)))
        assertEquals("ce013625030ba8dba906f756967f9e9ca394464a", blobSha("hello\n".toByteArray()))
    }

    @Test
    fun draftsKeepTheirBaseAndAnEmptyText() {
        val draft = EditDraft("", base = "abc", other = "theirs", sent = "id")
        assertEquals(draft, EditDraft.parse(draft.store(), isNew = false))
        assertNull(EditDraft.parse("", isNew = false))
    }

    @Test
    fun olderDraftsAreStillRead() {
        assertEquals(EditDraft("text\nmore"), EditDraft.parse("text\nmore", isNew = false))
        assertEquals(EditDraft("body\n1", name = "a.md"), EditDraft.parse("a.md\nbody\n1", isNew = true))
    }

    @Test
    fun aDraftNeverMovesToANewerFileSilently() {
        assertEquals(DraftState.NONE, draftState(null, "x", "1"))
        assertEquals(DraftState.SAME, draftState(EditDraft("mine", base = "1"), "x", "1"))
        assertEquals(DraftState.CONFLICT, draftState(EditDraft("mine", base = "1"), "y", "2"))
        assertEquals("older drafts have no base", DraftState.CONFLICT, draftState(EditDraft("mine"), "x", "1"))
        assertEquals("already arrived", DraftState.NONE, draftState(EditDraft("x", base = "0"), "x", "1"))
        assertEquals("the version put aside stays", DraftState.SAME, draftState(EditDraft("x", base = "0", other = "mine"), "x", "1"))
    }

    @Test
    fun refusalsAreToldApart() {
        assertEquals(CommitRefusal.CONFLICT, CommitRefusal.of("a.kt does not match 3f2a"))
        assertEquals(CommitRefusal.CONFLICT, CommitRefusal.of("is at 1 but expected 2"))
        assertEquals(CommitRefusal.CONFLICT, CommitRefusal.of("Expected branch to point to \"a\" but it did not. Pull and try again."))
        assertEquals(CommitRefusal.EXISTS, CommitRefusal.of("Invalid request.\n\n\"sha\" wasn't supplied."))
        assertEquals(CommitRefusal.EXISTS, CommitRefusal.of("A ref named \"refs/heads/x\" already exists in the repository."))
        assertEquals(CommitRefusal.PROTECTED, CommitRefusal.of("Repository rule violations found"))
        assertEquals(CommitRefusal.PROTECTED, CommitRefusal.of("Changes must be made through a pull request."))
        assertEquals("a name with 409 in it is no conflict", CommitRefusal.OTHER, CommitRefusal.of("Could not save conflict-409.md"))
    }

    private fun answer(branch: String = """{"target":{"oid":"h"}}""", more: String = "") =
        """{"data":{"repository":{"id":"R","branch":$branch,"any":{"oid":"h"},"folder":{"entries":[{"name":"a.sh","oid":"1","mode":33261},{"name":"a.md","oid":"2","mode":33188}]}$more}}}"""

    @Test
    fun renameNeverReplacesAnything() {
        assertNull(CommitRules.rename(CommitTarget.parse(answer(), "docs/a.md")))
        assertEquals(CommitBlock.TARGET_EXISTS, CommitRules.rename(CommitTarget.parse(answer(more = ""","taken":{"oid":"9"}"""), "a.md")))
        assertEquals("a file where the folder should be", CommitBlock.TARGET_EXISTS, CommitRules.rename(CommitTarget.parse(answer(more = ""","taken":null,"parent0":{"__typename":"Blob"}"""), "a.md")))
        assertNull(CommitRules.rename(CommitTarget.parse(answer(more = ""","taken":null,"parent0":{"__typename":"Tree"},"parent1":null"""), "a.md")))
        assertEquals(CommitBlock.SPECIAL, CommitRules.rename(CommitTarget.parse(answer(), "a.sh")))
        assertEquals(CommitBlock.GONE, CommitRules.rename(CommitTarget.parse(answer(), "gone.md")))
        assertEquals(CommitBlock.NOT_A_BRANCH, CommitRules.rename(CommitTarget.parse(answer(branch = "null"), "a.md")))
        assertEquals(listOf("a", "a/b"), CommitTarget.parents("a/b/c", "x"))
        assertEquals(listOf("a/b"), CommitTarget.parents("a/b/c", "a"))
    }

    @Test
    fun aNewBranchIsReallyNew() {
        val free = CommitTarget.parse(answer(more = ""","fresh":null"""), "a.md")
        assertNull(CommitRules.newBranch(free, "2"))
        assertEquals(CommitBlock.CHANGED, CommitRules.newBranch(free, "1"))
        assertEquals(CommitBlock.BRANCH_EXISTS, CommitRules.newBranch(CommitTarget.parse(answer(more = ""","fresh":{"name":"x"}"""), "a.md"), "2"))
        assertNull(CommitRules.newBranch(CommitTarget.parse(answer(), null), null))
        assertEquals(CommitBlock.TARGET_EXISTS, CommitRules.newBranch(CommitTarget.parse(answer(more = ""","taken":{"oid":"9"}"""), null), null))
        // from a tag or commit is fine
        assertNull(CommitRules.newBranch(CommitTarget.parse(answer(branch = "null"), "a.md"), "2"))
    }

    @Test
    fun branchAndCommitTravelTogether() {
        val body = Json.parseToJsonElement(ReposEdits.newBranchBody("o/r", "R", "h", "fix", "Update a", listOf("a" to "x".toByteArray()))).jsonObject
        val query = body["query"]!!.jsonPrimitive.content
        assertTrue(query.indexOf("createRef(") in 0 until query.indexOf("createCommitOnBranch("))
        val vars = body["variables"]!!.jsonObject
        assertEquals("refs/heads/fix", vars["ref"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("h", vars["ref"]!!.jsonObject["oid"]!!.jsonPrimitive.content)
        assertEquals("h", vars["input"]!!.jsonObject["expectedHeadOid"]!!.jsonPrimitive.content)
        assertFalse(query.contains("\n"))
    }
}
