package io.github.professorengineergit.tentako.background

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseRulesTest {
    private val hour = 60 * 60 * 1000L
    private fun release(tag: String, at: Long, pre: Boolean = false) = WatchedRelease("a/b", tag, "", pre, at, "https://github.com/a/b/releases/tag/$tag")
    private fun tags(d: ReleaseRules.Decision) = d.post.map { it.tag }

    @Test
    fun nothingFromBeforeItWasTurnedOn() {
        val d = ReleaseRules.decide(listOf(release("old", 99 * hour), release("new", 101 * hour)), 100 * hour, 100 * hour, emptyMap(), false, 102 * hour)
        assertEquals(listOf("new"), tags(d))
    }

    @Test
    fun neverTwiceEvenInsideTheOverlap() {
        val found = listOf(release("v1", 101 * hour))
        val first = ReleaseRules.decide(found, 0, 100 * hour, emptyMap(), false, 101 * hour + 1)
        assertEquals(listOf("v1"), tags(first))
        val second = ReleaseRules.decide(found, 0, 101 * hour + 1, first.seen, false, 102 * hour)
        assertEquals(emptyList<String>(), tags(second))
        val third = ReleaseRules.decide(found, 0, 110 * hour, second.seen, false, 122 * hour)
        assertEquals(emptyList<String>(), tags(third))
    }

    @Test
    fun preReleasesOnlyWhenAsked() {
        val found = listOf(release("v2-beta", 101 * hour, pre = true))
        assertEquals(emptyList<String>(), tags(ReleaseRules.decide(found, 0, 100 * hour, emptyMap(), false, 102 * hour)))
        assertEquals(listOf("v2-beta"), tags(ReleaseRules.decide(found, 0, 100 * hour, emptyMap(), true, 102 * hour)))
    }

    @Test
    fun parsesBothApis() {
        val page = ReleaseRules.parsePage(
            """{"data":{"viewer":{"items":{"pageInfo":{"hasNextPage":true,"endCursor":"x"},"nodes":[null,{},{"nameWithOwner":"a/b","releases":{"nodes":[
            {"name":null,"tagName":"v1","isPrerelease":false,"isDraft":false,"publishedAt":"2026-12-21T19:13:51Z","url":"https://github.com/a/b/releases/tag/v1"},
            {"name":"d","tagName":"v2","isPrerelease":false,"isDraft":true,"publishedAt":null,"url":""}]}}]}}},"errors":[{"message":"one organization said no"}]}""",
        )
        assertEquals("x", page.next)
        assertEquals(listOf("a/b@v1"), page.releases.map { it.id })
        assertNull(ReleaseRules.parsePage("""{"data":{"viewer":null}}""").next)
        val rest = ReleaseRules.parseRest("a/b", """[{"name":"One","tag_name":"v1","prerelease":true,"draft":false,"published_at":"2026-12-21T19:13:51Z","html_url":"https://github.com/a/b/releases/tag/v1"}]""")
        assertEquals(listOf(true), rest.map { it.pre })
        assertEquals("b v1", ReleaseRules.title(rest.single()))
    }

    @Test
    fun releasesBeyondTheLimitAreStillCounted() {
        val found = (1..23).map { release("v$it", 101 * hour + it) }
        val d = ReleaseRules.decide(found, 0, 100 * hour, emptyMap(), false, 102 * hour)
        assertEquals(20, d.post.size)
        assertEquals(3, d.more)
    }
}
