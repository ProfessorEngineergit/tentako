package io.github.professorengineergit.tentako.features.pulls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PullsRoutesTest {
    private fun route(path: String, query: Map<String, String> = emptyMap()) =
        PullsRoutes.route(path.split('/').filter { it.isNotEmpty() }, query)

    @Test
    fun claimsPullRequestTabs() {
        assertEquals(listOf("octo/repo", "12", "files"), route("/octo/repo/pull/12/files"))
        assertEquals(listOf("octo/repo", "12", "commits"), route("/octo/repo/pull/12/commits"))
        assertEquals(listOf("octo/repo", "12", "checks"), route("/octo/repo/pull/12/checks"))
        assertEquals(listOf("octo/repo", "commit", "6dcb09b"), route("/octo/repo/pull/12/commits/6dcb09b"))
    }

    @Test
    fun leavesThePlainPullRequestToOthers() {
        assertNull(route("/octo/repo/pull/12"))
        assertNull(route("/octo/repo/issues/12"))
        assertNull(route("/octo/repo/pull/12/reviews"))
        assertNull(route("/octo/repo/pull/abc/files"))
        assertNull(route("/octo"))
    }

    @Test
    fun claimsCommitsAndComparisons() {
        assertEquals(listOf("octo/repo", "commit", "6dcb09b5b57875f334f61aebed695e2e4193db5e"), route("/octo/repo/commit/6dcb09b5b57875f334f61aebed695e2e4193db5e"))
        assertNull(route("/octo/repo/commit/main"))
        assertEquals(listOf("octo/repo", "compare", "main...feature/x"), route("/octo/repo/compare/main...feature/x"))
        assertEquals(listOf("octo/repo", "compare", "main..user:fix"), route("/octo/repo/compare/main..user:fix"))
        assertEquals(listOf("octo/repo", "new", "base=main", "head=feature/x"), route("/octo/repo/compare/main...feature/x", mapOf("expand" to "1")))
        assertEquals(listOf("octo/repo", "new", "head=feature/x"), route("/octo/repo/compare/feature/x"))
        assertEquals(listOf("octo/repo", "new", "head=feature/x"), route("/octo/repo/pull/new/feature/x"))
    }

    @Test
    fun rejectsUnsafeBranchNames() {
        assertFalse(PullsRoutes.isBranch("a/../b"))
        assertFalse(PullsRoutes.isBranch("a b"))
        assertFalse(PullsRoutes.isBranch("/a"))
        assertFalse(PullsRoutes.isBranch("a:b:c"))
        assertFalse(PullsRoutes.isBranch("bad_user!:main"))
        assertTrue(PullsRoutes.isBranch("octocat:feature/new-thing"))
        assertTrue(PullsRoutes.isBranch("release-1.2"))
        assertNull(route("/octo/repo/compare/main...a..b"))
    }

    @Test
    fun parsesOwnScreenPaths() {
        assertEquals(PullsPath.Settings, PullsRoutes.parse(listOf("settings")))
        assertEquals(PullsPath.Files("octo/repo", 3), PullsRoutes.parse(listOf("octo/repo", "3", "files")))
        assertEquals(PullsPath.New("octo/repo", "main", "octocat:x"), PullsRoutes.parse(listOf("octo/repo", "new", "base=main", "head=octocat:x")))
        assertEquals(PullsPath.New("octo/repo", null, null), PullsRoutes.parse(listOf("octo/repo", "new")))
        assertEquals(PullsPath.Compare("octo/repo", "main", "dev"), PullsRoutes.parse(listOf("octo/repo", "compare", "main...dev")))
        assertEquals(PullsPath.Compare("octo/repo", "v1.0", "v1.1", direct = true), PullsRoutes.parse(listOf("octo/repo", "compare", "v1.0..v1.1")))
        assertNull(PullsRoutes.parse(listOf("../x", "3", "files")))
        assertNull(PullsRoutes.parse(listOf("octo/repo", "0", "files")))
        assertNull(PullsRoutes.parse(listOf("octo/repo", "commit", "zzz")))
        // every generated path must round-trip
        val paths = listOf(
            PullsPath.Commits("o/r", 1), PullsPath.Checks("o/r", 2), PullsPath.Commit("o/r", "abcdef1"),
            PullsPath.New("o/r", "main", null), PullsPath.Compare("o/r", "a", "b/c"), PullsPath.Compare("o/r", "a", "b/c", direct = true),
        )
        paths.forEach { assertEquals(it, PullsRoutes.parse(it.parts())) }
    }

    @Test
    fun encodesRefsForApiPaths() {
        assertEquals("feature/a%23b", PullsRoutes.encodeRef("feature/a#b"))
        assertEquals("octocat:main", PullsRoutes.encodeRef("octocat:main"))
        assertEquals("docs/my%20file.md", PullsRoutes.encodePath("docs/my file.md"))
    }
}
