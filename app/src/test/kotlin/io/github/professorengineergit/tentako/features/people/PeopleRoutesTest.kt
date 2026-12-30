package io.github.professorengineergit.tentako.features.people

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PeopleRoutesTest {
    private fun route(vararg parts: String, query: Map<String, String> = emptyMap()) = PeopleRoutes.route(parts.toList(), query)

    @Test fun profileLinksOpenTheProfile() {
        assertEquals(listOf("user", "octocat"), route("octocat"))
        assertEquals(listOf("user", "mona-lisa"), route("mona-lisa", query = mapOf("tab" to "overview")))
    }

    @Test fun reservedTopLevelPathsStayOnTheWeb() {
        for (path in listOf(
            "settings", "notifications", "explore", "marketplace", "pulls", "issues", "orgs", "organizations", "sponsors",
            "features", "topics", "trending", "collections", "about", "pricing", "login", "logout", "new", "search",
            "codespaces", "apps", "enterprise", "security", "site", "readme", "stars", "account",
            "customer-stories", "team", "events", "resources", "solutions", "copilot", "github-copilot", "home", "nonprofit", "mobile",
        )) {
            assertNull(path, route(path))
            assertNull(path, route(path, query = mapOf("tab" to "repositories")))
        }
        assertNull(route("Settings"))
    }

    @Test fun aDiscussionCanBeNamedByItsTitle() {
        assertEquals(listOf("octo/hello", "discussions", "titled", "A + B?"), route("octo", "hello", "discussions", query = mapOf("discussions_q" to "A+%2B+B%3F")))
        assertEquals(listOf("octo/hello", "discussions"), route("octo", "hello", "discussions"))
    }

    @Test fun invalidLoginsAreNotClaimed() {
        assertNull(route("-bad"))
        assertNull(route("bad-"))
        assertNull(route("has_underscore"))
        assertNull(route("a".repeat(40)))
    }

    @Test fun profileTabs() {
        assertEquals(listOf("repos", "octocat"), route("octocat", query = mapOf("tab" to "repositories")))
        assertEquals(listOf("starred", "octocat"), route("octocat", query = mapOf("tab" to "stars")))
        assertEquals(listOf("followers", "octocat"), route("octocat", query = mapOf("tab" to "followers")))
        assertEquals(listOf("following", "octocat"), route("octocat", query = mapOf("tab" to "following")))
        assertNull(route("octocat", query = mapOf("tab" to "packages")))
        assertNull(route("octocat", query = mapOf("tab" to "achievements")))
    }

    @Test fun organisations() {
        assertEquals(listOf("org", "github"), route("orgs", "github"))
        assertEquals(listOf("repos", "github"), route("orgs", "github", "repositories"))
        assertEquals(listOf("members", "github"), route("orgs", "github", "people"))
        assertNull(route("orgs", "github", "teams"))
    }

    @Test fun discussions() {
        assertEquals(listOf("octo/repo", "discussions"), route("octo", "repo", "discussions"))
        assertEquals(listOf("octo/repo", "discussions", "42"), route("octo", "repo", "discussions", "42"))
        fun linked(anchor: String) = PeopleRoutes.route(listOf("octo", "repo", "discussions", "42"), mapOf("#" to anchor))
        assertEquals(listOf("octo/repo", "discussions", "42", "123"), linked("discussioncomment-123"))
        assertEquals(listOf("octo/repo", "discussions", "42"), linked("discussion-42"))
        assertNull(route("octo", "repo", "discussions", "categories"))
        assertEquals(listOf("octo/repo", "discussions", "new"), route("octo", "repo", "discussions", "new"))
        assertEquals(
            listOf("octo/repo", "discussions", "new", "category=ideas", "title=a b"),
            route("octo", "repo", "discussions", "new", query = mapOf("category" to "ideas", "title" to "a+b", "?" to "category=ideas&title=a+b")),
        )
        assertEquals(listOf("octo/repo", "discussions", "category", "q-a"), route("octo", "repo", "discussions", "categories", "q-a"))
        assertNull(route("octo", "repo", "discussions", "0"))
        assertNull(route("octo", "repo", "issues"))
        assertNull(route("octo", "repo"))
    }

    @Test fun gistLinks() {
        val id = "aa5a315d61ae9438b18d"
        assertEquals(listOf("gist", id), route("gist", "octocat", id))
        assertEquals(listOf("gist", id), route("gist", id))
        assertEquals(listOf("gist", id), route("gist", "octocat", id.uppercase()))
        assertEquals(listOf("gist", id, "revisions"), route("gist", "octocat", id, "revisions"))
        assertEquals(listOf("gist", id, "rev", "3c1d0e9a"), route("gist", "octocat", id, "3c1d0e9a"))
        assertEquals(listOf("gists"), route("gist"))
        assertEquals(listOf("gists", "octocat"), route("gist", "octocat"))
        assertEquals(listOf("gists"), route("gist", "octocat", "starred"))
        assertNull(route("gist", "discover"))
        assertNull(route("gist", "octocat", "not-a-gist"))
        assertNull(route("gist", "octocat", id, "raw", "x"))
    }

    @Test fun pagesThatAreNoAccounts() {
        assertEquals(listOf("discussions"), PeopleRoutes.route(listOf("discussions"), emptyMap()))
        assertEquals(listOf("feed"), PeopleRoutes.route(listOf("dashboard"), emptyMap()))
        assertEquals(listOf("edit"), PeopleRoutes.route(listOf("settings", "profile"), emptyMap()))
        assertEquals(listOf("starred", "o"), PeopleRoutes.route(listOf("stars", "o"), emptyMap()))
        assertEquals(listOf("followers", "o"), PeopleRoutes.route(listOf("orgs", "o", "followers"), emptyMap()))
    }

    @Test fun discussionFiltersAreNoTitles() {
        assertEquals(listOf("o/r", "discussions"), route("o", "r", "discussions", query = mapOf("discussions_q" to "is%3Aopen+sort%3Atop")))
        assertEquals(listOf("o/r", "discussions", "closed"), route("o", "r", "discussions", query = mapOf("discussions_q" to "is%3Aclosed")))
    }
}
