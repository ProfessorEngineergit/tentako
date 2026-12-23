package io.github.professorengineergit.tentako.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LinkDefaultTest {
    @Test
    fun whoGetsTheLinks() {
        val self = "io.github.professorengineergit.tentako"
        assertEquals(LinkOwner.TENTAKO, LinkDefault.ownerOf(self, self))
        assertEquals(LinkOwner.GITHUB_APP, LinkDefault.ownerOf("com.github.android", self))
        // a browser, the system's own question, or nothing at all
        listOf("com.android.chrome", "android", "$self.debug", null).forEach { assertEquals(LinkOwner.NOBODY, LinkDefault.ownerOf(it, self)) }
    }
}
