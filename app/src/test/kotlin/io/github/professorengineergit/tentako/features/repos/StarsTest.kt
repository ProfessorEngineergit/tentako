package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.Problem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        assertEquals(RepoPage.Stars(), RepoPaths.decode(listOf("stars")))
        assertEquals(RepoPage.Stars("to-read"), RepoPaths.decode(listOf("stars", "to-read")))
    }

    @Test fun arranges() {
        fun repo(name: String, stars: Int, at: Long, fork: Boolean = false, archived: Boolean = false) = RepoSummary(name, null, null, stars, 0, at, isFork = fork, archived = archived)
        val all = listOf(repo("b/b", 1, 3), repo("A/a", 5, 1, fork = true), repo("c/c", 3, 2, archived = true))
        fun names(sort: StarSort, forks: Boolean = true, archived: Boolean = true) = StarsSource.arranged(all, sort, forks, archived).map { it.fullName }
        assertEquals(listOf("b/b", "A/a", "c/c"), names(StarSort.STARRED))
        assertEquals(listOf("b/b", "c/c", "A/a"), names(StarSort.UPDATED))
        assertEquals(listOf("A/a", "c/c", "b/b"), names(StarSort.STARS))
        assertEquals(listOf("A/a", "b/b", "c/c"), names(StarSort.NAME))
        assertEquals(listOf("b/b"), names(StarSort.STARS, forks = false, archived = false))
    }

    @Test fun listsKnowForksAndPushes() {
        val body = """{"data":{"viewer":{"lists":{"nodes":[{"name":"L","items":{"nodes":[{"nameWithOwner":"a/b","isFork":true,"pushedAt":"2026-12-18T10:00:00Z"}]}}]}}}}"""
        val repo = StarsSource.parseLists(body).single().repos.single()
        assertEquals(true, repo.isFork)
        assertEquals(java.time.Instant.parse("2026-12-18T10:00:00Z").toEpochMilli(), repo.updatedAt)
    }

    @Test fun refusedListsLeadToTheWebsite() {
        val blocked = Problem(R.string.problem_github, "the `big-corp` organization has enabled OAuth App access restrictions")
        val snack = StarsSource.refusal(blocked, "why", "big-corp/tool")
        assertEquals("https://github.com/big-corp/tool", snack.web)
        assertEquals(R.string.open_github, snack.action)
        // nothing to do there for other problems, or for a list itself
        assertNull(StarsSource.refusal(Problem(R.string.problem_offline), "why", "big-corp/tool").action)
        assertNull(StarsSource.refusal(blocked, "why", null).web)
    }

    @Test fun knowsWhatIsInAList() {
        fun repo(name: String) = RepoSummary(name, null, null, 0, 0, 0)
        val lists = listOf(StarList("Compose", listOf(repo("A/a"), repo("b/b"))), StarList("Tools", listOf(repo("a/A"))))
        assertEquals(mapOf("a/a" to listOf("Compose", "Tools"), "b/b" to listOf("Compose")), StarsSource.membership(lists))
    }
}
