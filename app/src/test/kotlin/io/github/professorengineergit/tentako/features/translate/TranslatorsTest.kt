package io.github.professorengineergit.tentako.features.translate

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.translate.TranslationFailed.Reason
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = android.app.Application::class)
class TranslatorsTest {
    @Test fun saysWhenTheTranslatorCannotBeStarted() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        AppGraph.init(app)
        shadowOf(app).declareActionUnbindable("${Translators.OFFLINE}.ITranslationService")
        val failed = runCatching { runBlocking { Translators.translate(listOf("Hello"), "en", "de") } }.exceptionOrNull() as TranslationFailed
        assertEquals(Reason.UNREACHABLE, failed.reason)
        val snack = Translations.message(failed)
        assertEquals(R.string.translate_unreachable, snack.text)
        assertNotNull(snack.onAction)
    }

    @Test fun passesOnWhatTheTranslatorSays() {
        val snack = Translations.message(TranslationFailed(Reason.FAILED, why = "Language pair en -> de not installed"))
        assertEquals(R.string.translate_failed_why, snack.text)
        assertEquals(listOf("Language pair en -> de not installed"), snack.args)
        assertEquals(R.string.translate_failed, Translations.message(TranslationFailed(Reason.FAILED)).text)
    }
}
