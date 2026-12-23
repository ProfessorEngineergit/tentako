package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.core.ItemState
import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectsTest {
    @Test fun oneRefusingOrganisationIsNamedAndHidesNothing() {
        val body = """{"data":{"viewer":{"projectsV2":{"nodes":[{"id":"A","number":1,"title":"Mine","owner":{"login":"me"}}]},
            "organizations":{"nodes":[{"login":"open","projectsV2":{"nodes":[]}},{"login":"Closed-Org","projectsV2":null},null]}}},
            "errors":[{"type":"FORBIDDEN","message":"Although you appear to have the correct authorization credentials, the `Closed-Org` organization has enabled OAuth App access restrictions."}]}"""
        val found = ProjectsSource.parseProjects(body)
        assertEquals(listOf("A"), found.projects.map { it.id })
        assertEquals(listOf("Closed-Org"), found.missing)
        assertEquals(1, found.unnamed)
        assertEquals("Closed-Org", found.block?.name)
    }

    @Test fun parsesListWithOrganisations() {
        val body = """{"data":{"viewer":{"projectsV2":{"nodes":[{"id":"A","number":1,"title":"Mine","closed":false,"url":"","owner":{"login":"me"}}]},
            "organizations":{"nodes":[{"projectsV2":{"nodes":[{"id":"B","number":2,"title":"Team","closed":true,"url":"","owner":{"login":"org"}}]}}]}}}}"""
        assertEquals(listOf("A", "B"), ProjectsSource.parseList(body).map { it.id })
    }

    @Test fun parsesTheOnesOfARepository() {
        val body = """{"data":{"at":{"projectsV2":{"nodes":[{"id":"A","number":2,"title":"Roadmap","closed":false,"owner":{"login":"o"}},null]}}}}"""
        assertEquals(listOf("Roadmap"), ProjectsSource.parseOf(body).map { it.title })
        assertEquals(emptyList<ProjectSummary>(), ProjectsSource.parseOf("""{"data":{"at":null}}"""))
    }
}
