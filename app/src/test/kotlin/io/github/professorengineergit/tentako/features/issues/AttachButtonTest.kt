package io.github.professorengineergit.tentako.features.issues

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.Problem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = android.app.Application::class)
class AttachButtonTest {
    @get:Rule val compose = createComposeRule()
    private var asked = 0

    private fun choosePhoto(demo: Boolean = false, target: suspend (String) -> Attachments.Target): AttachModel {
        val model = AttachModel { asked++; target(it) }
        compose.setContent { AttachButton(model, "o/r", "", {}, demo = demo) {} }
        compose.onNodeWithContentDescription("Add a file").performClick()
        compose.onNodeWithText("Photo or video").performClick()
        compose.waitForIdle()
        return model
    }

    @Test fun saysBeforeChoosingThatItCannotGoUp() {
        val model = choosePhoto { throw Attachments.Refused(Problem(R.string.attach_no_place)) }
        compose.onNodeWithText("Continue on the web").assertIsDisplayed()
        assertFalse(model.ready)
        assertFalse(model.checking)
    }

    @Test fun otherwiseThePickerOpens() {
        val model = choosePhoto { Attachments.Target(1) }
        assertEquals(null, model.problem)
        assertFalse(model.checking)
        // once for the menu and the picker together
        assertEquals(1, asked)
    }

    @Test fun theDemoSaysSoToo() {
        choosePhoto(demo = true) { error("not in the demo") }
        compose.onNodeWithText("Demo mode", substring = true).assertExists()
        assertEquals(0, asked)
    }
}
