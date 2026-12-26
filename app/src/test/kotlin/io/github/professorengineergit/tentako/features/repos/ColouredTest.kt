package io.github.professorengineergit.tentako.features.repos

import org.junit.Assert.assertEquals
import org.junit.Test

class ColouredTest {
    private val text = "val a = \"one\" // two"
    private val coloured = CodeText.Coloured(text, Highlighter.tokenize(text, Highlighter.languageFor("a.kt")!!))

    private fun shown(now: String) = coloured.on(now).map { now.substring(it.start, it.end) }

    @Test fun sameTextKeepsItsTokens() = assertEquals(listOf("val", "\"one\"", "// two"), shown(text))

    @Test fun whatComesAfterMovesAlong() = assertEquals(listOf("val", "\"one\"", "// two"), shown("val abc = \"one\" // two"))

    @Test fun aStringGrowsWhileTyping() = assertEquals(listOf("val", "\"one more\"", "// two"), shown("val a = \"one more\" // two"))

    @Test fun nothingPointsOutsideAfterDeleting() {
        for (from in 0..text.length) for (to in from..text.length) {
            val now = text.removeRange(from, to)
            coloured.on(now).forEach { assert(it.start in 0 until it.end && it.end <= now.length) }
        }
    }
}
