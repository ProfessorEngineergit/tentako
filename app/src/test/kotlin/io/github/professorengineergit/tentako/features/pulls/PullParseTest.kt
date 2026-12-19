package io.github.professorengineergit.tentako.features.pulls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PullParseTest {
    private val pull = PullParse.pull(Fixtures.read("pull.json"))

    @Test
    fun readsThePullRequest() {
        assertEquals(1347, pull.number)
        assertTrue(pull.open)
        assertFalse(pull.merged)
        assertEquals("behind", pull.mergeableState)
        assertEquals("new-topic", pull.headRef)
        assertEquals("octocat/repo", pull.headRepo)
        assertEquals("octocat:new-topic", pull.headLabel)
        assertEquals("main", pull.baseRef)
        assertEquals("octo/repo", pull.baseRepo)
        assertEquals("PR_kwDOAbc123", pull.nodeId)
        assertEquals(listOf("hubot"), pull.requestedReviewers)
        assertEquals(listOf("justice-league"), pull.requestedTeams)
        assertFalse(pull.autoMerge)
        assertEquals(5, pull.changedFiles)
    }

    @Test
    fun readsWhatTheRepositoryAllows() {
        val repo = PullParse.repo(Fixtures.read("repo.json"))
        assertEquals(listOf(MergeMethod.MERGE, MergeMethod.SQUASH), repo.methods)
        assertTrue(repo.canPush)
        assertTrue(repo.allowAutoMerge)
        assertTrue(repo.deleteBranchOnMerge)
    }

    @Test
    fun readsFiles() {
        val files = PullParse.files(Fixtures.read("files.json"))
        assertEquals(4, files.size)
        assertEquals(FileStatus.RENAMED, files[1].status)
        assertEquals("ARCHITECTURE.md", files[1].previousFilename)
        assertEquals(FileStatus.ADDED, files[2].status)
        assertNull(files[2].patch)
        assertEquals(7, files[0].additions)
    }

    @Test
    fun reviewersShowTheirLatestDecision() {
        val reviews = PullParse.reviews(Fixtures.read("reviews.json"))
        val status = PullLogic.reviewers(reviews, pull).associateBy { it.name }
        // monalisa approved, then commented: still approved
        assertEquals(ReviewState.APPROVED, status["monalisa"]?.state)
        assertEquals(ReviewState.CHANGES_REQUESTED, status["spacecat"]?.state)
        // hubot commented but was re-requested: pending
        assertEquals(ReviewState.PENDING, status["hubot"]?.state)
        assertTrue(status["hubot"]!!.requested)
        // author's own replies aren't reviews
        assertNull(status["octocat"])
        assertTrue(status["justice-league"]!!.isTeam)
        assertEquals(4, status.size)
    }

    @Test
    fun combinesCheckRunsAndStatuses() {
        val checks = PullParse.checkRuns(Fixtures.read("check_runs.json")) + PullParse.statuses(Fixtures.read("status.json"))
        assertEquals(5, checks.size)
        val build = checks.first { it.name == "build" }
        assertEquals(CheckState.SUCCESS, build.state)
        assertEquals(210_000L, build.durationMillis)
        assertTrue(build.isActions)
        val lint = checks.first { it.name == "lint" }
        assertEquals(CheckState.FAILURE, lint.state)
        assertEquals("timed_out", lint.detail)
        assertFalse(lint.isActions)
        assertEquals(CheckState.PENDING, checks.first { it.name == "deploy preview" }.state)
        assertEquals("https://github.com/octo/repo/runs/6", checks.first { it.name == "deploy preview" }.url)
        assertEquals(CheckState.PENDING, checks.first { it.name == "license/cla" }.state)

        val counts = PullLogic.counts(checks)
        assertEquals(CheckCounts(passing = 2, failing = 1, pending = 2, other = 0), counts)
        assertEquals("lint", PullLogic.sorted(checks).first().name)
        assertEquals(PullLogic.Status.CHECKS_FAILING, PullLogic.status(pull, counts))
        assertEquals(PullLogic.Status.BEHIND, PullLogic.status(pull, CheckCounts(1, 0, 0, 0)))
        assertEquals(PullLogic.Status.CONFLICTS, PullLogic.status(pull.copy(mergeable = false), counts))
        assertEquals(PullLogic.Status.DRAFT, PullLogic.status(pull.copy(draft = true), counts))
        assertEquals(PullLogic.Status.MERGED, PullLogic.status(pull.copy(merged = true, open = false), counts))
        assertEquals(PullLogic.Status.READY, PullLogic.status(pull.copy(mergeableState = "clean"), CheckCounts(3, 0, 0, 1)))
    }

    @Test
    fun groupsReviewCommentsIntoThreads() {
        val comments = PullParse.comments(Fixtures.read("comments.json"))
        val meta = PullParse.meta(Fixtures.read("meta.json"))
        val threads = PullLogic.threads(comments, meta)
        assertEquals(3, threads.size)
        val first = threads.first { it.root.id == 10L }
        assertEquals(listOf(11L), first.replies.map { it.id })
        assertEquals("PRRT_10", first.threadId)
        assertTrue(first.resolved)
        assertTrue(first.canResolve)
        val range = threads.first { it.root.id == 12L }
        assertEquals(CommentAnchor(46, Side.RIGHT, 42, Side.LEFT), range.anchor)
        val old = threads.first { it.root.id == 13L }
        assertTrue(old.outdated)
        assertNull(old.anchor)
        assertNull(old.threadId)

        assertEquals("VIEWED", meta.viewed["README.md"])
        assertEquals("DISMISSED", meta.viewed["docs/ARCHITECTURE.md"])
    }

    @Test
    fun readsCommitStatesFromTheRollup() {
        val body = """{"data":{"repository":{"pullRequest":{"commits":{"nodes":[
            {"commit":{"oid":"aaa1111","statusCheckRollup":{"state":"SUCCESS"}}},
            {"commit":{"oid":"bbb2222","statusCheckRollup":null}},
            {"commit":{"oid":"ccc3333","statusCheckRollup":{"state":"ERROR"}}}]}}}}}"""
        assertEquals(mapOf("aaa1111" to CheckState.SUCCESS, "ccc3333" to CheckState.FAILURE), PullParse.rollup(body))
    }

    @Test
    fun defaultTitleOfANewPullRequest() {
        val one = listOf(CommitInfo("a", "Fix the cache\n\nDetails", "A", null, 0))
        assertEquals("Fix the cache", PullLogic.defaultTitle("feature/x", one))
        assertEquals("Offline banner", PullLogic.defaultTitle("octo:feature/offline-banner", one + one))
    }
}
