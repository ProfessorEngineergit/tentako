package io.github.professorengineergit.tentako.background

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseAtomTest {
    private fun entry(path: String, title: String, at: String) = """
        <entry><id>tag:github.com,2008:Repository/1/x</id><updated>$at</updated>
        <link rel="alternate" type="text/html" href="https://github.com/o/r/releases/tag/$path"/><title>$title</title></entry>"""

    @Test fun readsWhatTheWebsiteSends() {
        val xml = "<feed><title>Release notes from r</title><updated>2026-12-30T00:00:00Z</updated>" +
            entry("v1.0", "v1.0", "2026-11-01T10:00:00Z") + entry("v1.1%2B5", "Tom &amp; Jerry", "2026-12-01T10:00:00Z") + "<entry>nonsense</entry></feed>"
        val found = ReleaseAtom.parse("o/r", xml)
        assertEquals(listOf("v1.1+5", "v1.0"), found.map { it.tag })
        assertEquals(listOf("Tom & Jerry", ""), found.map { it.name })
        assertEquals("https://github.com/o/r/releases/tag/v1.1%2B5", found[0].url)
    }

    @Test fun nothingInsideIsNoError() = assertEquals(emptyList<WatchedRelease>(), ReleaseAtom.parse("o/r", "<feed></feed>"))

    @Test fun knowsEarlyVersionsByTheirName() {
        for (tag in listOf("v2.0-beta.1", "3.0.0-RC2", "nightly", "1.0-alpha")) assertTrue(tag, ReleaseAtom.looksEarly(tag))
        for (tag in listOf("v2.0", "arch-1.2", "premium-3", "device-1")) assertFalse(tag, ReleaseAtom.looksEarly(tag))
    }
}
