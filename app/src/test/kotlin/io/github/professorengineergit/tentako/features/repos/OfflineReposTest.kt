package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.OfflineException
import io.github.professorengineergit.tentako.core.RateLimitException
import io.github.professorengineergit.tentako.core.Staleness
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineReposTest {
    private val dir: File = Files.createTempDirectory("offline").toFile()
    private var me: String? = "ann"
    private val repos = OfflineRepos(dir, { me }, { 5L })

    @After fun tearDown() { dir.deleteRecursively() }

    private fun zip(vararg files: Pair<String, String>, root: String = "o-r-1a2b3c4d5e") = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("$root/")); z.closeEntry()
            files.forEach { (path, text) -> z.putNextEntry(ZipEntry("$root/$path")); z.write(text.toByteArray()); z.closeEntry() }
        }
    }.toByteArray()

    private suspend fun save(vararg files: Pair<String, String>) = repos.store(me, "o/r", "feature/x", "{}", ByteArrayInputStream(zip(*files)))

    private fun names(path: String) = (repos.contents("o/r", "feature/x", path) as Contents.Folder).entries.map { it.name }

    @Test fun foldersAndFilesAsOnGitHub() = runTest {
        save("src/a/Deep.kt" to "hello\n", "README.md" to "# hi", "b.txt" to "", "Zed/z" to "z")
        assertEquals(listOf("src", "Zed", "b.txt", "README.md"), names(""))
        assertEquals(listOf("a"), names("src"))
        val file = (repos.contents("O/R", "feature/x", "src/a/Deep.kt") as Contents.File).blob
        assertEquals("hello\n", file.bytes!!.decodeToString())
        // git hash-object of "hello\n"
        assertEquals("ce013625030ba8dba906f756967f9e9ca394464a", file.sha)
        assertNull(repos.contents("o/r", "feature/x", "nope"))
        assertEquals("README.md" to "# hi", repos.readme("o/r"))
        assertEquals(4, repos.find("o/r")!!.files)
    }

    @Test fun onlyTheSavedBranchOrItsCommit() = runTest {
        save("a" to "1")
        assertEquals("1a2b3c4d5e", repos.find("o/r")!!.commit)
        assertNull(repos.contents("o/r", "main", ""))
        assertNotNull(repos.contents("o/r", "1a2b3c4d5e" + "0".repeat(30), ""))
        assertNull(repos.contents("o/r", "1a2b3c4d5f" + "0".repeat(30), ""))
        assertNull(repos.contents("o/r", "", ""))
    }

    @Test fun aBrokenDownloadKeepsTheOldCopy() = runTest {
        save("a" to "old")
        val broken = object : InputStream() {
            override fun read() = throw IOException("gone")
            override fun read(b: ByteArray, off: Int, len: Int): Int = throw IOException("gone")
        }
        assertTrue(runCatching { repos.store(me, "o/r", "feature/x", null, broken) }.exceptionOrNull() is IOException)
        assertTrue(runCatching { repos.store(me, "o/r", "feature/x", null, ByteArrayInputStream("<html>".toByteArray())) }.isFailure)
        assertEquals("old", repos.text("o/r", "feature/x", "a"))
        assertTrue(dir.walk().none { it.extension == "part" })
    }

    @Test fun aNewDownloadReplacesTheOldOne() = runTest {
        save("a" to "old", "b" to "x")
        names("")
        save("a" to "new")
        assertEquals("new", repos.text("o/r", "feature/x", "a"))
        assertEquals(listOf("a"), names(""))
        assertEquals(1, repos.saved.value.size)
    }

    @Test fun everyAccountHasItsOwn() = runTest {
        save("a" to "secret")
        me = "bob"; repos.reload()
        assertNull(repos.contents("o/r", "feature/x", "a"))
        repos.clear("bob")
        me = "ann"; repos.reload()
        assertEquals("secret", repos.text("o/r", "feature/x", "a"))
        // still there after a restart
        assertEquals(1, OfflineRepos(dir, { me }).saved.value.size)
        repos.clear("ann")
        assertTrue(repos.saved.value.isEmpty())
        assertTrue(dir.walk().none { it.isFile })
    }

    @Test fun searchesTheTextButNotBinaries() = runTest {
        save("a.kt" to "one\n  val Tide = 1\n", "b.bin" to "tide\u0000", "c/d.md" to "tide tide")
        assertEquals(listOf(OfflineRepos.Match("a.kt", 2, "val Tide = 1"), OfflineRepos.Match("c/d.md", 1, "tide tide")), repos.search("o/r", "tide"))
        assertEquals(1, repos.search("o/r", "tide", limit = 1).size)
        assertTrue(repos.search("o/r", " ").isEmpty())
        repos.remove("o/r")
        assertTrue(repos.search("o/r", "tide").isEmpty())
    }

    @Test fun aRemovedCopyCanComeBack() = runTest {
        save("a" to "1")
        val removal = repos.hide("O/R")
        assertNull(repos.find("o/r"))
        repos.reload()
        assertNull(repos.find("o/r"))
        assertTrue(removal.undo())
        assertNotNull(repos.find("o/r"))
        removal.finish()
        assertNotNull(repos.contents("o/r", "feature/x", "a"))
    }

    @Test fun removingLateSparesACopySavedSince() = runTest {
        save("a" to "1")
        val removal = repos.hide("o/r")
        save("a" to "2")
        removal.finish()
        assertEquals("2", repos.text("o/r", "feature/x", "a"))
        repos.hide("o/r").finish()
        repos.reload()
        assertNull(repos.find("o/r"))
    }

    private suspend fun open(path: String, load: suspend () -> Loaded<Contents>) =
        OfflineRepos.orCopy({ repos.contents("o/r", "feature/x", path)?.let { it to 5L } }, load)

    private fun text(c: Loaded<Contents>) = (c.value as Contents.File).blob.bytes!!.decodeToString()
    private fun answer(text: String, at: Long, stale: Staleness?) =
        Loaded<Contents>(Contents.File(FileBlob("a", "a", text.length.toLong(), "", text.toByteArray(), null, null)), at, stale)

    @Test fun withoutAConnectionFilesComeFromTheCopy() = runTest {
        save("a" to "copy")
        val offline = open("a") { throw OfflineException() }
        assertEquals("copy", text(offline))
        assertEquals(Staleness.OFFLINE, offline.stale)
        assertEquals(5L, offline.fetchedAt)
        assertEquals(Staleness.RATE_LIMITED, open("a") { throw RateLimitException(0) }.stale)
        assertTrue(runCatching { open("nope") { throw OfflineException() } }.exceptionOrNull() is OfflineException)
        // deleted on GitHub is deleted
        assertTrue(runCatching { open("a") { throw GitHubException(404, "Not Found") } }.exceptionOrNull() is GitHubException)
    }

    @Test fun theNewerOfTwoSavedOnesWins() = runTest {
        save("a" to "copy")
        assertEquals("copy", text(open("a") { answer("cached", 4, Staleness.OFFLINE) }))
        assertEquals("cached", text(open("a") { answer("cached", 6, Staleness.OFFLINE) }))
        assertEquals("live", text(open("a") { answer("live", 4, null) }))
    }
}
