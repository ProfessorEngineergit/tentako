package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.background.WatchedRelease
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedRankTest {
    private val hour = 3_600_000L
    private val now = 1_000_000 * hour

    private fun event(id: Int, hours: Number, kind: FeedKind = FeedKind.COMMENTED_ISSUE, actor: String = "p$id", repo: String = "a/r$id", target: String? = null) =
        FeedEvent("$id", kind, actor, null, repo, now - (hours.toDouble() * hour).toLong(), "", target = target)

    private fun release(repo: String, tag: String, hours: Int, pre: Boolean = false) = WatchedRelease(repo, tag, "", pre, now - hours * hour, "")

    private fun rank(events: List<FeedEvent>, end: Boolean = true, own: List<FeedEvent> = emptyList(), releases: List<WatchedRelease> = emptyList(), taste: Taste = Taste(), filter: FeedFilter = FeedFilter.ALL, collapse: Boolean = true) =
        FeedRank.rank(events, end, own, releases, taste, "me", collapse, filter::shows).map { it.key }

    @Test fun aReleaseBeatsSmallTalkButNotForever() {
        val talk = listOf(event(1, 1), event(2, 20))
        assertEquals(listOf("r:x/x@v1", "1", "2"), rank(talk, releases = listOf(release("x/x", "v1", 10))))
        assertEquals(listOf("1", "r:x/x@v1", "2"), rank(talk, releases = listOf(release("x/x", "v1", 18))))
    }

    @Test fun whatWasOpenedBeforeMovesUp() {
        val events = listOf(event(1, 1), event(2, 5))
        assertEquals(listOf("1", "2"), rank(events))
        assertEquals(listOf("2", "1"), rank(events, taste = Taste(repos = mapOf("a/r2" to 3.0))))
        assertEquals(listOf("2", "1"), rank(events, taste = Taste(people = mapOf("p2" to 3.0))))
    }

    @Test fun botsAndPushesAreOneLine() {
        val events = listOf(event(1, 1, actor = "x[bot]"), event(2, 2, FeedKind.PUSHED), event(3, 4))
        assertEquals(listOf("3", "q:2"), rank(events))
        // a filter asked for them
        assertEquals(listOf("3", "2", "1"), rank(events, collapse = false))
        // one is no line, and nothing else is no feed
        assertEquals(listOf("3", "2"), rank(events.drop(1)))
        assertEquals(listOf("2", "1"), rank(events.take(2)))
    }

    @Test fun aPushWhereSomebodyOftenLooksIsNoSmallThing() {
        val events = listOf(event(1, 1, FeedKind.PUSHED), event(2, 2, FeedKind.PUSHED), event(3, 3, FeedKind.PUSHED), event(4, 4))
        assertTrue("1" in rank(events, taste = Taste(repos = mapOf("a/r1" to 3.0))))
    }

    @Test fun lessOfSomethingIsNotNothing() {
        val events = listOf(event(1, 1, FeedKind.OPENED_ISSUE), event(2, 2, FeedKind.OPENED_ISSUE), event(3, 3))
        assertEquals(listOf("3", "q:2"), rank(events, taste = Taste(repos = mapOf("a/r1" to -6.0), people = mapOf("p2" to -6.0))))
    }

    @Test fun newOnesFirstThenTheLine() {
        val events = listOf(event(1, 1), event(2, 2), event(3, 5, FeedKind.CREATED_REPO), event(4, 6))
        assertEquals(listOf("1", "2", "caught-up", "3", "4"), rank(events, taste = Taste(lastVisit = now - 3 * hour)))
        // no line without something new
        assertEquals(listOf("3", "1", "2", "4"), rank(events, taste = Taste(lastVisit = now)))
    }

    @Test fun findsAreRareAndStayWhereTheyAre() {
        val items = FeedRank.rank((1..60).map { event(it, it) }, true, emptyList(), emptyList(), Taste(), "me")
        val finds = listOf("a/r2", "x/new", "x/other", "a/r60").map { Find(RepoSummary(it, null, null, null, 1, 0), "maps") }
        val all = FeedRank.with(items, finds)
        // the first one is in the list already
        assertEquals(listOf(6 to "x/new", 21 to "x/other"), all.withIndex().filter { it.value is FeedItem.Discovery }.map { it.index to it.value.repo }.take(2))
        for (n in 1..60) assertEquals(all.take(n), FeedRank.with(items.take(n), finds).take(n))
        assertEquals(emptyList<FeedItem>(), FeedRank.with(emptyList(), finds))
    }

    @Test fun loadingMoreOnlyAddsAtTheEnd() {
        val events = (1..150).map { event(it, it, if (it % 3 == 0) FeedKind.CREATED_REPO else FeedKind.PUSHED) }
        val releases = (1..40).map { release("x/r$it", "v1", it * 4) }
        val own = (200..210).map { event(it, (it - 200) * 9, FeedKind.STARRED, repo = "me/app$it") }
        for (taste in listOf(Taste(), Taste(lastVisit = now - 40 * hour))) {
        var before = emptyList<String>()
        for (n in listOf(48, 97, 150)) {
            val now = rank(events.take(n), end = n == 150, own = own, releases = releases, taste = taste)
            assertEquals(before, now.take(before.size))
            assertTrue(now.size > before.size)
            before = now
        }
        assertEquals(before.size, before.distinct().size)
        }
        assertEquals(150 + 40 + 11, rank(events, own = own, releases = releases, collapse = false).size)
    }

    @Test fun nothingTwiceAndNothingOfMyOwn() {
        val events = listOf(event(1, 1, FeedKind.RELEASED, repo = "x/x", target = "v1"), event(2, 2, actor = "Me"))
        assertEquals(listOf("r:x/x@v1"), rank(events, releases = listOf(release("x/x", "v1", 1))))
        assertEquals(listOf("1"), rank(events))
    }

    @Test fun nightliesAreOneEntry() {
        val releases = (0..9).map { release("x/x", "n$it", it * 24, pre = true) }
        assertEquals(listOf("r:x/x@n0", "r:x/x@n8"), rank(emptyList(), releases = releases))
    }

    @Test fun nobodyThreeTimesInARow() {
        val events = (1..4).map { event(it, it, actor = "same") } + event(5, 5)
        assertEquals(listOf("1", "2", "5", "3", "4"), rank(events))
    }

    @Test fun followingNobodyStillFillsIt() {
        assertEquals(listOf("r:x/x@v1"), rank(emptyList(), releases = listOf(release("x/x", "v1", 900))))
        // more may come
        assertEquals(emptyList<String>(), rank(listOf(event(1, 1)), end = false))
        assertEquals(emptyList<String>(), rank(emptyList(), releases = listOf(release("x/x", "v1", 1)), filter = FeedFilter.ISSUES))
    }

    @Test fun interestFades() {
        val month = 30 * 24 * hour
        assertEquals(2.0, FeedTaste.faded(4.0, now - month, now), 0.001)
        assertFalse(FeedTaste.faded(4.0, now + month, now) > 4.0)
    }
}
