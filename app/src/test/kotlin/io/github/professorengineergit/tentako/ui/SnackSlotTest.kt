package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = android.app.Application::class)
class SnackSlotTest {
    @get:Rule val compose = createComposeRule()
    private var bar by mutableStateOf(true)

    private fun page() {
        compose.setContent {
            val host = remember { SnackbarHostState() }
            Box(Modifier.fillMaxSize().testTag("page")) {
                Box(Modifier.align(Alignment.BottomCenter)) { if (bar) MeasuredBar { Box(Modifier.fillMaxWidth().height(80.dp).testTag("bar")) } }
                LaunchedEffect(Unit) { host.showSnackbar("news", duration = SnackbarDuration.Indefinite) }
                SnackSlot(host)
            }
        }
        compose.waitForIdle()
    }

    private fun message() = compose.onNodeWithText("news").getBoundsInRoot()
    private fun page(tag: String) = compose.onNodeWithTag(tag).getBoundsInRoot()

    @Test fun sitsAboveTheBarOfTheScreen() {
        page()
        assertTrue(message().bottom <= page("bar").top)
        assertTrue(message().top > page("page").bottom / 2)
    }

    @Test fun staysAtTheBottomWhenTheScreenGoes() {
        page()
        compose.runOnIdle { bar = false }
        compose.waitForIdle()
        assertTrue(message().top > page("page").bottom / 2)
        assertEquals(0, bottomBars.size)
    }
}
