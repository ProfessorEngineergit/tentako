package io.github.professorengineergit.tentako.features.repos

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FactsTest {
    @Test fun countsAreShortenedTheReadersWay() {
        assertEquals("1,234", compactCount(1234, Locale.US))
        assertEquals("53.1k", compactCount(53_199, Locale.US))
        assertEquals("999k", compactCount(999_950, Locale.US))
        assertEquals("1.5m", compactCount(1_500_000, Locale.US))
        assertEquals("1.234", compactCount(1234, Locale.GERMANY))
        assertEquals("53,1\u00a0Tsd.", compactCount(53_199, Locale.GERMANY))
        assertEquals("5.3万", compactCount(53_199, Locale.SIMPLIFIED_CHINESE))
    }

    @Test fun ourStarIsCountedOnce() {
        assertEquals(5, shownStars(5, atLoad = null, now = true))
        assertEquals(5, shownStars(5, atLoad = true, now = true))
        assertEquals(6, shownStars(5, atLoad = false, now = true))
        assertEquals(4, shownStars(5, atLoad = true, now = false))
        assertEquals(0, shownStars(0, atLoad = true, now = false))
    }

    @Test fun contributorsAreCountedUpToAPage() {
        val some = List(ReposSource.PAGE) { Person("p$it", null) }
        assertEquals("2", peopleCount(some.take(2)))
        assertEquals("30+", peopleCount(some))
    }

    @Test fun organizationRefusalsAreRecognized() {
        val app = OrgBlock.of("Although you appear to have the correct authorization credentials, the `big-corp` organization has enabled OAuth App access restrictions.", "abc")!!
        assertEquals("big-corp", app.name)
        assertEquals("https://github.com/settings/connections/applications/abc", app.grant)
        val sso = OrgBlock.of("Resource protected by organization SAML enforcement. You must grant your Personal Access Token access to this organization.", "abc")!!
        assertNull(sso.name)
        assertEquals("https://github.com/settings/tokens", sso.grant)
        assertNull(OrgBlock.of("Not Found", "abc"))
        assertNull(OrgBlock.of(null, "abc"))
    }
}
