package io.github.professorengineergit.tentako.features.repos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepoPathsTest {
    private fun route(link: String, query: Map<String, String> = emptyMap()) =
        RepoPaths.route(link.trim('/').split('/').filter { it.isNotEmpty() }, query)

    @Test
    fun repositoryAndSections() {
        assertEquals(listOf("octo/hello"), route("/octo/hello"))
        assertEquals(listOf("octo/hello"), route("/octo/hello.git"))
        assertEquals(listOf("octo/hello", "pulls"), route("/octo/hello/pulls"))
        assertEquals(listOf("octo/hello", "settings"), route("/octo/hello/settings"))
        assertEquals(listOf("octo/hello", "contributors"), route("/octo/hello/graphs/contributors"))
        assertEquals(listOf("octo/hello", "forks"), route("/octo/hello/network/members"))
        assertNull(route("/octo/hello/issues"))
        assertNull(route("/settings/profile"))
        assertNull(route("/octo"))
    }

    @Test
    fun onlyFullCommitsAreShortened() {
        assertEquals("3f2a9c1", shownRef("3f2a9c1d8e7b6a5f4e3d2c1b0a9f8e7d6c5b4a39"))
        listOf("main", "feature/svg-images", "v2.1.0", "deadbeef", "").forEach { assertEquals(it, shownRef(it)) }
    }

    @Test
    fun codeLinksKeepTheRefOpen() {
        assertEquals(listOf("octo/hello", "tree", "", "feature", "x", "src"), route("/octo/hello/tree/feature/x/src"))
        assertEquals(listOf("octo/hello", "blob", "", "main", "a.kt", "#L3-L5"), route("/octo/hello/blob/main/a.kt", mapOf("#" to "L3-L5")))
        assertEquals(listOf("octo/hello"), route("/octo/hello/tree"))
        assertNull(route("/octo/hello/blob/main/../secret"))
    }

    @Test
    fun releasesSearchAndNew() {
        assertEquals(listOf("octo/hello", "releases", "tag", "v1/rc"), route("/octo/hello/releases/tag/v1/rc"))
        assertEquals(listOf("octo/hello", "releases", "latest"), route("/octo/hello/releases/latest"))
        // how a notification names one
        assertEquals(RepoPage.Release("octo/hello", null, 77), RepoPaths.decode(route("/octo/hello/releases", mapOf("release" to "77"))!!))
        assertEquals(listOf("octo/hello", "releases"), route("/octo/hello/releases", mapOf("release" to "x")))
        assertEquals(RepoPage.Release("octo/hello", null, 77), RepoPaths.decode(RepoPaths.draft("octo/hello", 77)))
        assertEquals(RepoPage.Release("octo/hello", "draft"), RepoPaths.decode(RepoPaths.release("octo/hello", "draft")))
        assertEquals(listOf("search", "code", "foo bar"), route("/search", mapOf("q" to "foo+bar", "type" to "code")))
        assertEquals(listOf("new"), route("/new"))
        assertEquals(listOf("new", "acme"), route("/organizations/acme/repositories/new"))
    }

    @Test
    fun decode() {
        assertEquals(RepoPage.Explore, RepoPaths.decode(emptyList()))
        assertEquals(RepoPage.Settings, RepoPaths.decode(listOf("settings")))
        assertEquals(RepoPage.CreateRepo(null), RepoPaths.decode(listOf("new")))
        assertEquals(RepoPage.RepoSettings("o/r"), RepoPaths.decode(listOf("o/r", "settings")))
        val code = RepoPaths.decode(listOf("o/r", "blob", "main", "src", "a.kt", "#L12-L20")) as RepoPage.Code
        assertEquals("main", code.ref)
        assertEquals(listOf("src", "a.kt"), code.segments)
        assertEquals(LineRange(12, 20), code.lines)
        assertNull((RepoPaths.decode(listOf("o/r", "tree", "", "a", "b")) as RepoPage.Code).ref)
        assertNull(RepoPaths.decode(listOf("o/r", "tree", "main", "..")))
    }

    @Test
    fun codePathsRoundTrip() {
        val path = RepoPaths.code("o/r", CodeKind.BLOB, "feature/x", "src/a.kt", LineRange(4))
        val page = RepoPaths.decode(path) as RepoPage.Code
        assertEquals("feature/x", page.ref)
        assertEquals(listOf("src", "a.kt"), page.segments)
        assertEquals(LineRange(4), page.lines)
    }

    @Test
    fun lineRanges() {
        assertEquals(LineRange(12), LineRange.parse("#L12"))
        assertEquals(LineRange(12, 20), LineRange.parse("L12-L20"))
        assertEquals("#L12-L20", LineRange(12, 20).anchor)
        assertEquals("#L7", LineRange(7).anchor)
        assertNull(LineRange.parse("#readme"))
    }

    @Test
    fun splitRefPrefersTheLongestMatch() {
        val segments = listOf("feature", "x", "src", "a.kt")
        assertEquals("feature/x" to listOf("src", "a.kt"), RepoPaths.splitRef(segments, listOf("feature", "feature/x")))
        assertEquals("feature" to listOf("x", "src", "a.kt"), RepoPaths.splitRef(segments, emptyList()))
        assertEquals("" to emptyList<String>(), RepoPaths.splitRef(emptyList(), listOf("main")))
    }

    @Test
    fun shaAndWebUrls() {
        assertTrue(RepoPaths.looksLikeSha("a1b2c3d"))
        assertFalse(RepoPaths.looksLikeSha("main"))
        assertEquals("https://github.com/o/r/blob/main/docs/my%20file.md#L2", RepoPaths.webUrl("o/r", CodeKind.BLOB, "main", "docs/my file.md", LineRange(2)))
    }

    @Test
    fun branchAndRepoNames() {
        assertTrue(BranchNames.isValid("feature/new-thing"))
        assertFalse(BranchNames.isValid("bad..name"))
        assertFalse(BranchNames.isValid("with space"))
        assertFalse(BranchNames.isValid("ends.lock"))
        assertEquals("my-project", RepoNames.normalize("my project"))
        assertTrue(RepoNames.isValid("tentako.app"))
        assertFalse(RepoNames.isValid(".."))
    }

    @Test
    fun searchLinksKeepPlusAndPercent() {
        fun q(raw: String) = RepoPaths.route(listOf("search"), mapOf("q" to "decoded once", "?" to raw))
        assertEquals(RepoPaths.search(SearchScope.REPOSITORIES, "c++"), q("q=c%2B%2B"))
        assertEquals(RepoPaths.search(SearchScope.REPOSITORIES, "two words"), q("type=x&q=two+words"))
        assertEquals(RepoPaths.search(SearchScope.REPOSITORIES, "100%"), q("q=100%25"))
        assertEquals(RepoPaths.search(SearchScope.REPOSITORIES, "two words"), RepoPaths.route(listOf("search"), mapOf("q" to "two+words")))
    }

    @Test
    fun blameAndLabelLinksStayInTheApp() {
        val blame = RepoPaths.route(listOf("o", "r", "blame", "main", "a.kt"), mapOf("#" to "L3"))!!
        assertEquals(RepoPage.Code("o/r", CodeKind.BLAME, null, listOf("main", "a.kt"), LineRange(3)), RepoPaths.decode(blame))
        assertEquals(RepoPaths.search(SearchScope.ISSUES, "repo:o/r label:\"good first issue\""), RepoPaths.route(listOf("o", "r", "labels", "good first issue"), emptyMap()))
        assertNull(RepoPaths.route(listOf("o", "r", "labels"), emptyMap()))
    }

    @Test fun linksToScreensThatExist() {
        fun route(link: String, query: Map<String, String> = emptyMap()) = RepoPaths.route(link.split('/'), query)
        assertEquals(listOf("projects", "repo", "o/r"), route("o/r/projects"))
        assertEquals(listOf("projects", "org", "o"), route("orgs/o/projects"))
        assertEquals(listOf("projects", "user", "o"), route("o", mapOf("tab" to "projects")))
        assertEquals(RepoPage.Projects("o/r"), RepoPaths.decode(listOf("projects", "repo", "o/r")))
        assertEquals(RepoPage.Projects("o", true), RepoPaths.decode(listOf("projects", "org", "o")))
        assertEquals(listOf("o/r", "security"), route("o/r/security/dependabot"))
        assertEquals(listOf("o/r", "insights"), route("o/r/graphs/traffic"))
        assertEquals(listOf("o/r", "forks"), route("o/r/network"))
        assertEquals(listOf("search", "code", "repo:o/r a b"), route("o/r/search", mapOf("?" to "q=a+b")))
        // GitHub's own repositories are repositories, its advisories are not
        assertEquals(listOf("github/docs"), route("github/docs"))
        assertEquals(null, route("advisories/GHSA-aaaa-bbbb-cccc"))
    }
}
