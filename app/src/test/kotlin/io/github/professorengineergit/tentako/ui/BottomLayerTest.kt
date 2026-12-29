package io.github.professorengineergit.tentako.ui

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = android.app.Application::class)
class BottomLayerTest {
    @get:Rule val compose = createComposeRule()
    private var shows by mutableStateOf(false)
    private var tall by mutableStateOf(40.dp)
    private var closed = 0
    private lateinit var back: () -> Unit

    private fun page() = compose.setContent {
        val owner = LocalOnBackPressedDispatcherOwner.current
        back = { owner?.onBackPressedDispatcher?.onBackPressed() }
        Box(Modifier.fillMaxSize().testTag("page")) {
            BottomLayer(shows, { closed++; shows = false }) { Text("news", Modifier.fillMaxWidth().height(tall)) }
        }
    }

    private fun open() {
        page()
        compose.runOnIdle { shows = true }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        compose.onNodeWithText("news").assertIsDisplayed()
    }

    @Test fun staysWhenItsContentGrowsWhileItOpens() {
        page()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { shows = true }
        repeat(12) {
            compose.mainClock.advanceTimeBy(40)
            tall = if (it % 2 == 0) 300.dp else 90.dp
        }
        compose.mainClock.autoAdvance = true
        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithText("news").assertIsDisplayed()
        assertEquals(0, closed)
    }

    @Test fun aTapMeantForTheScreenBelowDoesNotCloseIt() {
        page()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { shows = true }
        compose.mainClock.advanceTimeBy(200)
        compose.onNodeWithTag("page").performTouchInput { click(Offset(width / 2f, 20f)) }
        compose.mainClock.advanceTimeBy(200)
        assertEquals(0, closed)
    }

    @Test fun aTapBesideItCloses() {
        open()
        compose.onNodeWithText("news").performClick()
        assertEquals(0, closed)
        compose.onNodeWithTag("page").performTouchInput { click(Offset(width / 2f, 20f)) }
        compose.waitForIdle()
        assertEquals(1, closed)
        compose.onNodeWithText("news").assertDoesNotExist()
    }

    @Test fun backCloses() {
        open()
        compose.runOnIdle { back() }
        compose.waitForIdle()
        assertEquals(1, closed)
    }

    @Test fun pullingItDownCloses() {
        open()
        compose.onNodeWithText("news").performTouchInput { swipeDown(startY = 0f, endY = 900f, durationMillis = 120) }
        compose.waitForIdle()
        assertEquals(1, closed)
    }
}
