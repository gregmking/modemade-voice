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
        for ((ink, ground) in listOf(
            R.color.on_key_ready to R.color.key_ready, R.color.on_key_recording to R.color.key_recording,
            R.color.on_capsule to R.color.capsule, R.color.on_capsule_action to R.color.capsule_action,
            R.color.on_problem to R.color.problem, R.color.on_problem_action to R.color.problem_action,
        )) {
            val contrast = ColorUtils.calculateContrast(context.getColor(ink), context.getColor(ground))
            assertTrue("${context.resources.getResourceEntryName(ink)}: $contrast", contrast >= 4.5)
        }
    }

    @Test fun `each skin has its own capsule`() = SelectedCapsule.run {
        val pixel = skinName == "material"
        assertEquals(pixel, cancelInside)
        assertEquals(pixel, aboveKeyboard)
        assertEquals(pixel, clockFont == null)
        assertEquals(if (pixel) "WaveLine" else "DotGrid", meter(context).javaClass.simpleName)
    }

    @Test fun `the capsule is above the keyboard, and never behind the camera`() {
        assertEquals("without a keyboard", 1120, PillWindow.middle(2800, null, 100, 160, 200))
        assertEquals("above the message box", 1520, PillWindow.middle(2800, 1800, 100, 160, 200))
        assertEquals("on its side", 180, PillWindow.middle(1260, 400, 100, 160, 200))
    }

    @Test fun `every license can be read`() {
        assertEquals(3, skinLicenses.size)
        for ((name, read) in skinLicenses) assertTrue(name, read(context).length > 500)
    }
}
