package io.github.professorengineergit.tentako.features.issues

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IssueReferenceTest {
    @Test fun readsTheUsualForms() {
        assertEquals("o/r" to 12, IssueReference.parse("12", "o/r"))
        assertEquals("o/r" to 12, IssueReference.parse(" #12 ", "o/r"))
        assertEquals("a/b.c" to 7, IssueReference.parse("a/b.c#7", "o/r"))
        assertEquals("a/b" to 9, IssueReference.parse("https://github.com/a/b/issues/9#issuecomment-1", "o/r"))
        assertNull(IssueReference.parse("https://github.com/a/b/pull/9", "o/r"))
        assertNull(IssueReference.parse("twelve", "o/r"))
    }

    @Test fun onlyANumberWithItsSignIsOne() {
        assertEquals(12, IssueReference.number(" #12 "))
        listOf("12", "#", "#12 crash", "crash #12", "o/r#12", "#99999999999").forEach { assertNull(it, IssueReference.number(it)) }
    }
}
