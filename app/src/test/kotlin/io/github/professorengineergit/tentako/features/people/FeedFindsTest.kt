package io.github.professorengineergit.tentako.features.people

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedFindsTest {
    @Test fun onlyTopicsThatComeUpAgainAndAgain() {
        val stars = List(5) { listOf("markdown", "android") } + List(3) { listOf("maps", "maps") } + listOf(listOf("chess"), listOf("chess"))
        assertEquals(listOf("markdown", "maps"), FeedFinds.topics(stars))
    }

    @Test fun readsTheAnswer() {
        val body = """{"data":{"viewer":{"starredRepositories":{"nodes":[null,{"repositoryTopics":{"nodes":[{"topic":{"name":"maps"}},null]}}]}}}}"""
        assertEquals(listOf(listOf("maps")), FeedFinds.parse(body))
        assertEquals(emptyList<List<String>>(), FeedFinds.parse("""{"data":null}"""))
    }

    @Test fun othersTomorrow() {
        val topics = (1..12).map { "t$it" }
        assertEquals(topics.toSet(), (0L..3L).flatMap { FeedFinds.today(topics, it) }.toSet())
        assertEquals(listOf("a"), FeedFinds.today(listOf("a"), 9))
    }

    @Test fun oneOfEachTopicAndNothingKnown() {
        val found = listOf("maps" to listOf("a/known", "a/one", "a/two", "a/three", "a/four"), "chess" to listOf("a/one", "b/chess"))
        assertEquals(listOf("a/one" to "maps", "b/chess" to "chess", "a/two" to "maps", "a/three" to "maps"), FeedFinds.pick(found, setOf("a/known")))
        assertTrue(FeedFinds.pick(emptyList(), emptySet()).isEmpty())
    }

    @Test fun asksForYoungOnes() =
        assertEquals("topic:maps created:>2026-03-30 pushed:>2026-11-15 stars:>25 archived:false", FeedFinds.search("maps", LocalDate.of(2026, 12, 30)))
}
