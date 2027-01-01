package com.gregmking.modemade.voice

import android.graphics.Bitmap
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.ModemadeTheme
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** On an unfolded phone or a tablet, One UI keeps the app's pages in a list beside the one that is open. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], qualifiers = "w900dp-h960dp-xhdpi")
class LargeScreenTest {
    @get:Rule val compose = createComposeRule()
    private val settings = Settings(RuntimeEnvironment.getApplication())

    @Before fun samples() {
        settings.geminiKey = "sample"
        settings.setUp = true
        KeyEar.heard.value = null
    }

    private lateinit var back: OnBackPressedDispatcher

    private fun open(direction: LayoutDirection = LayoutDirection.Ltr) = compose.setContent {
        back = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
        CompositionLocalProvider(LocalLayoutDirection provides direction) { ModemadeTheme(SelectedSkin) { App() } }
    }
    private fun line(name: String) = compose.onNode(hasText(name) and isSelectable())
    private fun picture(name: String) {
        compose.waitForIdle()
        File("build/screens").apply { mkdirs() }.resolve("$skinName-$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun `pages open beside the list`() {
        open()
        line("Dictate").assertIsSelected()
        picture("large-home")
        line("Ways to start").performClick()
        line("Ways to start").assertIsSelected()
        line("Dictate").assertIsNotSelected()
        compose.onNodeWithText("Quick Settings tile").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").assertDoesNotExist()
        picture("large-ways")
        compose.runOnUiThread { back.onBackPressed() }
        line("Dictate").assertIsSelected()
    }

    @Test @Config(qualifiers = "+night") fun `beside the list in the dark`() {
        open()
        line("Ways to start").performClick()
        picture("large-ways-dark")
    }

    @Test fun `a page further in leads back to its own`() {
        open()
        line("Dictation and privacy").performClick()
        compose.onNodeWithText("API key").performScrollTo().performClick()
        line("Dictation and privacy").assertIsSelected()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("API key").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").assertDoesNotExist()
    }

    @Test fun `setting something up takes the whole screen`() {
        open()
        compose.onNodeWithText("Turn on").performClick()
        compose.waitForIdle()
        line("Dictate").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        line("Dictate").assertIsSelected()
    }

    @Test @Config(qualifiers = "w800dp-h500dp-land-xhdpi") fun `the whole list can be reached on a low screen`() {
        open()
        line("Setup check").performScrollTo().assertIsDisplayed()
        picture("large-low")
    }

    @Test @Config(fontScale = 2f) fun `beside the list in large text`() {
        open()
        line("Recent dictations").performClick()
        for (name in listOf("Dictate", "Recent dictations", "Ways to start", "Dictation and privacy", "Setup check")) line(name).performScrollTo().assertIsDisplayed()
        picture("large-text")
    }

    @Test fun `beside the list from the right`() {
        open(LayoutDirection.Rtl)
        line("Ways to start").performClick()
        assertTrue(line("Dictate").fetchSemanticsNode().boundsInRoot.left > compose.onNodeWithText("Quick Settings tile").fetchSemanticsNode().boundsInRoot.right)
        picture("large-rtl")
    }

    /** As wide as an older Galaxy Z Fold held upright. */
    @Test @Config(qualifiers = "w690dp-h820dp-xhdpi") fun `a narrow unfolded phone has the list too`() {
        open()
        line("Ways to start").performClick()
        compose.onNodeWithText("Quick Settings tile").assertIsDisplayed()
        picture("large-narrow")
    }

    @Test fun `folding keeps the page that is open`() {
        var width by mutableStateOf(900.dp)
        compose.setContent { ModemadeTheme(SelectedSkin) { Box(Modifier.width(width)) { App() } } }
        line("Ways to start").performClick()
        compose.runOnIdle { width = 390.dp }
        line("Ways to start").assertDoesNotExist()
        compose.onNodeWithText("Quick Settings tile").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
        compose.runOnIdle { width = 900.dp }
        line("Ways to start").assertIsSelected()
        compose.onNodeWithContentDescription("Back").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w650dp-h960dp-xhdpi") fun `a smaller screen has one page at a time`() {
        open()
        line("Dictate").assertDoesNotExist()
        compose.onNodeWithText("Ways to start").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
    }
}
