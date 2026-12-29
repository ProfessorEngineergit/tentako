package io.github.professorengineergit.tentako.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationParsingTest {
    private fun payload(type: String, url: String, latest: String = "null") = """
        [{"id":"1","unread":true,"reason":"review_requested","updated_at":"2026-01-02T03:04:05Z",
          "subject":{"title":"Fix it","type":"$type","url":$url,"latest_comment_url":$latest},
          "repository":{"full_name":"octo/repo","private":false}}]
    """

    @Test fun pullRequestGetsNumberAndWebLink() {
        val n = GitHubApi.parseNotifications(payload("PullRequest", "\"https://api.github.com/repos/octo/repo/pulls/12\"")).single()
        assertEquals(12, n.number)
        assertEquals("https://github.com/octo/repo/pull/12", n.webUrl)
        assertEquals(Reason.REVIEW_REQUESTED, n.reason)
    }

    @Test fun checkSuiteWithoutUrlLinksToActions() {
        val n = GitHubApi.parseNotifications(payload("CheckSuite", "null")).single()
        assertNull(n.number)
        assertEquals("https://github.com/octo/repo/actions", n.webUrl)
    }

    @Test fun ciNotificationsOpenTheRunsOfTheirBranch() {
        assertEquals(
            "https://github.com/o/r/actions?query=branch%3Afeature%2Fx",
            GitHubApi.actionsUrl("https://github.com/o/r", "CI workflow run failed for feature/x branch"),
        )
        assertEquals("https://github.com/o/r/actions", GitHubApi.actionsUrl("https://github.com/o/r", "Something else"))
    }

    @Test fun keepsTheLatestCommentLinkOnlyWhenItIsGitHubs() {
        val link = "https://api.github.com/repos/octo/repo/issues/comments/99"
        assertEquals(link, GitHubApi.parseNotifications(payload("Issue", "null", "\"$link\"")).single().latestCommentUrl)
        assertNull(GitHubApi.parseNotifications(payload("Issue", "null", "\"https://evil.example/x\"")).single().latestCommentUrl)
        assertNull(GitHubApi.parseNotifications(payload("Issue", "null")).single().latestCommentUrl)
    }

    @Test fun addressesBelongToTheAccountsOwnServer() {
        val api = "https://ghe.example.com/api/v3"
        val n = GitHubApi.parseNotifications(payload("Release", "null", "\"$api/repos/octo/kelp/releases/1\""), api).single()
        assertEquals("$api/repos/octo/kelp/releases/1", n.latestCommentUrl)
        assertEquals("https://ghe.example.com/${n.repository}/releases", n.webUrl)
        assertNull(GitHubApi.parseNotifications(payload("Issue", "null", "\"https://api.github.com/x\""), api).single().latestCommentUrl)
    }

    @Test fun releasesAndDiscussionsLeadToTheOneTheyAreAbout() {
        val release = GitHubApi.parseNotifications(payload("Release", "\"https://api.github.com/repos/octo/repo/releases/42\"")).single()
        assertEquals("https://github.com/octo/repo/releases?release=42", release.webUrl)
        val discussion = GitHubApi.parseNotifications(payload("Discussion", "null")).single()
        assertEquals("https://github.com/octo/repo/discussions?discussions_q=Fix+it", discussion.webUrl)
        val numbered = GitHubApi.parseNotifications(payload("Discussion", "\"https://api.github.com/repos/octo/repo/discussions/105\"")).single()
        assertEquals("https://github.com/octo/repo/discussions/105", numbered.webUrl)
        assertNull(numbered.number)
        val commit = GitHubApi.parseNotifications(payload("Commit", "\"https://api.github.com/repos/octo/repo/commits/2e4b42f0c1d2e3f4a5b6c7d8e9f0a1b2c3d4e5f6\"")).single()
        assertEquals("https://github.com/octo/repo/commit/2e4b42f0c1d2e3f4a5b6c7d8e9f0a1b2c3d4e5f6", commit.webUrl)
    }

    @Test fun anAnswerWhereYouTookPartIsNotJustWatching() {
        val n = GitHubApi.parseNotifications(payload("Issue", "null").replace("review_requested", "comment")).single()
        assertEquals(Reason.COMMENT, n.reason)
    }

    @Test fun refusalsSayWhy() {
        assertEquals("Not Found", GitHubApi.refusal("""{"message":"Not Found","documentation_url":"x"}"""))
        assertEquals("A pull request already exists for a:b.", GitHubApi.refusal("""{"message":"Validation Failed","errors":[{"resource":"PullRequest","code":"custom","message":"A pull request already exists for a:b."}]}"""))
        assertEquals("title missing field", GitHubApi.refusal("""{"message":"Validation Failed","errors":[{"resource":"Issue","field":"title","code":"missing_field"}]}"""))
        assertEquals("Could not approve (Can not approve your own pull request)", GitHubApi.refusal("""{"message":"Could not approve","errors":["Can not approve your own pull request"]}"""))
        assertEquals("Validation Failed", GitHubApi.refusal("""{"message":"Validation Failed","errors":[{}]}"""))
        assertEquals("Oops", GitHubApi.refusal("""{"errors":"Oops"}"""))
        assertNull(GitHubApi.refusal("<html>Bad gateway</html>"))
        assertNull(GitHubApi.refusal(""))
    }
}
