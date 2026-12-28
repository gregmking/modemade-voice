package com.gregmking.modemade.voice

import android.graphics.Rect
import android.graphics.Region
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** With what a Nothing phone with Gboard told while the keyboard came and went. */
@RunWith(RobolectricTestRunner::class)
// Regions are empty without it.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37])
class KeyboardLayoutTest {
    private fun slot(
        keys: Rect, frame: Rect, window: Rect, row: Rect? = null, arrow: Rect? = null, switcher: Rect? = null,
        density: Float = 1f, handle: Int = 108,
    ) = KeyboardLayout(keys, frame, window, row, arrow, switcher, (handle * density).roundToInt()).slot(density)

    /** The navigation row of a phone, in dp. Its two ends are alike. */
    private class Phone(val name: String, val width: Int, val edge: Int, val handle: Int, val density: Float)

    private val phones = listOf(
        Phone("Nothing A069P", 420, 8, 132, 3f),
        Phone("Pixel 11 Pro", 411, 35, 108, 2.625f),
        Phone("small, with the widest bar", 320, 0, 132, 2f),
        Phone("on its side", 900, 8, 132, 3f),
    )

    private fun Phone.px(dp: Int) = (dp * density).toInt()

    private fun Phone.end(left: Boolean) =
        if (left) Rect(px(edge), px(800), px(edge + 70), px(848)) else Rect(px(width - edge - 70), px(800), px(width - edge), px(848))

    private fun Phone.button(arrowAtLeft: Boolean = true, switcher: Boolean = false): Rect? {
        val window = Rect(0, 0, px(width), px(848))
        return slot(Rect(0, px(500), px(width), px(848)), window, window, Rect(0, px(800), px(width), px(848)),
            end(arrowAtLeft), end(!arrowAtLeft).takeIf { switcher }, density, handle)
    }

    /** Whether it touches the bar for gestures, or a control. */
    private fun Phone.covers(button: Rect, vararg controls: Rect): Boolean {
        val bar = Rect(px(width) / 2 - px(handle) / 2, px(800), px(width) / 2 + px(handle) / 2, px(848))
        return (controls.toList() + bar).any { Rect.intersects(it, button) }
    }

    @Test fun `takes the empty end opposite the arrow on every phone`() {
        for (phone in phones) for (left in listOf(true, false)) {
            val button = checkNotNull(phone.button(left)) { phone.name }
            assertFalse(phone.name, phone.covers(button, phone.end(left)))
            assertEquals("${phone.name}: as wide as ever", phone.px(56), button.width())
            assertEquals("${phone.name}: where the switcher would be", phone.end(!left).centerX().toFloat(), button.centerX().toFloat(), 2f)
            assertEquals(phone.end(left).centerY(), button.centerY())
        }
    }

    @Test fun `goes between the arrow and the bar while there is a switcher`() {
        for (phone in phones) for (left in listOf(true, false)) {
            val button = phone.button(left, switcher = true) ?: continue
            assertFalse(phone.name, phone.covers(button, phone.end(true), phone.end(false)))
            assertTrue("${phone.name}: wide enough to hit", button.width() >= phone.px(44))
            assertEquals("${phone.name}: on the arrow's side", left, button.centerX() < phone.px(phone.width) / 2)
        }
        for (phone in phones.take(2)) assertNotNull(phone.name, phone.button(switcher = true))
    }

    @Test fun `is not there when the bar leaves no room beside the switcher`() {
        assertNull(Phone("Pixel, if its bar can't be measured", 411, 35, KeyboardLayout.WIDEST_HANDLE, 2.625f).button(switcher = true))
    }

    @Test fun `fits the row measured on a Pixel 11 Pro`() {
        val window = Rect(0, 0, 1080, 2238)
        val row = Rect(0, 2112, 1080, 2238)
        val arrow = Rect(91, 2112, 274, 2238)
        val switcher = Rect(806, 2112, 989, 2238)
        fun button(switcher: Rect?) = slot(Rect(0, 1374, 1080, 2238), window, window, row, arrow, switcher, 2.625f)
        assertEquals(Rect(825, 2112, 972, 2238), button(null))
        val between = button(switcher)!!
        assertTrue("$between", between.left >= arrow.right && between.right <= 398) // The bar is drawn from 398 to 682.
    }

    @Test fun `row stays local while its parent slides and resizes`() {
        val window = Rect(0, 0, 1260, 2638)
        val row = Rect(0, 2494, 1260, 2638)
        val arrow = Rect(24, 2494, 234, 2638)
        for (offset in listOf(162, 340, 720)) {
            val frame = Rect(window).apply { offset(0, offset) }
            val keys = Rect(0, 1528 + offset, 1260, 2638 + offset)
            assertEquals(Rect(1047, 2494, 1215, 2638), slot(keys, frame, window, row, arrow, density = 3f))
            assertNull(slot(keys, frame, window, Rect(0, 0, 10, 10), arrow, density = 3f))
        }
    }

    @Test fun `a floating keyboard has a button only with controls of its own`() {
        val frame = Rect(162, 108, 2800, 1260)
        val window = Rect(0, 0, 2638, 1152)
        val keys = Rect(1638, 146, 2635, 1096)
        assertNull("nothing to go by", slot(keys, frame, window, density = 3f))
        assertNull("they are elsewhere", slot(keys, frame, window, Rect(0, 1105, 2638, 1152), Rect(24, 1105, 234, 1152), density = 3f))
        val row = Rect(1476, 844, 2473, 988)
        val button = slot(keys, frame, window, row, Rect(1500, 844, 1710, 988), density = 3f)!!
        assertTrue(row.contains(button))
        assertEquals(168, button.width())
    }

    @Test fun `three navigation buttons, or no arrow, leave no measured place`() {
        val screen = Rect(0, 0, 400, 800)
        assertNull(slot(Rect(0, 500, 400, 800), screen, screen))
        assertNull(slot(Rect(0, 500, 400, 800), screen, screen, Rect(0, 752, 400, 800)))
    }

    @Test fun `the arrow is enough without the row`() {
        val screen = Rect(0, 0, 400, 800)
        assertEquals(Rect(324, 724, 380, 772), slot(Rect(0, 500, 400, 800), screen, screen, arrow = Rect(12, 724, 84, 772)))
    }

    private fun region(vararg rects: Rect) = Region().apply { for (each in rects) op(each, Region.Op.UNION) }

    @Test fun `finds a keyboard that floats`() {
        val floating = Rect(1638, 146, 2635, 1096)
        val strip = Rect(162, 1213, 2800, 1260)
        assertEquals(floating, keyboardIn(region(floating, strip)))
        // Something pops up beside it.
        assertEquals(floating, keyboardIn(region(floating, strip, Rect(1044, 911, 2617, 1085))))
    }

    @Test fun `finds a keyboard as wide as the screen`() {
        val docked = Rect(0, 1690, 1260, 2800)
        assertEquals(docked, keyboardIn(region(docked)))
        assertTrue(keyboardIn(Region()).isEmpty)
    }
}
