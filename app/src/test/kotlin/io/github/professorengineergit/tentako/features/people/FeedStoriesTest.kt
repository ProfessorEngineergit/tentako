package io.github.professorengineergit.tentako.features.people

import org.junit.Assert.assertEquals
import org.junit.Test

class FeedStoriesTest {
    private fun event(id: Int, type: String, payload: String, login: String = "mona", minute: Int = id) =
        """{"id":"$id","type":"$type","actor":{"login":"$login","display_login":"${login.removeSuffix("[bot]")}"},"repo":{"name":"octo/ink"},"created_at":"2026-12-20T10:${59 - minute}:00Z","payload":$payload}"""

    private fun events(vararg e: String) = FeedParse.events(e.joinToString(",", "[", "]"))

    @Test fun botsKeepTheirName() {
        assertEquals("dependabot[bot]", events(event(1, "WatchEvent", "{}", "dependabot[bot]")).single().actor)
    }

    @Test fun aNewBranchHasNothingToCompare() {
        val push = events(event(1, "PushEvent", """{"ref":"refs/heads/main","before":"0000000000000000","head":"abcdef1234567890"}""")).single()
        assertEquals("https://github.com/octo/ink/commit/abcdef1234567890", push.url)
        // not "0 commits"
        assertEquals(0, FeedGroup(listOf(push)).commits)
    }

    @Test fun talkOnOnePullRequestIsOneEntry() {
        val pull = """"pull_request":{"number":7,"title":"T"}"""
        val groups = FeedParse.group(events(
            event(1, "PullRequestReviewCommentEvent", "{$pull}"),
            event(2, "PullRequestReviewEvent", """{$pull,"review":{"state":"APPROVED"}}"""),
            event(3, "PullRequestReviewCommentEvent", """{"pull_request":{"number":8}}"""),
        ))
        assertEquals(2, groups.size)
        assertEquals(FeedKind.REVIEWED_PULL, groups[0].lead.kind)
        // the row keeps its place when something newer joins
        assertEquals("2", groups[0].key)
    }

    @Test fun starsOnOneRepositoryAreOneEntryWhoeverGaveThem() {
        val groups = FeedParse.group(events(
            event(1, "WatchEvent", "{}", "mona"),
            event(2, "PublicEvent", "{}", "kelp"),
            event(3, "WatchEvent", "{}", "coral"),
        ))
        assertEquals(listOf(2, 1), groups.map { it.events.size })
        assertEquals(listOf("mona", "coral"), groups[0].people)
        assertEquals(listOf("octo/ink"), groups[0].repos)
    }

    @Test fun releaseNotesSkipHeadings() {
        assertEquals("Faster lists", FeedParse.notes("## What's Changed\n<!-- x -->\n* Faster lists\n* More"))
        assertEquals(null, FeedParse.notes("# Only a heading"))
    }

    @Test fun cardsKnowWhatWeStarred() {
        val body = """{"data":{"r0":{"nameWithOwner":"a/b","description":"D","stargazerCount":5,"forkCount":1,"viewerHasStarred":true,"primaryLanguage":{"name":"Kotlin","color":"#fff"}},"r1":null}}"""
        val (cards, starred) = PeopleParse.repoCards(body, listOf("a/b", "gone/repo"))
        assertEquals(setOf("a/b"), cards.keys)
        assertEquals("Kotlin", cards.getValue("a/b").language)
        assertEquals(setOf("a/b"), starred)
    }
}
