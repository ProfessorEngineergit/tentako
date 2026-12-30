package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = android.app.Application::class)
class ToTopTest {
    @get:Rule val compose = createComposeRule()

    private fun page(list: LazyListState) {
        compose.setContent {
            ScrollAway(reset = null, list = list, header = { Text("header", Modifier.fillMaxWidth().height(80.dp)) }) {
                Box(Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.fillMaxSize().testTag("list"), state = list) { items(400) { Text("row $it", Modifier.height(48.dp)) } }
                    ToTop(list)
                }
            }
        }
        compose.onNodeWithTag("list").performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.runOnIdle { kotlinx.coroutines.runBlocking { list.scrollToItem(300) } }
        compose.waitForIdle()
    }

    @Test fun goesUpAndBringsTheHeaderBack() {
        val list = LazyListState()
        page(list)
        compose.onNodeWithText("header").assertIsNotDisplayed()
        compose.onNode(hasContentDescription("Back to top")).performClick()
        compose.waitForIdle()
        assertEquals(0, list.firstVisibleItemIndex)
        compose.onNodeWithText("header").assertIsDisplayed()
    }

    @Test fun aTouchStopsItOnTheWay() {
        val list = LazyListState()
        page(list)
        compose.mainClock.autoAdvance = false
        compose.onNode(hasContentDescription("Back to top")).performClick()
        compose.mainClock.advanceTimeBy(400)
        val moving = list.firstVisibleItemIndex
        assertTrue("$moving", moving in 1..299)
        compose.onNodeWithTag("list").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(100)
        val stopped = list.firstVisibleItemIndex
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(stopped, list.firstVisibleItemIndex)
        assertTrue("$stopped", stopped > 0)
        compose.onNodeWithTag("list").performTouchInput { up() }
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(stopped, list.firstVisibleItemIndex)
    }

    @Test fun goesToTheVeryEnd() {
        val list = LazyListState()
        page(list)
        compose.onNode(hasContentDescription("Jump to the end")).performClick()
        compose.waitForIdle()
        assertFalse(list.canScrollForward)
        // both stay where they are
        compose.onNode(hasContentDescription("Jump to the end")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Back to top")).assertIsDisplayed()
    }

    @Test fun downWaitsForAScrollExceptInConversations() {
        val list = LazyListState()
        val talk = LazyListState()
        compose.setContent {
            androidx.compose.foundation.layout.Column {
                Box(Modifier.height(200.dp)) {
                    LazyColumn(state = list) { items(100) { Text("row $it", Modifier.height(48.dp)) } }
                    ToTop(list)
                }
                Box(Modifier.height(200.dp).testTag("talk")) {
                    LazyColumn(state = talk) { items(100) { Text("comment $it", Modifier.height(48.dp)) } }
                    ToTop(talk, downFromStart = true)
                }
            }
        }
        compose.waitForIdle()
        compose.onAllNodes(hasContentDescription("Jump to the end")).assertCountEquals(1)
        compose.runOnIdle { kotlinx.coroutines.runBlocking { list.scrollToItem(1) } }
        compose.waitForIdle()
        compose.onAllNodes(hasContentDescription("Jump to the end")).assertCountEquals(2)
    }

    @Test fun onceThereTheyStayUntilTheStart() {
        val list = LazyListState()
        compose.setContent {
            Box(Modifier.height(200.dp)) {
                LazyColumn(state = list) { items(13) { Text("row $it", Modifier.height(50.dp)) } }
                ToTop(list)
            }
        }
        for (row in listOf(1, 4, 5, 9, 5, 1)) {
            compose.runOnIdle { kotlinx.coroutines.runBlocking { list.scrollToItem(row) } }
            compose.waitForIdle()
            compose.onNode(hasContentDescription("Back to top")).assertIsDisplayed()
            compose.onNode(hasContentDescription("Jump to the end")).assertIsDisplayed()
        }
        compose.runOnIdle { kotlinx.coroutines.runBlocking { list.scrollToItem(0) } }
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Back to top")).assertDoesNotExist()
    }
}
