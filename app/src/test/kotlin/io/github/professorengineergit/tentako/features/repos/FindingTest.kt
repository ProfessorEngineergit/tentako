package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.features.pulls.PullParse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FindingTest {
    @Test fun aNameCountsMoreThanItsFolder() {
        val paths = listOf("app/main/Other.kt", "MainScreen.kt", "app/Main.kt", "docs/remain.md", "x/y/Main.kt")
        assertEquals(listOf("app/Main.kt", "x/y/Main.kt", "MainScreen.kt", "docs/remain.md", "app/main/Other.kt"), filesFor(paths, "main"))
        assertEquals(listOf("app/Main.kt"), filesFor(paths, " main  APP kt ").take(1))
        assertEquals(paths, filesFor(paths, " "))
        assertEquals(emptyList<String>(), filesFor(paths, "nope"))
    }

    @Test fun treeWithoutFolders() {
        val tree = ReposJson.tree("""{"sha":"x","truncated":true,"tree":[{"path":"a","type":"tree"},{"path":"a/b.kt","type":"blob","size":3},{"path":"lib","type":"commit"}]}""")
        assertEquals(listOf("a/b.kt"), tree.paths)
        assertTrue(tree.cut)
    }

    @Test fun codeNeedsWords() {
        assertTrue(SearchQuery.lacksWords("repo:o/r ", SearchScope.CODE))
        assertTrue(SearchQuery.lacksWords("repo:o/r path:\"a b\" language:Kotlin", SearchScope.CODE))
        assertFalse(SearchQuery.lacksWords("repo:o/r word", SearchScope.CODE))
        assertFalse(SearchQuery.lacksWords("std::move", SearchScope.CODE))
        assertFalse(SearchQuery.lacksWords("repo:o/r", SearchScope.ISSUES))
        assertTrue(SearchQuery.lacksWords(" ", SearchScope.ISSUES))
    }

    @Test fun pastedLinks() {
        assertEquals("https://github.com/o/r/issues/12", SearchQuery.link(" https://github.com/o/r/issues/12 "))
        assertEquals("https://github.com/o/r", SearchQuery.link("github.com/o/r"))
        assertEquals("https://www.github.com/o/r/releases/tag/v1?a=b#c", SearchQuery.link("http://www.github.com/o/r/releases/tag/v1?a=b#c"))
        assertEquals("https://gist.github.com/o/abc", SearchQuery.link("HTTPS://gist.github.com/o/abc"))
        listOf("", "o/r", "github.com", "github.com/", "fix github.com/o/r please", "https://example.com/github.com/o/r", "https://github.com.example.org/o/r").forEach { assertEquals(null, SearchQuery.link(it)) }
    }

    @Test fun commitsShowWhenTheyLanded() {
        val rebased = """[{"sha":"a1","commit":{"message":"m","author":{"name":"M","date":"2026-11-15T13:12:20Z"},"committer":{"name":"F","date":"2026-12-26T21:03:08Z"}}}]"""
        val landed = java.time.Instant.parse("2026-12-26T21:03:08Z").toEpochMilli()
        assertEquals(landed, ReposJson.commits(rebased).single().date)
        assertEquals(landed, PullParse.commits(rebased).single().date)
    }

    @Test fun onlyFiltersThatCount() {
        val all = SearchFilters("stars:desc", "Kotlin", "open", "pr")
        assertEquals(2, all.countFor(SearchScope.REPOSITORIES))
        assertEquals(1, all.countFor(SearchScope.CODE))
        assertEquals(2, all.countFor(SearchScope.ISSUES))
        assertEquals(0, all.countFor(SearchScope.COMMITS))
    }

    @Test fun matchesInTheEditor() {
        val at = CodeText.offsets("Ab ab aab", "ab")
        assertEquals(listOf(0, 3, 7), at)
        assertEquals(listOf(0, 2), CodeText.offsets("aaaaa", "aa"))
        assertEquals(emptyList<Int>(), CodeText.offsets("a", ""))
        assertEquals(1, CodeText.nextOffset(at, 0, 2, forward = true))
        assertEquals(0, CodeText.nextOffset(at, 7, 9, forward = true))
        assertEquals(2, CodeText.nextOffset(at, 0, 2, forward = false))
        assertEquals(1, CodeText.nextOffset(at, 7, 9, forward = false))
        assertEquals(-1, CodeText.nextOffset(emptyList(), 0, 0, forward = true))
    }

    @Test fun scrollsSidewaysOnlyWhenNeeded() {
        assertNull(CodeText.sideways(0, 400, 50, 60, 120))
        assertEquals(0, CodeText.sideways(500, 400, 50, 60, 120))
        val to = CodeText.sideways(0, 400, 50, 900, 950)!!
        assertNull(CodeText.sideways(to, 400, 50, 900, 950))
    }

    @Test fun blameBeginsAtTheLine() {
        val ranges = listOf(1, 7, 15).map { BlameRange(it, it + 5, 1, "", "", "", 0) }
        assertEquals(0, blockOf(ranges, 1))
        assertEquals(1, blockOf(ranges, 14))
        assertEquals(2, blockOf(ranges, 900))
        assertEquals(0, blockOf(emptyList(), 3))
    }

    @Test fun numbersOfARepository() {
        assertEquals("o/r" to 12, SearchQuery.reference(" o/r#12 "))
        assertEquals("o/r.x" to 12, SearchQuery.reference("repo:o/r.x #12"))
        listOf("#12", "o/r", "o/r 12", "fix o/r#12", "o/r#12 crash").forEach { assertEquals(null, SearchQuery.reference(it)) }
    }
}
