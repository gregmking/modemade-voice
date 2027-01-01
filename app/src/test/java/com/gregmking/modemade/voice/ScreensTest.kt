package com.gregmking.modemade.voice

import android.graphics.Bitmap
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Opens every screen, and leaves a picture of each in build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], qualifiers = "w390dp-h844dp-420dpi")
class ScreensTest {
    @get:Rule val compose = createComposeRule()
    private val app = RuntimeEnvironment.getApplication()
    private val settings = Settings(app)

    @Before fun samples() {
        settings.geminiKey = "sample"
        KeyEar.heard.value = null
    }

    private fun save(name: String, picture: Bitmap) =
        File("build/screens").apply { mkdirs() }.resolve("$skinName-$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 90, it) }

    private fun draw(name: String, content: @Composable () -> Unit) {
        compose.setContent { ModemadeTheme(SelectedSkin, content = content) }
        compose.waitForIdle()
        save(name, compose.onRoot().captureToImage().asAndroidBitmap())
    }

    private fun waitFor(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun history(filled: Boolean = true): History {
        val key = KeyGenerator.getInstance("AES").generateKey()
        val history = History(File("build/recent-$skinName").apply { deleteRecursively(); mkdirs() }, Vault { key })
        if (filled) {
            val now = System.currentTimeMillis()
            history.add(Said(now - 86_400_000L, "Buy milk on the way home."))
            history.add(Said(now, "I’m running ten minutes late. Can you order for me?"))
        }
        return history
    }

    @Test fun home() {
        val history = history()
        draw("home") { Home(settings, null, history) {} }
        compose.onNodeWithText(app.getString(R.string.ready)).assertIsDisplayed()
        compose.onNodeWithText("I’m running ten minutes late. Can you order for me?").assertIsDisplayed()
        compose.onNodeWithText("Word for word").performClick()
        compose.waitForIdle()
        assertTrue(settings.verbatim)
    }
    @Test @Config(qualifiers = "+night") fun `home in the dark`() = history().let { draw("home-dark") { Home(settings, null, it) {} } }
    @Test fun `home keeps the latest text to itself`() {
        settings.showPreview = false
        val history = history()
        draw("home-quiet") { Home(settings, null, history) {} }
        compose.onNodeWithText("I’m running ten minutes late", substring = true).assertDoesNotExist()
    }
    @Test fun `home says what went wrong`() {
        settings.trouble = Trouble.Key
        var opened: Screen? = null
        draw("home-trouble") { Home(settings, null, null) { opened = it } }
        compose.onNodeWithText(app.getString(Trouble.Key.about)).assertIsDisplayed()
        // The same key would be refused again.
        compose.onNodeWithText("API key").performClick()
        assertEquals(Screen.Gemini, opened)
    }
    @Test fun `home says what is missing`() {
        for (hitch in Hitch.entries) assertTrue(app.getString(hitch.about).isNotEmpty())
        var opened: Screen? = null
        draw("home-off") { Home(settings, Hitch.Button, null) { opened = it } }
        compose.onNodeWithText("Turn on").performClick()
        assertEquals(Screen.Button, opened)
    }
    @Test fun `every trouble has its own words`() {
        assertEquals(Trouble.entries.size, Trouble.entries.map(Trouble::about).toSet().size)
        assertEquals(listOf(Trouble.Offline, Trouble.Service, Trouble.Limit), listOf(IOException(), SocketTimeoutException(), GeminiError(429)).map(Trouble::of))
    }

    @Test fun recent() {
        val history = history()
        history.save(Recording(ByteArray(80 * BYTES_PER_SECOND), 80 * BYTES_PER_SECOND), System.currentTimeMillis())
        draw("recent") { RecentPage(history, settings, { true }) {} }
        compose.onNodeWithText("1:20 recording, waiting to be sent").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Delete").performScrollTo().performClick()
        compose.waitUntil(5_000) { history.unsent.value.isEmpty() }
        if (SkinRecentMenus != null) {
            compose.onNodeWithText("Yesterday").assertExists()
            compose.onNodeWithText("Buy milk on the way home.").performScrollTo().performClick()
            compose.onNodeWithText("Remove").performClick()
            compose.waitUntil(5_000) { history.said.value.size == 1 }
            compose.onNodeWithContentDescription("More options").performClick()
            compose.onNodeWithText("Clear all").performClick()
        } else compose.onNodeWithText("Clear all").performScrollTo().performClick()
        compose.onNode(hasText("Clear all") and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntil(5_000) { history.said.value.isEmpty() }
        waitFor("No dictations yet")
        save("recent-empty", compose.onRoot().captureToImage().asAndroidBitmap())
    }
    @Test fun `a menu closes when another dictation takes the place of its own`() {
        if (SkinRecentMenus == null) return
        val history = history()
        val now = System.currentTimeMillis()
        compose.setContent { ModemadeTheme(SelectedSkin) { RecentPage(history, settings, { true }) {} } }
        compose.onNodeWithText("I’m running ten minutes late. Can you order for me?").performClick()
        compose.onNodeWithText("Remove").assertExists()
        history.add(Said(now + 1_000, "The newest."))
        waitFor("The newest.")
        compose.onNodeWithText("Remove").assertDoesNotExist()
        // One that waited to be sent comes in last, and is still under its day.
        history.add(Said(now - 2 * 86_400_000L, "The oldest."))
        waitFor("The oldest.")
        fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y
        assertTrue(top("The newest.") < top("Buy milk on the way home.") && top("Buy milk on the way home.") < top("The oldest."))
    }
    @Test fun `a recording being sent says so`() {
        val history = history(filled = false)
        history.save(Recording(ByteArray(80 * BYTES_PER_SECOND), 80 * BYTES_PER_SECOND), System.currentTimeMillis())
        val sending = MutableStateFlow<File?>(history.unsent.value.single())
        draw("loading-sending") { RecentPage(history, settings, { true }, sending) {} }
        compose.onNodeWithText("Sending 1:20", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Try again").assertDoesNotExist()
        sending.value = null
        waitFor("1:20 recording, waiting to be sent")
    }
    @Test fun `a key being checked says so`() {
        settings.geminiKey = ""
        val answer = CompletableDeferred<Unit>()
        draw("loading-key") { Page("") { GeminiKey(settings, { answer.await() }) } }
        compose.onNode(hasSetTextAction()).performTextInput("sample")
        compose.onNodeWithText("Verify key").performScrollTo().performClick()
        waitFor("Checking key…")
        compose.onNodeWithText("Verify key").assertIsNotEnabled()
        save("loading-key", compose.onRoot().captureToImage().asAndroidBitmap())
        answer.complete(Unit)
        waitFor("Key verified and saved")
    }
    @Test @Config(qualifiers = "+night") fun `recent in the dark`() = history().let { draw("recent-dark") { RecentPage(it, settings, { true }) {} } }

    @Test @Config(qualifiers = "+h1400dp") fun options() {
        settings.saveVocabulary(listOf("Modemade", "Siobhan"))
        draw("options") { OptionsPage(settings, false, {}) {} }
        compose.onNodeWithText("Word for word").performClick()
        compose.onNodeWithText("Save recent dictations").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(settings.verbatim)
        assertFalse(settings.saveHistory)
        compose.onNodeWithText("Show latest text on Home").assertDoesNotExist()
    }
    @Test @Config(qualifiers = "+h1400dp-night") fun `options in the dark`() = draw("options-dark") { OptionsPage(settings, false, {}) {} }
    @Test fun `vocabulary is saved when asked`() {
        settings.saveVocabulary(listOf("Modemade"))
        draw("vocabulary") { OptionsPage(settings, false, {}) {} }
        waitFor("Modemade")
        compose.onNodeWithText("Save vocabulary").assertDoesNotExist()
        compose.onNodeWithContentDescription("Names and phrases").performScrollTo().performTextInput("\nSiobhan")
        compose.onNodeWithText("Not saved yet").assertExists()
        assertEquals(listOf("Modemade"), settings.vocabulary())
        compose.onNodeWithText("Save vocabulary").performScrollTo().performClick()
        waitFor("Vocabulary saved")
        assertEquals(listOf("Modemade", "Siobhan"), settings.vocabulary())
        compose.onNodeWithContentDescription("Names and phrases").performTextInput("x".repeat(130))
        compose.onNodeWithText("Save vocabulary").assertIsNotEnabled()
    }
    @Test fun gemini() = draw("gemini") { GeminiPage(settings) {} }

    @Test fun `only a key that Google takes is saved`() {
        settings.geminiKey = ""
        var answer: IOException? = GeminiError(401)
        var ready = false
        draw("key") { Page("") { GeminiKey(settings, { answer?.let { throw it } }) { ready = it } } }
        compose.onNode(hasSetTextAction()).performTextInput("sample")
        compose.onNodeWithText("Verify key").performScrollTo().performClick()
        waitFor("Gemini didn’t accept this key. Check the key and its project permissions.")
        assertFalse(settings.hasKey)
        answer = null
        compose.onNodeWithText("Verify key").performClick()
        waitFor("Key verified and saved")
        assertEquals("sample", settings.geminiKey)
        assertTrue(ready)
        compose.onNodeWithText("Remove key").performScrollTo().performClick()
        compose.waitForIdle()
        assertFalse(settings.hasKey)
        assertFalse(ready)
    }
    @Test fun `an unreadable key is reported`() {
        app.getSharedPreferences("dictation", 0).edit().putString("gemini_key", "AAAA").commit()
        draw("key-unreadable") { GeminiPage(settings) {} }
        waitFor(app.getString(R.string.unreadable_key))
    }

    @Test @Config(qualifiers = "+h1200dp") fun diagnostics() = draw("check") { Diagnostics(settings, true, true, true, {}) {} }
    @Test @Config(qualifiers = "+h1200dp-night") fun `diagnostics in the dark`() = draw("check-dark") { Diagnostics(settings, true, false, false, {}) {} }
    @Test @Config(qualifiers = "+h1200dp") fun `setup check says what the key needs`() {
        settings.geminiKey = ""
        draw("check-no-key") { Diagnostics(settings, true, true, true, {}) {} }
        waitFor(app.getString(R.string.no_key_info))
        compose.onNodeWithText(app.getString(R.string.check_key_help)).assertDoesNotExist()
    }
    @Test @Config(qualifiers = "+h1200dp") fun `setup check reports an unreadable key`() {
        app.getSharedPreferences("dictation", 0).edit().putString("gemini_key", "AAAA").commit()
        draw("check-unreadable") { Diagnostics(settings, true, true, true, {}) {} }
        waitFor(app.getString(R.string.unreadable_key))
        compose.onNodeWithText(app.getString(R.string.check_key_help)).assertDoesNotExist()
    }
    @Test fun ways() = draw("ways") { WaysPage(settings, {}) {} }
    @Test @Config(qualifiers = "+night") fun `ways in the dark`() = draw("ways-dark") { WaysPage(settings, {}) {} }
    @Test fun `asks for a button`() = draw("key-find") { KeyPage(settings, true, {}) {} }
    @Test fun `knows its button`() {
        settings.actionKey = KeyIdentity(250, 0, "gpio-keys")
        draw("key-set") { KeyPage(settings, true, {}) {} }
    }
    @Test fun `help for this phone`() = draw("key-help") { KeyHelpPage({}, "Nothing") }
    @Test fun `help for other phones`() {
        draw("key-help-other") { KeyHelpPage({}, "Google") }
        compose.onNodeWithText("Essential", substring = true).assertDoesNotExist()
    }

    @Test fun welcome() = draw("setup0") { Welcome {} }
    @Test fun microphone() = draw("setup1") { AllowMicrophone(true, {}) {} }
    @Test fun `hears you`() {
        compose.mainClock.autoAdvance = false
        val ear = Ear(0.8f)
        compose.setContent { ModemadeTheme(SelectedSkin) { HearYou({}, {}, ear) } }
        repeat(60) {
            ear.hear(0.02f + 0.05f * kotlin.math.abs(kotlin.math.sin(it * 0.7f)))
            compose.mainClock.advanceTimeBy(110)
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(110)
        save("setup1-hear", compose.onRoot().captureToImage().asAndroidBitmap())
        compose.onNodeWithContentDescription(app.getString(R.string.hear_voice)).assertExists()
        ear.lose(true)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("There’s no sound from the microphone.", substring = true).assertExists()
    }
    @Test fun button() {
        draw("setup2") { AddButton(true, {}, {}) {} }
        compose.onNodeWithText("Your audio while you dictate.", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Agree and open settings").assertIsDisplayed()
    }
    @Test @Config(qualifiers = "+night") fun `button in the dark`() = draw("setup2-dark") { AddButton(true, {}, {}) {} }
    @Test fun blocked() = draw("setup2b") { Blocked(true) {} }
    @Test fun connect() = draw("setup3") { ConnectGemini(settings, {}) {} }
    @Test fun `try it`() = draw("setup4") { TryIt(true, true, {}) {} }

    @Test @Config(qualifiers = "w320dp-h568dp", fontScale = 2f) fun `small phone with large text`() {
        draw("small") { AddButton(true, {}, {}) {} }
        compose.onNodeWithText("Agree and open settings").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Dictation is blocked in password fields.", substring = true).performScrollTo().assertIsDisplayed()
    }
    @Test @Config(qualifiers = "w320dp-h1200dp", fontScale = 2f) fun `home on a small phone with large text`() = history().let { draw("small-home") { Home(settings, null, it) {} } }

    @Test fun `a license can be read`() {
        draw("license") { LicensePage(0) {} }
        compose.onNodeWithText(licenses.first().first).assertIsDisplayed()
    }

    @Test fun widget() = drawWidget("widget")
    @Test @Config(qualifiers = "+night") fun `widget in the dark`() = drawWidget("widget-dark")

    /** Both sizes, waiting and then recording. */
    private fun drawWidget(name: String) {
        val density = app.resources.displayMetrics.density
        val sheet = Bitmap.createBitmap((340 * density).toInt(), (180 * density).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(sheet).apply { drawColor(app.pageColor()) }
        for ((row, busy) in listOf(false, true).withIndex()) {
            for ((column, width) in listOf(80, 176).withIndex()) {
                val since = if (busy) android.os.SystemClock.elapsedRealtime() - 12_000 else null
                val view = DictateWidget.view(app, if (width == 80) R.layout.widget else R.layout.widget_wide, busy, since).apply(app, FrameLayout(app))
                view.measure(exactly(width * density), exactly(80 * density))
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                canvas.save()
                canvas.translate((10 + column * 90) * density, (5 + row * 85) * density)
                view.draw(canvas)
                canvas.restore()
            }
        }
        save(name, sheet)
    }

    @Test @Config(fontScale = 2f) fun `the widget's word stays whole two cells wide, in the largest text`() {
        val density = app.resources.displayMetrics.density
        val view = DictateWidget.view(app, R.layout.widget_wide, busy = false, since = null).apply(app, FrameLayout(app))
        view.measure(exactly(138 * density), exactly(61 * density))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        view.findViewById<android.widget.TextView>(R.id.word)?.let { assertEquals(0, it.layout.getEllipsisCount(0)) }
    }

    private fun exactly(size: Float) = View.MeasureSpec.makeMeasureSpec(size.toInt(), View.MeasureSpec.EXACTLY)

    @Test fun `knows where phones list the service`() {
        assertEquals(R.string.access_samsung, deviceHint("SAMSUNG"))
        assertEquals(null, deviceHint("Other"))
    }
    @Test fun `notices another button in the same place`() {
        fun turnOn(vararg names: String) = android.provider.Settings.Secure.putString(app.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, names.joinToString(":"))
        turnOn("${app.packageName}/${DictationService::class.java.name}", "com.other/.Service")
        assertTrue(app.buttonOn())
        assertFalse(app.otherButtonOn())
        turnOn("com.gregmking.soonersaid/.DictationService")
        assertFalse(app.buttonOn())
        assertTrue(app.otherButtonOn())
    }
}
