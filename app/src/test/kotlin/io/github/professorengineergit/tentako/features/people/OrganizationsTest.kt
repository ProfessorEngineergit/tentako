package io.github.professorengineergit.tentako.features.people

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrganizationsTest {
    private val web = "https://github.com"

    @Test fun whereAccessIsGranted() {
        // the browser sign-in is an app the organization may have to approve
        assertEquals("$web/settings/connections/applications/Iv1.abc", OrgAccess.url("gho_x", "Iv1.abc", web, false))
        assertEquals(OrgAccess.APP, OrgAccess.of("gho_x", "Iv1.abc", false))
        // own tokens have no such page
        assertEquals("$web/settings/tokens", OrgAccess.url("ghp_x", "Iv1.abc", web, false))
        assertEquals("$web/settings/personal-access-tokens", OrgAccess.url("github_pat_x", "Iv1.abc", web, false))
        assertEquals(OrgAccess.TOKEN, OrgAccess.of(null, "Iv1.abc", false))
        assertEquals("https://git.corp/settings/tokens", OrgAccess.url("gho_x", "Iv1.abc", "https://git.corp", true))
        assertEquals(OrgAccess.TOKEN, OrgAccess.of("gho_x", "", false))
    }

    @Test fun organizationsFromBothSources() {
        val merged = PeopleParse.mergeAccounts(
            listOf(AccountRef("Reef", "a.png"), AccountRef("private-org", null)),
            listOf(AccountRef("reef", null, "Reef Labs"), AccountRef("other", null, "Other")),
        )
        assertEquals(listOf("Reef" to "Reef Labs", "private-org" to null, "other" to "Other"), merged.map { it.login to it.name })
    }

    @Test fun profileCountsAndAccounts() {
        val p = PeopleParse.profile(
            """{"data":{"viewer":{"__typename":"User","login":"mona","isViewer":true,"repositories":{"totalCount":12},"popular":{"nodes":[{"nameWithOwner":"mona/a","isPrivate":true}]},
            "gists":{"totalCount":0},"organizations":{"nodes":[{"login":"reef","name":"Reef"}]},
            "twitterUsername":"mona","websiteUrl":"https://mona.dev/","socialAccounts":{"nodes":[{"provider":"TWITTER","displayName":"@mona","url":"https://twitter.com/mona"},
            {"provider":"GENERIC","displayName":"https://www.mona.dev","url":"https://www.mona.dev"},{"provider":"MASTODON","displayName":"@mona@fosstodon.org","url":"https://fosstodon.org/@mona"},
            {"provider":"GENERIC","displayName":"x","url":"javascript:alert(1)"}]}}},"errors":[{"message":"OAuth App access restrictions"}]}""",
        )!!
        assertEquals(12, p.repositoryCount)
        assertEquals(0, p.gistCount)
        assertNull(p.starredCount)
        assertTrue(p.popular.single().isPrivate)
        assertEquals("Reef", p.organizations.single().name)
        assertEquals(listOf("mona.dev", "x.com/mona", "@mona@fosstodon.org"), webFacts(p).map { it.text })
    }

    @Test fun repositoriesOfAnOrganization() {
        assertTrue("type=all" in PeopleApi.orgReposPath("reef", "updated"))
        assertEquals("/orgs/reef/members", PeopleApi.membersPath("reef"))
        assertEquals("/orgs/reef/public_members", PeopleApi.publicMembersPath("reef"))
        assertEquals("ink", ownName("reef/ink", "Reef"))
        assertEquals("other/ink", ownName("other/ink", "reef"))
        assertEquals("reef/ink", ownName("reef/ink", null))
    }

    @Test fun tagsOfOneThingOnly() {
        assertTrue(tagMatches("gist-star:12", "gist-star:12"))
        assertFalse(tagMatches("gist-star:123", "gist-star:12"))
        assertTrue(tagMatches("gist-star:123", "gist-star:"))
        assertFalse(tagMatches(null, "gist-star:"))
    }

    @Test fun linksThatUsedToLeaveForTheBrowser() {
        assertEquals(listOf("o/r", "discussions", "new"), PeopleRoutes.route(listOf("o", "r", "discussions", "new", "choose"), emptyMap()))
        assertEquals(
            io.github.professorengineergit.tentako.features.repos.RepoPaths.route(listOf("o", "r", "graphs", "contributors"), emptyMap()),
            io.github.professorengineergit.tentako.features.repos.RepoPaths.route(listOf("o", "r", "contributors"), emptyMap()),
        )
    }

    @Test fun newReleasesOpenHereUnlessTheLinkFillsThemIn() {
        val paths = io.github.professorengineergit.tentako.features.repos.RepoPaths
        val parts = listOf("o", "r", "releases", "new")
        assertEquals(io.github.professorengineergit.tentako.features.repos.RepoPage.NewRelease("o/r"), paths.decode(paths.route(parts, emptyMap())!!))
        assertEquals(null, paths.route(parts, mapOf("tag" to "v1")))
    }

    @Test fun organizationsKeepTheirReadmeElsewhere() {
        assertEquals("acme/.github", PeopleApi.readmeRepo("acme", organization = true))
        assertEquals("ann/ann", PeopleApi.readmeRepo("ann", organization = false))
    }
}
