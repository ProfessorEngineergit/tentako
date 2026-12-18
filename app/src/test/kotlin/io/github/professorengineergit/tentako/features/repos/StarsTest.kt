package io.github.professorengineergit.tentako.features.repos

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StarsTest {
    @Test fun risingQuery() {
        assertEquals("created:>2026-12-11 language:\"Kotlin\"", StarsSource.risingQuery(7, "Kotlin", LocalDate.of(2026, 12, 18)))
        assertEquals("created:>2026-12-17", StarsSource.risingQuery(1, null, LocalDate.of(2026, 12, 18)))
    }

    @Test fun parsesLists() {
        val body = """{"data":{"viewer":{"lists":{"nodes":[{"name":"Compose","items":{"nodes":[
            {"nameWithOwner":"a/b","description":null,"primaryLanguage":{"name":"Kotlin"},"stargazerCount":5,"forkCount":1,"isPrivate":false,"isArchived":true},
            {}
        ]}}]}}}}"""
        val lists = StarsSource.parseLists(body)
        assertEquals(1, lists.size)
        assertEquals("a/b", lists[0].repos.single().fullName)
        assertEquals("Kotlin", lists[0].repos.single().language)
        assertEquals(true, lists[0].repos.single().archived)
    }

    @Test fun routes() {
        assertEquals(listOf("stars"), RepoPaths.route(listOf("stars"), emptyMap()))
        assertEquals(listOf("rising"), RepoPaths.route(listOf("trending", "kotlin"), emptyMap()))
        assertEquals(RepoPage.Stars, RepoPaths.decode(listOf("stars")))
    }
}
