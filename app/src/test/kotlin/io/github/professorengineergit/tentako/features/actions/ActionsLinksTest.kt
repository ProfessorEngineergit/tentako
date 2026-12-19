package io.github.professorengineergit.tentako.features.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActionsLinksTest {
    /** same split MainViewModel does */
    private fun route(url: String): List<String>? {
        val uri = java.net.URI(url)
        val parts = uri.path.split('/').filter { it.isNotEmpty() }
        val query = uri.query.orEmpty().split('&').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
        return ActionsLinks.route(parts, query)
    }

    @Test fun runsOfARepository() {
        assertEquals(listOf("octo/hello"), route("https://github.com/octo/hello/actions"))
        assertEquals(listOf("octo/hello", "filter", "branch:main is:failure"), route("https://github.com/octo/hello/actions?query=branch%3Amain+is%3Afailure"))
        assertEquals(listOf("octo/hello", "workflow", "ci.yml"), route("https://github.com/octo/hello/actions/workflows/ci.yml"))
    }

    @Test fun runsJobsAndAttempts() {
        assertEquals(listOf("octo/hello", "runs", "12345678901"), route("https://github.com/octo/hello/actions/runs/12345678901"))
        assertEquals(listOf("octo/hello", "jobs", "34567890123", "logs"), route("https://github.com/octo/hello/actions/runs/12345678901/job/34567890123"))
        assertEquals(listOf("octo/hello", "jobs", "34567890123", "logs"), route("https://github.com/octo/hello/actions/runs/12345678901/job/34567890123?pr=42#step:4:17"))
        assertEquals(listOf("octo/hello", "runs", "12345678901", "attempts", "2"), route("https://github.com/octo/hello/actions/runs/12345678901/attempts/2"))
        assertEquals(listOf("octo/hello", "runs", "1"), route("https://github.com/octo/hello/actions/runs/1/workflow"))
    }

    @Test fun otherPagesStayOnTheWeb() {
        assertNull(route("https://github.com/octo/hello/actions/new"))
        assertNull(route("https://github.com/octo/hello/actions/caches"))
        assertNull(route("https://github.com/octo/hello/actions/runners"))
        assertNull(route("https://github.com/octo/hello/actions/runs/abc"))
        assertNull(route("https://github.com/octo/hello/actions/runs/1/artifacts/2"))
        assertNull(route("https://github.com/octo/hello/pull/3"))
        assertNull(route("https://github.com/octo/hello"))
        assertNull(route("https://github.com/octo/hel%20lo/actions"))
    }

    @Test fun ourOwnPathsMatchTheRoutes() {
        assertEquals(route("https://github.com/o/r/actions/runs/9"), ActionsLinks.run("o/r", 9))
        assertEquals(route("https://github.com/o/r/actions/runs/9/job/7"), ActionsLinks.log("o/r", 7))
    }

    @Test fun githubsFilterTextBecomesApiFilters() {
        val f = RunFilter.parse("branch:main is:failure event:push actor:@me workflow:ci.yml", me = "mona")
        assertEquals(RunFilter(workflowFile = "ci.yml", branch = "main", status = "failure", event = "push", actor = "mona"), f)
        assertEquals("per_page=30&page=2&branch=feature%2Fx&status=failure", RunFilter(branch = "feature/x", status = "failure").query(2, 30))
        assertNull(RunFilter.parse("is:nonsense", null).status)
    }
}
