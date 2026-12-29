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

    @Test fun `a mention goes to the end once`() {
        assertEquals("@mona ", IssueActions.withMention("", "mona"))
        assertEquals("Thanks @mona ", IssueActions.withMention("Thanks", "mona"))
        assertEquals(quote + "@mona ", IssueActions.withMention(quote, "mona"))
        assertEquals("@Mona thanks", IssueActions.withMention("@Mona thanks", "mona"))
    }

    @Test fun `a longer name or an address is not that person`() {
        assertEquals("@mona-lisa @mona ", IssueActions.withMention("@mona-lisa ", "mona"))
        assertEquals("me@mona.org @mona ", IssueActions.withMention("me@mona.org", "mona"))
    }

    @Test fun `bots are mentioned without the mark`() = assertEquals("@dependabot ", IssueActions.withMention("", "dependabot[bot]"))
}
