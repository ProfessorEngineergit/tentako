package io.github.professorengineergit.tentako.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class WritesTest {
    private val api = "https://api.github.com"

    @After fun forget() = Writes.forget()

    @Test fun readingANotificationLeavesThreadsAlone() {
        Writes.note("/notifications/threads/42", 5)
        assertEquals(0, Writes.lastFor("$api/repos/o/r/issues/1"))
        assertEquals(0, Writes.lastFor("issues:meta:o/r#1"))
        assertEquals(0, Writes.lastFor("$api/search/issues?q=is%3Aopen"))
        assertEquals(5, Writes.lastFor("$api/notifications?all=true"))
    }

    @Test fun aChangeToOneNumberShowsThereAndInTheLists() {
        Writes.note("/repos/O/r/issues/1/comments", 5)
        assertEquals(5, Writes.lastFor("$api/repos/o/r/issues/1?page=2"))
        assertEquals(5, Writes.lastFor("$api/repos/o/r/pulls/1"))
        assertEquals(5, Writes.lastFor("issues:meta:o/r#1"))
        assertEquals(5, Writes.lastFor("$api/repos/o/r/issues?state=open"))
        assertEquals(5, Writes.lastFor("$api/search/issues?q=repo%3Ao%2Fr"))
        assertEquals(0, Writes.lastFor("$api/repos/o/r/issues/2"))
        assertEquals(0, Writes.lastFor("$api/repos/o/other/issues/1"))
    }

    @Test fun aChangeToTheRepositoryShowsInAllOfIt() {
        Writes.note("/repos/o/r/labels", 5)
        assertEquals(5, Writes.lastFor("$api/repos/o/r/issues/2"))
        assertEquals(5, Writes.lastFor("$api/repos/o/r"))
        assertEquals(0, Writes.lastFor("$api/repos/o/r2"))
        Writes.note("/user/starred/o/r2", 7)
        assertEquals(7, Writes.lastFor("$api/repos/o/r2"))
        assertEquals(7, Writes.lastFor("$api/user/starred?per_page=10"))
    }

    @Test fun whatCannotBePlacedCountsEverywhere() {
        Writes.note(null, 5)
        assertEquals(5, Writes.lastFor("$api/repos/o/r/issues/2"))
        assertEquals(5, Writes.lastFor("pulls:head:o/r#3"))
        assertEquals(5, Writes.lastFor("$api/user/repos"))
    }
}
