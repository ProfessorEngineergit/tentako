package io.github.professorengineergit.tentako.widget

import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.core.ItemState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetApiTest {
    private val issues = """
        {"total_count": 2, "incomplete_results": false, "items": [
          {"number": 42, "title": "Render SVG images", "state": "open", "draft": true,
           "user": {"login": "coral", "id": 1},
           "labels": [{"name": "ui", "color": "a2eeef"}, {"name": "bug", "color": "d73a4a"}],
           "comments": 3, "updated_at": "2026-12-01T10:00:00Z",
           "html_url": "https://github.com/octo/ink/pull/42",
           "repository_url": "https://api.github.com/repos/octo/ink",
           "pull_request": {"url": "https://api.github.com/repos/octo/ink/pulls/42", "merged_at": null}},
          {"number": 7, "title": "Crash on start", "state": "closed", "state_reason": "not_planned",
           "user": null, "labels": [], "comments": 0, "updated_at": "2026-11-30T08:00:00Z",
           "html_url": "https://github.com/octo/ink/issues/7",
           "repository_url": "https://api.github.com/repos/octo/ink"}
        ]}
    """.trimIndent()

    @Test fun parsesIssueSearch() {
        val entry = WidgetApi.parseIssues(issues)
        assertEquals(2, entry.total)
        val pull = entry.items[0]
        assertEquals(RowKind.PULL, pull.kind)
        assertEquals("octo/ink", pull.repository)
        assertEquals(ItemState.DRAFT, pull.state)
        assertEquals("coral", pull.author)
        assertEquals(listOf(RowLabel("ui", "a2eeef"), RowLabel("bug", "d73a4a")), pull.labels)
        assertEquals("https://github.com/octo/ink/pull/42", pull.url)
        val issue = entry.items[1]
        assertEquals(RowKind.ISSUE, issue.kind)
        assertEquals(ItemState.NOT_PLANNED, issue.state)
        assertNull(issue.author)
    }

    @Test fun mergedPullRequestsAreMerged() {
        val body = """{"total_count":1,"items":[{"number":1,"title":"x","state":"closed","repository_url":"https://api.github.com/repos/a/b",
            "html_url":"https://github.com/a/b/pull/1","pull_request":{"merged_at":"2026-01-01T00:00:00Z"}}]}"""
        assertEquals(ItemState.MERGED, WidgetApi.parseIssues(body).items.single().state)
    }

    @Test fun parsesRepositorySearch() {
        val body = """{"total_count": 1, "items": [{"full_name": "octo/ink", "html_url": "https://github.com/octo/ink",
            "description": "Markdown", "stargazers_count": 1284, "language": "Kotlin", "pushed_at": "2026-12-01T10:00:00Z",
            "owner": {"login": "octo"}}]}"""
        val row = WidgetApi.parseRepositories(body).items.single()
        assertEquals(RowKind.REPO, row.kind)
        assertEquals("octo/ink", row.title)
        assertEquals(1284, row.stars)
        assertEquals("Kotlin", row.language)
    }

    @Test fun parsesARun() {
        val body = """{"total_count": 120, "workflow_runs": [{"id": 9876543210, "name": "CI", "display_title": "Fix the build",
            "head_branch": "main", "status": "completed", "conclusion": "failure", "run_number": 311, "event": "push",
            "actor": {"login": "coral"}, "updated_at": "2026-12-01T10:00:00Z",
            "html_url": "https://github.com/octo/ink/actions/runs/9876543210"}]}"""
        val run = WidgetApi.parseWorstRun(body)!!
        assertEquals(9876543210, run.id)
        assertEquals("Fix the build", run.name)
        assertEquals(CiState.FAILURE, run.state)
        assertEquals("main", run.branch)
        assertEquals("https://github.com/octo/ink/actions/runs/9876543210", run.url)
        assertNull(WidgetApi.parseWorstRun("""{"total_count": 0, "workflow_runs": []}"""))
    }

    private fun run(id: Int, workflow: Int, conclusion: String, event: String = "push") =
        """{"id": $id, "workflow_id": $workflow, "name": "W$workflow", "status": "completed", "conclusion": "$conclusion", "event": "$event"}"""

    @Test fun theWorstOfTheNewestRunsCounts() {
        fun shown(vararg runs: String) = WidgetApi.parseWorstRun("""{"workflow_runs": [${runs.joinToString()}]}""")?.id
        // the lint is green and newest, the tests are not
        assertEquals(8L, shown(run(9, 1, "success"), run(8, 2, "failure"), run(7, 1, "failure")))
        // fixed since
        assertEquals(9L, shown(run(9, 1, "success"), run(8, 1, "failure"), run(7, 2, "success")))
        // someone's pull request
        assertEquals(8L, shown(run(9, 1, "failure", "pull_request"), run(8, 1, "success")))
        assertNull(shown(run(9, 1, "failure", "pull_request_target")))
    }

    @Test fun defaultBranch() {
        assertEquals("trunk", WidgetApi.parseDefaultBranch("""{"id": 1, "default_branch": "trunk"}"""))
        assertNull(WidgetApi.parseDefaultBranch("{}"))
    }

    @Test fun twoRepositoriesOfTheSameNameShowTheirOwner() {
        assertEquals(
            mapOf("octo/ink" to "octo/ink", "Coral/Ink" to "Coral/Ink", "octo/reef" to "reef"),
            ciNames(listOf("octo/ink", "Coral/Ink", "octo/reef")),
        )
    }

    @Test fun foldsRunStates() {
        assertEquals(CiState.SUCCESS, WidgetApi.ciState("completed", "success"))
        assertEquals(CiState.FAILURE, WidgetApi.ciState("completed", "timed_out"))
        assertEquals(CiState.CANCELLED, WidgetApi.ciState("completed", "cancelled"))
        assertEquals(CiState.SKIPPED, WidgetApi.ciState("completed", "skipped"))
        assertEquals(CiState.RUNNING, WidgetApi.ciState("in_progress", null))
        assertEquals(CiState.QUEUED, WidgetApi.ciState("waiting", null))
        assertEquals(CiState.APPROVAL, WidgetApi.ciState("completed", "action_required"))
        assertEquals(CiState.NEUTRAL, WidgetApi.ciState("completed", "stale"))
        // completed, but GitHub hasn't written down how yet
        assertEquals(CiState.NEUTRAL, WidgetApi.ciState("completed", null))
        assertEquals(CiState.QUEUED, WidgetApi.ciState(null, null))
    }

    @Test fun keysAndPaths() {
        val key = WidgetApi.key(SearchType.ISSUES, " is:open is:pr ")
        assertEquals("issues:is:open is:pr", key)
        assertEquals(SearchType.ISSUES, WidgetApi.typeOf(key))
        assertEquals("is:open is:pr", WidgetApi.queryOf(key))
        assertEquals(SearchType.REPOSITORIES, WidgetApi.typeOf(WidgetApi.key(SearchType.REPOSITORIES, "user:@me")))
        assertEquals("/search/issues?q=is%3Aopen+label%3A%22good+first+issue%22&sort=updated&order=desc&per_page=30",
            WidgetApi.searchPath(SearchType.ISSUES, "is:open label:\"good first issue\""))
        assertEquals("/repos/octo/ink/actions/runs?branch=release%2F1.0&per_page=50&exclude_pull_requests=true", WidgetApi.runsPath("octo/ink", "release/1.0"))
        assertEquals("/repos/octo/ink/actions/runs?per_page=50&exclude_pull_requests=true", WidgetApi.runsPath("octo/ink", null))
        // reviews widget and review-requested PR widget share one request
        assertEquals(WidgetApi.REVIEWS_QUERY, WidgetApi.pullsQuery(PullsScope.REVIEW_REQUESTED))
    }

    @Test fun linksOpenNativeScreensOrSections() {
        assertEquals(WidgetTarget.Url("https://github.com/octo/ink/issues/new"), WidgetLinks.quick(QuickAction.NEW_ISSUE, "octo/ink", null))
        assertEquals(WidgetTarget.Section(WidgetLinks.WORK), WidgetLinks.quick(QuickAction.NEW_ISSUE, "", null))
        assertEquals(WidgetTarget.Url("https://github.com/new"), WidgetLinks.quick(QuickAction.NEW_REPO, "", null))
        assertEquals(WidgetTarget.Inbox, WidgetLinks.quick(QuickAction.INBOX, "", null))
        assertEquals(WidgetTarget.Url("https://github.com/coral"), WidgetLinks.quick(QuickAction.PROFILE, "", "coral"))
        assertEquals(WidgetTarget.Section(WidgetLinks.YOU), WidgetLinks.quick(QuickAction.PROFILE, "", null))
        assertEquals(WidgetTarget.Url("https://github.com/search?q=user%3A%40me&type=repositories"), WidgetLinks.search(SearchType.REPOSITORIES, "user:@me"))
        assertEquals(WidgetTarget.Section(WidgetLinks.SEARCH), WidgetLinks.search(SearchType.ISSUES, " "))
        assertEquals(WidgetTarget.Url("https://github.com/octo/ink/actions"), WidgetLinks.actions("octo/ink"))
        assertEquals(WidgetTarget.App, WidgetLinks.actions("../x"))
        assertEquals(WidgetTarget.App, WidgetLinks.profile("not a login"))
    }

    @Test fun theGraphAlwaysLeadsToThePerson() {
        val coral = WidgetTarget.Url("https://github.com/coral")
        val you = WidgetTarget.Section(WidgetLinks.YOU)
        assertEquals(coral, profileTarget(GraphConfig.ME, CalendarEntry(login = "coral"), Session.Kind.ACCOUNT))
        assertEquals(coral, profileTarget("coral", null, Session.Kind.ACCOUNT))
        assertEquals(you, profileTarget(GraphConfig.ME, null, Session.Kind.ACCOUNT))
        assertEquals(you, profileTarget("coral", null, Session.Kind.DEMO))
        assertEquals(WidgetTarget.App, profileTarget("coral", null, Session.Kind.SIGNED_OUT))
    }
}
