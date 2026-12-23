package io.github.professorengineergit.tentako.features.repos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StarredTest {
    private val none = Starred.State()

    @Test fun namesIgnoreCase() = assertEquals(true, none.with("me", listOf("Square/OkHttp"), true, 10)["square/okhttp"]?.starred)

    @Test fun olderAnswersDoNotWin() {
        val fresh = none.with("me", listOf("a/b"), false, 20)
        assertEquals(false, fresh.with("me", listOf("a/b"), true, 10)["a/b"]?.starred)
        assertEquals(true, fresh.with("me", listOf("a/b"), true, 30)["a/b"]?.starred)
    }

    @Test fun aCompleteListTakesMissingStarsAway() {
        val before = none.with("me", listOf("a/b", "c/d"), true, 10).with("me", listOf("e/f"), true, 50)
        val after = before.with("me", listOf("a/b"), true, 20, complete = true)
        assertEquals(true, after["a/b"]?.starred)
        assertEquals(false, after["c/d"]?.starred)
        // starred after the list was read
        assertEquals(true, after["e/f"]?.starred)
        // a part of the list says nothing about the rest
        assertEquals(true, before.with("me", listOf("a/b"), true, 20)["c/d"]?.starred)
    }

    @Test fun anotherAccountStartsEmpty() = assertNull(none.with("me", listOf("a/b"), true, 10).with("you", listOf("c/d"), true, 20)["a/b"])

    private fun repo(name: String) = ReposDemo.repos.first().copy(fullName = name)

    @Test fun savingListsKeepsWhatWasNotTouched() {
        val lists = listOf(StarList("One", listOf(repo("a/b")), "1"), StarList("Two", emptyList(), "2"), StarList("Three", listOf(repo("A/B")), "3"))
        assertEquals(listOf("1", "2", "3"), StarsSource.merged(lists, "a/b", mapOf("2" to true)))
        assertEquals(listOf("3"), StarsSource.merged(lists, "a/b", mapOf("1" to false)))
    }

    @Test fun halfReadListsAreNotGuessed() {
        val lists = listOf(StarList("Long", listOf(repo("x/y")), "1", next = "more"), StarList("Two", emptyList(), "2"))
        assertNull(StarsSource.merged(lists, "a/b", mapOf("2" to true)))
        assertEquals(listOf("1", "2"), StarsSource.merged(lists, "a/b", mapOf("1" to true, "2" to true)))
        assertEquals(listOf("1", "2"), StarsSource.merged(lists, "x/y", mapOf("2" to true)))
    }
}
