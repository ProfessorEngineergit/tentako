package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.features.people.markdown.InlineSize
import io.github.professorengineergit.tentako.features.people.markdown.Stage
import io.github.professorengineergit.tentako.features.people.markdown.SvgText
import io.github.professorengineergit.tentako.features.people.markdown.pictureSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class PicturesTest {
    private fun svg(attributes: String = "width=\"88\" height=\"20\"", body: String = "") = "<svg xmlns=\"http://www.w3.org/2000/svg\" $attributes>$body</svg>"
    private val none = InlineSize(null, null, null)

    @Test fun plainPicturesStayWithTheNativeRenderer() {
        assertFalse(SvgText.needsBrowser(svg(body = "<g clip-path=\"url(#a)\"><rect fill=\"#555\"/></g><style>.a{fill:red}</style><text>variable (--x)</text><filter id=\"b\"/>")))
    }

    @Test fun livelyOnesNeedABrowser() {
        for (body in listOf(
            "<animate attributeName=\"x\"/>", "<animateTransform/>", "<set attributeName=\"x\"/>", "<style>@keyframes a{}</style>", "<rect fill=\"var(--c1)\"/>",
            "<foreignObject><p>x</p></foreignObject>", "<textPath href=\"#a\">x</textPath>", "<style>@font-face{}</style>",
            "<style>@media (prefers-color-scheme: dark){}</style>",
        )) assertTrue(body, SvgText.needsBrowser(svg(body = body)))
        assertTrue(SvgText.moves(svg(body = "<animate/>")))
        assertFalse(SvgText.moves(svg(body = "<foreignObject/>")))
    }

    @Test fun sizesInCssPixels() {
        assertEquals(88f to 20f, SvgText.size(svg()))
        assertEquals(840f to 300f, SvgText.size(svg("viewBox=\"0 0 840 300\"")))
        assertEquals(840f to 300f, SvgText.size(svg("width=\"100%\" viewBox='0,0,840,300'")))
        assertEquals(420f to 150f, SvgText.size(svg("width=\"420px\" viewBox=\"0 0 840 300\"")))
        assertEquals(96f to 48f, SvgText.size(svg("width=\"72pt\" height=\"36pt\"")))
        assertEquals(300f to 150f, SvgText.size("<svg/>"))
        val (w, h) = SvgText.size(svg("width=\"9999999\" height=\"10\""))
        assertTrue(w <= 8000f && h >= 1f)
    }

    @Test fun logosInsideBadgesAreUnpacked() {
        val logo = Base64.getEncoder().encodeToString("<?xml version=\"1.0\"?><svg width=\"24\" height=\"24\"><path d=\"M0 0\"/></svg>".toByteArray())
        val flat = SvgText.flatten(svg(body = "<image x=\"5\" y=\"3\" width=\"14\" height=\"14\" href=\"data:image/svg+xml;base64,$logo\"/>"))
        assertTrue(flat, "<g><svg viewBox=\"0 0 24.0 24.0\" x=\"5\" y=\"3\" width=\"14\" height=\"14\"><path d=\"M0 0\"/></svg></g>" in flat)
        assertFalse("data:" in flat)
        val png = svg(body = "<image href=\"data:image/png;base64,AAAA\"/>")
        assertEquals(png, SvgText.flatten(png))
        val broken = svg(body = "<image href=\"data:image/svg+xml;base64,????\"/>")
        assertEquals(broken, SvgText.flatten(broken))
    }

    @Test fun entitiesThatGrowAreRefused() {
        assertTrue(SvgText.hostile("<!DOCTYPE svg [<!ENTITY a \"xxxx\"><!ENTITY b \"&a;&a;&a;\">]><svg/>"))
        assertFalse(SvgText.hostile("<!DOCTYPE svg [<!ENTITY ns \"http://www.w3.org/2000/svg\">]><svg/>"))
    }

    @Test fun thePageLoadsNothing() {
        val page = SvgText.page(svg(body = "<script>alert(1)</script>"))
        assertTrue("default-src 'none'" in page)
        assertFalse("<script" in page)
    }

    @Test fun picturesFitTheScreen() {
        assertEquals(88f to 20f, pictureSize(88f to 20f, none, 380f, 700f))
        assertEquals(380f to 190f, pictureSize(800f to 400f, none, 380f, 700f))
        assertEquals(28f to 28f, pictureSize(500f to 500f, InlineSize(28, null, null), 380f, 700f))
        assertEquals(190f to 95f, pictureSize(800f to 400f, InlineSize(null, null, .5f), 380f, 700f))
        assertEquals(112f to 28f, pictureSize(80f to 20f, InlineSize(null, 28, null), 380f, 700f))
        // both given: inside them, never squeezed
        assertEquals(100f to 50f, pictureSize(200f to 100f, InlineSize(100, 100, null), 380f, 700f))
        // a phone screenshot in landscape
        assertEquals(150f to 300f, pictureSize(1000f to 2000f, none, 800f, 300f))
        assertEquals(380f, pictureSize(100f to 1f, InlineSize(4000, null, null), 380f, 700f)!!.first)
        assertNull(pictureSize(null, none, 380f, 700f))
        assertNull(pictureSize(null, InlineSize(100, null, null), 380f, 700f))
        assertEquals(100f to 40f, pictureSize(null, InlineSize(100, 40, null), 380f, 700f))
    }

    @Test fun onlyAFewMoveAtOnceAndEveryOneIsDrawn() {
        val stage = Stage<String>(2)
        listOf("a", "b", "c").forEach { stage.enter(it, false) }
        assertEquals(setOf("a", "b"), stage.live)
        stage.seen("a")
        // c has no picture yet, a has
        assertEquals(setOf("b", "c"), stage.live)
        stage.seen("b")
        stage.seen("c")
        assertEquals(setOf("a", "b"), stage.live)
        stage.leave("a")
        assertEquals(setOf("b", "c"), stage.live)
        stage.leave("b"); stage.leave("c")
        assertEquals(emptySet<String>(), stage.live)
        stage.seen("gone")
        assertEquals(emptySet<String>(), stage.live)
    }
}
