package io.github.professorengineergit.tentako.features.repos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppsTest {
    private fun release(tag: String, at: Long, repo: String = "o/app", pre: Boolean = false, draft: Boolean = false) =
        Release(tag, null, "", draft, pre, at, null, emptyList(), "https://github.com/$repo/releases/tag/$tag")

    private val fresh = AppRules.next(FollowedApp("o/app"), release("1", 10), null, 0)

    @Test fun followingIsNoNewsButTheNextVersionIs() {
        assertFalse(fresh.isNew)
        val next = AppRules.next(fresh, release("2", 20), null, 0)
        assertTrue(next.isNew)
        assertFalse(next.copy(had = next.publishedAt).isNew)
        // taken back by the project
        assertFalse(AppRules.next(fresh, release("0.9", 5), null, 0).isNew)
    }

    @Test fun anAppWithoutReleasesIsQuiet() {
        val none = AppRules.next(FollowedApp("o/app"), null, null, 7)
        assertNull(none.tag)
        assertFalse(none.isNew)
        // its first one ever is news
        assertEquals(7, none.checkedAt)
    }

    @Test fun nothingLoadsFromAProjectThatChangedHands() {
        val moved = AppRules.next(fresh, release("2", 20, repo = "stranger/app"), null, 0).copy(files = listOf(AppFile("app.apk", 1, "u")))
        assertEquals("stranger/app", moved.movedTo)
        assertNull(moved.apk(listOf("arm64-v8a")))
        assertEquals("app.apk", moved.copy(movedTo = null).apk(listOf("arm64-v8a"))?.name)
        // another spelling, or only another name
        assertNull(AppRules.next(fresh, release("2", 20, repo = "O/App2"), null, 0).movedTo)
    }

    @Test fun stableUnlessThereIsNone() {
        val beta = release("2-beta", 20, pre = true)
        assertEquals("1", AppRules.pick(listOf(release("3", 30, draft = true), beta, release("1", 10)), early = false)?.tag)
        assertEquals("2-beta", AppRules.pick(listOf(beta, release("1", 10)), early = true)?.tag)
        assertEquals("2-beta", AppRules.pick(listOf(beta), early = false)?.tag)
        assertNull(AppRules.pick(emptyList(), early = false))
    }

    @Test fun newOnesOnTop() {
        val new = FollowedApp("o/b", tag = "2", publishedAt = 5, had = 1)
        val old = FollowedApp("o/a", tag = "1", publishedAt = 9, had = 9)
        assertEquals(listOf("o/b", "o/a", "o/c"), AppRules.sorted(listOf(FollowedApp("o/c"), old, new)).map { it.repo })
    }
}
