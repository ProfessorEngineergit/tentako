package io.github.professorengineergit.tentako.features.issues

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WritingTest {
    /** `|` is the cursor, `<` and `>` around a selection */
    private fun at(text: String): TextFieldValue {
        if ('|' in text) return TextFieldValue(text.replace("|", ""), TextRange(text.indexOf('|')))
        return TextFieldValue(text.replace("<", "").replace("}", ""), TextRange(text.indexOf('<'), text.indexOf('}') - 1))
    }

    private fun shown(value: TextFieldValue): String = value.text.let {
        if (value.selection.collapsed) it.take(value.selection.start) + "|" + it.drop(value.selection.start)
        else it.take(value.selection.min) + "<" + it.substring(value.selection.min, value.selection.max) + "}" + it.drop(value.selection.max)
    }

    private fun mark(mark: Mark, text: String) = shown(at(text).marked(mark))

    private fun enter(text: String): String {
        val before = at(text)
        val cursor = before.selection.start
        return shown(continued(before, TextFieldValue(before.text.take(cursor) + "\n" + before.text.drop(cursor), TextRange(cursor + 1))))
    }

    @Test fun marksGoAroundAndAwayAgain() {
        assertEquals("a **<bold}** b", mark(Mark.BOLD, "a <bold} b"))
        assertEquals("a <bold} b", mark(Mark.BOLD, "a **<bold}** b"))
        assertEquals("**|**", mark(Mark.BOLD, "|"))
        assertEquals("`<x}`", mark(Mark.CODE, "<x}"))
        assertEquals("a\n```\n<b\nc}\n```\n", mark(Mark.CODE, "a\n<b\nc}"))
    }

    @Test fun linksLeaveTheMissingPartSelected() {
        assertEquals("[here](<url})", mark(Mark.LINK, "<here}"))
        assertEquals("[|](https://a.b)", mark(Mark.LINK, "<https://a.b}"))
        assertEquals("[|](url)", mark(Mark.LINK, "|"))
    }

    @Test fun lineMarksTakeEveryLine() {
        assertEquals("x\n- <a\n- b}", mark(Mark.LIST, "x\n<a\nb}"))
        assertEquals("x\n<a\nb}", mark(Mark.LIST, "x\n- <a\n- b}"))
        assertEquals("- [ ] a|", mark(Mark.TASKS, "- a|"))
        assertEquals("- a|", mark(Mark.LIST, "- [x] a|"))
        assertEquals("### |", mark(Mark.HEADING, "|"))
        assertEquals("|", mark(Mark.HEADING, "## |"))
    }

    @Test fun returnGoesOnWithTheList() {
        assertEquals("- a\n- |", enter("- a|"))
        assertEquals("- [x] a\n- [ ] |", enter("- [x] a|"))
        assertEquals("  9. a\n  10. |", enter("  9. a|"))
        assertEquals("- a\n|", enter("- a\n- |"))
        assertEquals("plain\n|", enter("plain|"))
        assertEquals("---\n|", enter("---|"))
    }

    @Test fun onlyTypedReturnsCount() {
        val pasted = TextFieldValue("- a\n- b", TextRange(7))
        assertEquals(pasted, continued(at("- a|"), pasted))
    }

    @Test fun peopleAndIssuesAreAskedFor() {
        assertEquals(Ask('@', "co", 3), at("hi @co|").ask())
        assertEquals(Ask('@', "", 0), at("@|").ask())
        assertEquals(Ask('#', "12", 5), at("see (#12|)").ask()?.copy(start = 5))
        assertNull(at("mail@co|").ask())
        assertNull(at("#|").ask())
        assertNull(at("## a|").ask())
        assertNull(at("@co and|").ask())
    }

    @Test fun answersReplaceWhatWasTyped() {
        val value = at("hi @co|, there")
        assertEquals("hi @coral |, there", shown(value.answered(value.ask()!!, "coral")))
        val before = at("see #1| now")
        assertEquals("see #12 |now", shown(before.answered(before.ask()!!, "12")))
    }

    @Test fun beginningsComeFirst() {
        assertEquals(listOf("coral", "drift-co"), matching(listOf("drift-co", "coral", "Coral", "me-co", "other"), "co", "me-co"))
    }
}
