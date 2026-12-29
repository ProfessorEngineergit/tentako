package io.github.professorengineergit.tentako.features.repos

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** `|` is the cursor, two of them a selection */
class CodeKeysTest {
    private fun at(text: String): TextFieldValue {
        val a = text.indexOf('|')
        val b = text.lastIndexOf('|')
        return if (a == b) TextFieldValue(text.replace("|", ""), TextRange(a)) else TextFieldValue(text.replace("|", ""), TextRange(a, b - 1))
    }

    private fun show(v: TextFieldValue) = StringBuilder(v.text).apply { insert(v.selection.max, "|"); if (!v.selection.collapsed) insert(v.selection.min, "|") }.toString()
    private fun enter(text: String, name: String): String = at(text).let { show(CodeKeys.returned(it, CodeKeys.type(it, "\n"), name)) }

    @Test fun returnKeepsTheIndentation() {
        assertEquals("  a\n  |b", enter("  a|b", "a.kt"))
        assertEquals("fun a() {\n    |", enter("fun a() {|", "a.kt"))
        assertEquals("fun a() {\n    |\n}", enter("fun a() {|}", "a.kt"))
        assertEquals("on:\n  |", enter("on:|", "ci.yml"))
        assertEquals("on:\n|", enter("on:|", "a.kt"))
        assertEquals("a\n|", enter("a|", "a.kt"))
        assertEquals("\n|", enter("|", "a.kt"))
    }

    @Test fun otherChangesStay() {
        val before = at("  a|")
        listOf(CodeKeys.type(before, "b"), TextFieldValue("  a\nb\n", TextRange(6)), TextFieldValue("", TextRange(0))).forEach { assertEquals(it, CodeKeys.returned(before, it, "a.kt")) }
    }

    @Test fun theFileSaysHowItIndents() {
        assertEquals("\t", CodeKeys.unit("a\n\tb\n\tc", "a.kt"))
        assertEquals("  ", CodeKeys.unit("a\n  b\n    c\nd\n  e", "a.kt"))
        assertEquals("\t", CodeKeys.unit("", "main.go"))
        assertEquals("  ", CodeKeys.unit("", "ci.yml"))
        assertEquals("    ", CodeKeys.unit("", "a.py"))
    }

    @Test fun indentAndBack() {
        assertEquals("    |a", show(CodeKeys.indent(at("|a"), "a.kt")))
        assertEquals("ab  |", show(CodeKeys.indent(at("ab|"), "a.kt")))
        assertEquals("|    a\n\n    b|\nc", show(CodeKeys.indent(at("|a\n\nb|\nc"), "a.kt")))
        assertEquals("|a\nb|", show(CodeKeys.outdent(at("|    a\n    b|"), "a.kt")))
        assertEquals("a|", show(CodeKeys.outdent(at("a|"), "a.kt")))
        assertEquals("|a", show(CodeKeys.outdent(at("  |  a"), "a.kt")))
    }

    @Test fun commentsOnAndOff() {
        assertEquals("  // a|", show(CodeKeys.comment(at("  a|"), "//")))
        assertEquals("  a|", show(CodeKeys.comment(at("  // a|"), "//")))
        assertEquals("|# a\n#   b|", show(CodeKeys.comment(at("|a\n  b|"), "#")))
        assertEquals("|# a|\nb", show(CodeKeys.comment(at("|a\n|b"), "#")))
        assertEquals("#", CodeKeys.commentSign(".github/workflows/ci.yml"))
        assertEquals("#", CodeKeys.commentSign("Dockerfile"))
        assertNull(CodeKeys.commentSign("a.json"))
    }

    @Test fun theCursorStepsOverWholeSigns() {
        assertEquals("a🎉|", show(CodeKeys.move(at("a|🎉"), 1)))
        assertEquals("a|", show(CodeKeys.move(at("a|"), 1)))
        assertEquals("|a", show(CodeKeys.move(at("|a"), -1)))
        assertEquals("|ab", show(CodeKeys.move(at("|a|b"), -1)))
    }

    @Test fun signsAreThereOnce() = listOf("a.yml", "a.kt", "a.md", "a.json").forEach { assertEquals(CodeKeys.signs(it).distinct(), CodeKeys.signs(it)) }
}
