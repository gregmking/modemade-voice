package com.gregmking.modemade.voice

import android.content.Context
import androidx.core.graphics.ColorUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Which skin these tests were built with. */
internal val skinName: String get() = checkNotNull(System.getProperty("skin"))

/** What each skin supplies for the button and the capsule, which are drawn outside Compose. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class LookTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test fun `the build has the skin it says it has`() =
        assertEquals("${skinName}Skin".lowercase(), SelectedSkin::class.java.simpleName.lowercase())

    @Test fun `can be read in light`() = readable()
    @Test @Config(qualifiers = "+night") fun `can be read in the dark`() = readable()

    private fun readable() {
        val widget = SelectedSkin.widgetColors
        for ((ink, ground) in listOf(
            R.color.on_key_ready to R.color.key_ready, R.color.on_key_recording to R.color.key_recording,
            R.color.on_capsule to R.color.capsule, R.color.on_capsule_action to R.color.capsule_action,
            R.color.on_menu to R.color.menu, R.color.on_menu_dim to R.color.menu, R.color.menu_check to R.color.menu,
            R.color.on_problem to R.color.problem, R.color.on_problem_action to R.color.problem_action,
            // The widget, waiting and busy.
            widget.title to context.resources.getIdentifier("modemade_widget_bg", "color", context.packageName),
            widget.onQuiet to widget.quiet, widget.onAccent to widget.accent,
        )) {
            val contrast = ColorUtils.calculateContrast(context.getColor(ink), context.getColor(ground))
            assertTrue("${context.resources.getResourceEntryName(ink)}: $contrast", contrast >= 4.5)
        }
    }

    @Test fun `each skin has its own capsule`() = SelectedCapsule.run {
        assertEquals(skinName != "nothing", cancelInside)
        assertEquals(skinName == "material", clockFont == null)
        assertEquals(skinName == "oneui", inWords)
        assertEquals(mapOf("material" to "WaveLine", "nothing" to "DotGrid", "oneui" to "VoiceBars")[skinName], meter(context).javaClass.simpleName)
    }

    @Test fun `every license can be read`() {
        assertEquals(if (skinName == "oneui") 2 else 4, licenses.size)
        for ((name, read) in licenses) assertTrue(name, read(context).length > 500)
    }
}

/** The page's color comes with the skin, whose resources a test can only find by name. */
@android.annotation.SuppressLint("DiscouragedApi")
internal fun android.content.Context.pageColor(): Int = getColor(resources.getIdentifier("modemade_page", "color", packageName))
