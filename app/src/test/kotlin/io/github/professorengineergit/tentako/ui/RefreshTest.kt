package io.github.professorengineergit.tentako.ui

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.platform.testTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h891dp")
class RefreshTest {
    @get:Rule val compose = createComposeRule()

    private fun top() = compose.onNodeWithText("Row 0").getUnclippedBoundsInRoot().top.value

    private fun pull(takes: Long): MutableList<Float> {
        compose.mainClock.autoAdvance = false
        var loading by mutableStateOf(false)
        compose.setContent {
            RefreshBox(loading, { loading = true }, Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize().testTag("list")) { items(40) { Text("Row $it") } }
            }
        }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithTag("list").performTouchInput { swipeDown() }
        val tops = mutableListOf<Float>()
        for (at in 100L..3_000L step 100L) {
            if (at >= takes) loading = false
            compose.mainClock.advanceTimeBy(100)
            tops += top()
        }
        return tops
    }

    @Test fun aLongLoadDoesNotHoldTheScreen() {
        val tops = pull(takes = Long.MAX_VALUE)
        assertTrue("$tops", tops[7] > 40f)
        assertEquals("$tops", 0f, tops[19], 1f)
        assertEquals("$tops", 0f, tops.last(), 1f)
    }

    @Test fun aShortOneEndsWithIt() {
        val tops = pull(takes = 400)
        assertEquals("$tops", 0f, tops[11], 1f)
    }
}
