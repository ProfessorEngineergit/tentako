package io.github.professorengineergit.tentako.features.people

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.professorengineergit.tentako.features.people.markdown.HiddenLetters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.awt.Font
import java.awt.font.FontRenderContext

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class HiddenLettersTest {
    @Test fun theLetterIsTheSameOnItsNewCode() {
        val assets = ApplicationProvider.getApplicationContext<Context>().assets
        val lines = FontRenderContext(null, true, true)
        for (name in listOf("latin/jlm_cmr10", "base/jlm_cmmi10", "maths/jlm_cmsy10", "maths/jlm_msam10", "maths/jlm_msbm10")) {
            val bytes = assets.open("org/scilab/forge/jlatexmath/fonts/$name.ttf").use { it.readBytes() }
            val before = Font.createFont(Font.TRUETYPE_FONT, bytes.inputStream()).deriveFont(100f)
            val after = Font.createFont(Font.TRUETYPE_FONT, HiddenLetters.moved(bytes).inputStream()).deriveFont(100f)
            assertTrue(name, after.canDisplay(HiddenLetters.SHOWN))
            assertFalse(name, after.canDisplay('a'))
            fun width(font: Font, c: Char) = font.createGlyphVector(lines, charArrayOf(c)).getGlyphMetrics(0).advanceX
            assertTrue(name, width(after, HiddenLetters.SHOWN) > 0)
            if (width(before, HiddenLetters.HIDDEN) > 0) assertEquals(name, width(before, HiddenLetters.HIDDEN), width(after, HiddenLetters.SHOWN), 0.01f)
        }
    }
}
