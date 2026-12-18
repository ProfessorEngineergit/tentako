package io.github.professorengineergit.tentako.features.repos

import org.junit.Assert.assertEquals
import org.junit.Test

class BlameTest {
    @Test fun parsesRanges() {
        val body = """{"data":{"repository":{"object":{"blame":{"ranges":[
            {"startingLine":1,"endingLine":3,"age":2,"commit":{"oid":"abc","messageHeadline":"Init","committedDate":"2026-01-02T03:04:05Z","author":{"name":"Mona","user":{"login":"mona"}}}},
            {"startingLine":4,"endingLine":4,"age":9,"commit":{"oid":"def","messageHeadline":"Fix","committedDate":"2025-01-02T03:04:05Z","author":{"name":"Ghost","user":null}}}
        ]}}}}}"""
        val r = BlameSource.parse(body)
        assertEquals(2, r.size)
        assertEquals("mona", r[0].author)
        assertEquals("Ghost", r[1].author)
        assertEquals(4, r[1].start)
        assertEquals(java.time.Instant.parse("2026-01-02T03:04:05Z").toEpochMilli(), r[0].date)
    }
}
