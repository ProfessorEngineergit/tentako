package io.github.professorengineergit.tentako.features.repos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StargazersTest {
    private fun answer(more: Boolean) = """{"data":{"repository":{"stargazers":{"pageInfo":{"hasNextPage":$more,"endCursor":"abc"},
        "edges":[{"starredAt":"2026-12-27T17:36:33Z","node":{"login":"new","avatarUrl":"https://example.com/n.png"}},{"starredAt":"2026-12-18T00:16:31Z","node":{"login":"old"}}]}}}}"""

    @Test fun `in GitHub's order, with the day`() {
        val (people, next) = ReposJson.newestStargazers(answer(true))
        assertEquals(listOf("new", "old"), people.map { it.login })
        assertEquals(1798392993000, people[0].since)
        assertEquals("abc", next)
    }

    @Test fun `the last page has no next one`() = assertNull(ReposJson.newestStargazers(answer(false)).second)

    @Test fun `the plain list with dates`() {
        val people = ReposJson.stargazers("""[{"starred_at":"2026-12-18T00:16:31Z","user":{"login":"old","type":"User"}},{"starred_at":null,"user":null}]""")
        assertEquals(listOf("old"), people.map { it.login })
    }
}
