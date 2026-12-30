package io.github.professorengineergit.tentako.features.issues

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportTest {
    @Test fun knowsARepositoryHoweverItIsWritten() {
        for (text in listOf("o/r", "https://github.com/o/r", "https://github.com/o/r/releases/tag/v1?x=1#top", "https://github.com/o/r.git")) assertEquals(text, "o/r", repository(text))
        for (text in listOf("reef", "a/b/c", "my notes app", "")) assertNull(text, repository(text))
    }

    @Test fun looksForTheWordsThatSaySomething() {
        assertEquals(listOf("rotating", "crashes"), tellingWords("It crashes on rotating the map"))
        assertEquals(emptyList<String>(), tellingWords("it is so"))
        assertTrue(tellingWords("启动时崩溃").isNotEmpty())
    }

    @Test fun picturesGoToTheEndOfTheReport() {
        val draft = NewDraft(body = "Hello").withPictures(listOf("![a](u)"), emptyList())
        assertTrue(draft.body, draft.body.startsWith("Hello") && draft.body.trimEnd().endsWith("![a](u)"))
    }
}
