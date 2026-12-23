package io.github.professorengineergit.tentako.features.more

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoreParseTest {
    @Test fun invitations() {
        val repo = MoreParse.repoInvitations(
            """[{"id":1,"repository":{"full_name":"o/r","owner":{"login":"o","avatar_url":"https://a"}},"inviter":{"login":"ann"},
            "permissions":"write","created_at":"2026-12-01T00:00:00Z","expired":true}]""",
        ).single()
        assertEquals("o/r", repo.name)
        assertEquals("ann", repo.inviter)
        assertTrue(repo.expired)
        val orgs = MoreParse.orgInvitations(
            """[{"state":"pending","role":"admin","organization":{"login":"acme"}},{"state":"active","organization":{"login":"old"}}]""",
        )
        assertEquals(listOf("org:acme"), orgs.map { it.key })
    }

    private fun event(id: Long, type: String, ref: String, at: String) =
        """{"id":$id,"before":"b$id","after":"a$id","ref":"$ref","timestamp":"$at","activity_type":"$type","actor":null}"""

    @Test fun onlyBranchesThatAreStillGoneCanComeBack() {
        val events = MoreParse.activity(
            "[" + listOf(
                event(5, "branch_creation", "refs/heads/again", "2026-12-05T00:00:00Z"),
                event(4, "branch_deletion", "refs/heads/again", "2026-12-04T00:00:00Z"),
                event(3, "branch_deletion", "refs/heads/a/gone", "2026-12-03T00:00:00Z"),
                event(2, "force_push", "refs/heads/a/gone", "2026-12-02T00:00:00Z"),
                event(1, "something_new", "refs/heads/x", "2026-12-01T00:00:00Z"),
            ).joinToString(",") + "]",
        )
        assertEquals(setOf(3L), MoreParse.restorable(events))
        assertEquals("a/gone", events[2].branch)
        assertEquals(RepoEvent.Type.OTHER, events[4].type)
    }

    @Test fun deployments() {
        val d = MoreParse.deployments(
            """{"data":{"repository":{"deployments":{"nodes":[null,{"id":"D","environment":"production","state":"ACTIVE","createdAt":"2026-12-01T00:00:00Z",
            "commitOid":"abc","ref":null,"commit":{"messageHeadline":"hi"},"creator":null,"latestStatus":{"environmentUrl":"javascript:x","logUrl":"https://l"}}]}}}}""",
        ).single()
        assertEquals(Deployment.State.ACTIVE, d.state)
        assertNull("only web addresses are opened", d.siteUrl)
        assertEquals("https://l", d.logUrl)
    }

    @Test fun theWorstPartDecidesTheStatus() {
        val s = MoreParse.status(
            """{"components":[{"name":"Issues","status":"operational"},{"name":"Actions","status":"partial_outage"},{"name":"Visit www.githubstatus.com for more information","status":"operational"}],
            "incidents":[{"name":"Slow","impact":"minor","created_at":"2026-12-01T00:00:00Z","incident_updates":[{"body":"looking"},{"body":"old"}]}]}""",
        )
        assertEquals(ServiceStatus.Level.PARTIAL, s.worst)
        assertEquals(2, s.parts.size)
        assertEquals("looking", s.incidents.single().update)
        assertEquals(ServiceStatus.Level.OK, MoreParse.status("{}").worst)
    }

    @Test fun addresses() {
        assertEquals(listOf("o/r", "activity"), MoreFeature.route(listOf("o", "r", "activity"), emptyMap()))
        assertEquals(listOf("o/r", "deployments"), MoreFeature.route(listOf("o", "r", "deployments", "production"), emptyMap()))
        assertEquals(listOf("invitations"), MoreFeature.route(listOf("o", "r", "invitations"), emptyMap()))
        assertEquals(listOf("invitations"), MoreFeature.route(listOf("orgs", "acme", "invitation"), emptyMap()))
        assertEquals(listOf("teams", "acme", "core"), MoreFeature.route(listOf("orgs", "acme", "teams", "core"), emptyMap()))
        assertEquals(listOf("blocked"), MoreFeature.route(listOf("settings", "blocked_users"), emptyMap()))
        assertNull(MoreFeature.route(listOf("o", "r", "issues"), emptyMap()))
    }
}
