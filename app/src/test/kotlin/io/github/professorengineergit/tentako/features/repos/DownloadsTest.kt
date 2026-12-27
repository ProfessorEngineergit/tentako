package io.github.professorengineergit.tentako.features.repos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadsTest {
    @Test
    fun readsTheNameGitHubGivesAnArtifact() {
        assertEquals("tentako-debug.zip", Downloads.fileName("https://x.blob.core.windows.net/a/b.zip?rscd=attachment%3B+filename%3D%22tentako-debug.zip%22&rsct=application%2Fzip"))
        assertEquals("a b.apk", Downloads.fileName("https://x.net/f?se=1&rscd=attachment%3B+filename%3D%22a+b.apk%22"))
        assertEquals("a_b.zip", Downloads.fileName("https://x.net/f?rscd=attachment%3B%20filename%3D%22a%2Fb.zip%22"))
        assertNull(Downloads.fileName("https://x.net/f?rscd=inline"))
        assertNull(Downloads.fileName("https://x.net/f"))
    }
}
