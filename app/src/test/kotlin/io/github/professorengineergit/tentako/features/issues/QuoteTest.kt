package io.github.professorengineergit.tentako.features.issues

import org.junit.Assert.assertEquals
import org.junit.Test

class QuoteTest {
    private val quote = IssueActions.quoted("one\n\ntwo")

    @Test fun `the same quote again changes nothing`() {
        val draft = quote + "my answer"
        assertEquals(draft, IssueActions.withQuote(draft, quote))
        assertEquals(quote, IssueActions.withQuote(quote, quote))
    }

    @Test fun `another quote goes below`() =
        assertEquals("> one\n>\n> two\n\nmy answer\n\n> three\n\n", IssueActions.withQuote(quote + "my answer\n", IssueActions.quoted("three")))

    @Test fun `a part of an earlier quote is another quote`() =
        assertEquals("> one\n>\n> two\n\n> two\n\n", IssueActions.withQuote(quote, IssueActions.quoted("two")))

    @Test fun `an empty draft is just the quote`() = assertEquals(quote, IssueActions.withQuote("  ", quote))
}
