package com.gregmking.modemade.voice

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.gregmking.modemade.design.api.ModemadeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Moves through the app the way a person would. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "w390dp-h844dp-420dpi")
class FlowTest {
    @get:Rule val compose = createComposeRule()
    private val app = RuntimeEnvironment.getApplication()
    private val settings = Settings(app)

    @Before fun samples() {
        settings.geminiKey = "sample"
        settings.setUp = true
        KeyEar.heard.value = null
    }

    private fun open() = compose.setContent { ModemadeTheme(SelectedSkin) { App() } }
    private fun tap(text: String) = compose.onNodeWithText(text).performClick()
    /** In the list, or a button at the top of the page. */
    private fun options() {
        if (compose.onAllNodesWithText("Dictation and privacy").fetchSemanticsNodes().isNotEmpty()) compose.onNodeWithText("Dictation and privacy").performScrollTo().performClick()
        else compose.onNodeWithContentDescription("Dictation and privacy").performClick()
    }
    private fun back() = compose.onNodeWithContentDescription("Back").performClick()

    @Test fun `setup leads through what is missing`() {
        settings.setUp = false
        settings.geminiKey = ""
        open()
        tap("Set up")
        compose.onNodeWithText(app.getString(R.string.audio_title)).assertIsDisplayed()
        compose.onNodeWithContentDescription("Step 1 of 4").assertExists()
        back()
        compose.onNodeWithText("Set up").assertIsDisplayed()
    }

    @Test fun `setup skips what is there, and can be put off`() {
        settings.setUp = false
        settings.geminiKey = ""
        shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        open()
        tap("Set up")
        compose.onNodeWithText(app.getString(R.string.hear_title)).assertIsDisplayed()
        tap(app.getString(R.string.hear_done))
        compose.onNodeWithText("Add the button to your keyboard").assertIsDisplayed()
        tap("Not now")
        compose.onNodeWithText("Connect Gemini").assertIsDisplayed()
        back()
        compose.onNodeWithText("Add the button to your keyboard").assertIsDisplayed()
        tap("Not now")
        tap("Not now")
        compose.onNodeWithText("Turn on").assertIsDisplayed()
        assertTrue(settings.setUp)
    }

    @Test fun `what is missing can be fixed from home`() {
        open()
        tap("Turn on")
        compose.onNodeWithContentDescription("Step 2 of 4").assertDoesNotExist()
        tap("Android blocked it")
        compose.onNodeWithText("If Android blocked it").assertIsDisplayed()
        back()
        tap("Not now")
        compose.onNodeWithText("Turn on").assertIsDisplayed()
    }

    @Test fun `every page leads back to where it was opened`() {
        open()
        for ((page, inside) in listOf("Recent dictations" to null, "Ways to start" to app.getString(R.string.key_title), "Dictation and privacy" to "API key", "Setup check" to "API key")) {
            if (page == "Dictation and privacy") options() else compose.onNodeWithText(page).performScrollTo().performClick()
            if (inside != null) {
                compose.onNodeWithText(inside).performScrollTo().performClick()
                back()
                compose.onNodeWithText(inside).assertExists()
            }
            back()
            compose.onNodeWithText("Turn on").assertExists()
        }
        options()
        compose.onNodeWithText("Open-source licenses").performScrollTo().performClick()
        tap(licenses.last().first)
        back()
        compose.onNodeWithText(licenses.first().first).assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w900dp-h960dp-420dpi") fun `a large screen has one page at a time, unless the skin has a list beside it`() {
        open()
        compose.onNodeWithText("Ways to start").performScrollTo().performClick()
        if (SkinSidePages == null) compose.onNodeWithContentDescription("Back").assertIsDisplayed() else compose.onNodeWithContentDescription("Back").assertDoesNotExist()
        compose.onNodeWithText("Quick Settings tile").assertExists()
    }

    @Test fun `a button needs the service`() {
        open()
        compose.onNodeWithText("Ways to start").performScrollTo().performClick()
        tap(app.getString(R.string.key_title))
        compose.onNodeWithText("Turn on Modemade Voice to use a button").assertIsDisplayed()
    }

    @Test fun `a button is learned by pressing it`() {
        compose.setContent { ModemadeTheme(SelectedSkin) { KeyPage(settings, true, {}) {} } }
        compose.waitForIdle()
        assertTrue(KeyEar.listening.value)
        KeyEar.heard.value = Heard(KeyIdentity(250, 0, "gpio-keys"), 600)
        compose.waitForIdle()
        compose.onNodeWithText("Button 250").assertIsDisplayed()
        assertFalse(KeyEar.listening.value)
        assertTrue(settings.actionHold)
        tap("Press to start and stop")
        compose.waitForIdle()
        assertFalse(settings.actionHold)
        compose.onNodeWithText("Remove or change button").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(null, settings.actionKey)
        assertTrue(KeyEar.listening.value)
    }

    @Test fun `a button that never comes up can't be held`() {
        compose.setContent { ModemadeTheme(SelectedSkin) { KeyPage(settings, true, {}) {} } }
        compose.waitForIdle()
        KeyEar.heard.value = Heard(KeyIdentity(250, 0, "gpio-keys"))
        compose.mainClock.advanceTimeBy(3_500)
        compose.waitForIdle()
        compose.onNodeWithText("Press to start and stop").assertIsDisplayed()
        compose.onNodeWithText("Hold to talk").assertDoesNotExist()
    }

    @Test fun `the keyboard button has instructions only`() {
        compose.setContent { ModemadeTheme(SelectedSkin) { WaysPage(settings, {}) {} } }
        compose.onNodeWithText("Keyboard button").assertIsDisplayed().assertHasNoClickAction()
    }
}
