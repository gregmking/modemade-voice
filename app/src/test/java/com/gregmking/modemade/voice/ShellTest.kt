package com.gregmking.modemade.voice

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.gregmking.modemade.design.api.ModemadeTheme
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Uses the page, and draws it into build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], qualifiers = "w390dp-h844dp-420dpi")
class ShellTest {
    @get:Rule val compose = createComposeRule()
    private val settings = Settings(RuntimeEnvironment.getApplication())

    private fun show(content: @Composable () -> Unit) =
        compose.setContent { ModemadeTheme(SelectedSkin) { Column(Modifier.verticalScroll(rememberScrollState())) { content() } } }

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun draw(name: String) {
        compose.setContent { ModemadeTheme(SelectedSkin) { Shell() } }
        compose.waitForIdle()
        val picture = compose.onRoot().captureToImage().asAndroidBitmap()
        File("build/screens").apply { mkdirs() }.resolve("$skinName-$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun `says what the service can do before it is switched on`() {
        draw("shell")
        compose.onNodeWithText("Allow the microphone").assertIsDisplayed()
        compose.onNodeWithText("Google receives your audio", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Agree and open settings").performScrollTo().assertIsDisplayed()
    }

    @Test @Config(qualifiers = "+night") fun dark() = draw("shell-dark")

    @Test fun `the style is kept`() {
        draw("shell")
        // The buttons are in a row that scrolls by itself, so the page is scrolled to what is below them.
        compose.onNodeWithText("Tidies what you say", substring = true).performScrollTo()
        compose.onNodeWithText("Word for word").performClick()
        compose.waitForIdle()
        assertTrue(settings.verbatim)
        compose.onNodeWithText("Smart").performClick()
        compose.waitForIdle()
        assertFalse(settings.verbatim)
    }

    @Test fun `a license opens and closes`() {
        draw("shell")
        compose.onNodeWithText(skinLicenses.first().first).performScrollTo().performClick()
        compose.onNodeWithText("Back").performClick()
        compose.onNodeWithText("Setup").assertIsDisplayed()
    }

    @Test fun `only a key that Google takes is saved`() {
        var answer: IOException? = GeminiError(401)
        var ready = false
        show { GeminiKey(settings, { answer?.let { throw it } }) { ready = it } }
        compose.onNodeWithContentDescription("Gemini API key").performTextInput("sample")
        compose.onNodeWithText("Verify key").performScrollTo().performClick()
        waitFor("Gemini denied access. Check your key and project permissions.")
        assertFalse(settings.hasKey)
        answer = null
        compose.onNodeWithText("Verify key").performClick()
        waitFor("Key verified and saved.")
        assertEquals("sample", settings.geminiKey)
        assertTrue(ready)
        compose.onNodeWithText("Remove key").performScrollTo().performClick()
        compose.waitForIdle()
        assertFalse(settings.hasKey)
        assertFalse(ready)
    }

    @Test fun `an unreadable key is reported`() {
        RuntimeEnvironment.getApplication().getSharedPreferences("dictation", 0).edit().putString("gemini_key", "AAAA").commit()
        show { GeminiKey(settings, {}) {} }
        waitFor(RuntimeEnvironment.getApplication().getString(R.string.unreadable_key))
    }

    @Test fun `what is kept can be deleted`() {
        val key = KeyGenerator.getInstance("AES").generateKey()
        val history = History(File("build/recent-$skinName").apply { deleteRecursively(); mkdirs() }, Vault { key })
        val now = System.currentTimeMillis()
        history.add(Said(now, "Let’s meet Wednesday after lunch."))
        history.save(Recording(ByteArray(80 * BYTES_PER_SECOND), 80 * BYTES_PER_SECOND), now + 1)
        show { Recent(history, settings) }
        compose.onNodeWithText("A recording of 1:20, waiting to be sent").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Delete").performScrollTo().performClick()
        compose.waitUntil(5_000) { history.unsent.value.isEmpty() }
        compose.onNodeWithText("Clear the list").performScrollTo().performClick()
        compose.onNodeWithText("Clear transcripts").performClick()
        compose.waitUntil(5_000) { history.said.value.isEmpty() }
    }

    @Test fun `every trouble has its own words`() {
        assertEquals(Trouble.entries.size, Trouble.entries.map(Trouble::about).toSet().size)
        assertEquals(listOf(Trouble.Offline, Trouble.Service, Trouble.Limit), listOf(IOException(), SocketTimeoutException(), GeminiError(429)).map(Trouble::of))
    }

    @Test fun `knows where phones list the service`() {
        assertEquals(R.string.access_samsung, deviceHint("SAMSUNG"))
        assertEquals(null, deviceHint("Other"))
    }
}
