package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.data.Settings
import io.github.professorengineergit.tentako.data.MotionLevel
import androidx.compose.runtime.CompositionLocalProvider
import android.app.Application
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h891dp")
class ViewStartTest {
    @get:Rule val compose = createComposeRule()

    @Test fun nobodyGetsPastItWithoutChoosing() {
        val chosen = mutableListOf<Boolean>()
        compose.setContent { CompositionLocalProvider(LocalSettings provides Settings(motion = MotionLevel.OFF)) { ViewStartScreen { chosen += it } } }
        compose.onNodeWithText("Continue").assertIsNotEnabled().performClick()
        assertEquals(emptyList<Boolean>(), chosen)
        compose.onNodeWithText("Follow apps").performClick()
        compose.onNodeWithText("Continue").assertIsEnabled().performClick()
        assertEquals(listOf(true), chosen)
    }
}
