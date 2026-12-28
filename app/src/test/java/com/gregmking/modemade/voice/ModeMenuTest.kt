package com.gregmking.modemade.voice

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the menu for the mode, into build/screens/menu.png, and chooses from it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], qualifiers = "w390dp-h844dp-420dpi")
class ModeMenuTest {
    private val service = Robolectric.buildService(DictationService::class.java).get()
    private val chosen = ArrayList<Boolean>()
    private val menu = ModeMenu(service) { chosen += it }
    private val metrics = service.resources.displayMetrics
    private fun Int.px() = (this * metrics.density).toInt()

    private fun build(exact: Boolean, left: Int = 320): ViewGroup {
        val (width, height) = metrics.widthPixels to metrics.heightPixels
        val button = Rect(left.px(), height - 48.px(), (left + 56).px(), height)
        return menu.build(button, width, height, exact).apply {
            measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            layout(0, 0, width, height)
            getChildAt(0).run { animate().cancel(); alpha = 1f; translationY = 0f }
        }
    }

    private fun View.all(): List<View> = listOf(this) + if (this is ViewGroup) (0 until childCount).flatMap { getChildAt(it).all() } else emptyList()

    /** The two choices. */
    private fun View.rows() = all().filter { it.hasOnClickListeners() && it !== this }

    @Test fun drawn() {
        val view = build(exact = false)
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        Canvas(image).apply { drawColor(service.getColor(R.color.window)) }.let(view::draw)
        val night = if (service.resources.configuration.isNightModeActive) "-dark" else ""
        File("build/screens").apply { mkdirs() }.resolve("$skinName-menu$night.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test @Config(qualifiers = "+night") fun `drawn in the dark`() = drawn()

    @Test fun `shows which one it is, and tells which one is chosen`() {
        for (exact in listOf(false, true)) assertEquals(listOf(!exact, exact), build(exact).rows().map { it.isSelected })
        build(exact = false).rows().last().performClick()
        build(exact = true).rows().first().performClick()
        assertEquals(listOf(true, false), chosen)
    }

    @Test fun `a tap beside it chooses nothing`() {
        build(exact = false).performClick()
        assertTrue(chosen.isEmpty())
    }

    @Test fun `is above the button and on the screen, wherever that is`() {
        for (left in listOf(0, 170, 334)) build(exact = false, left).run {
            val card = getChildAt(0)
            assertTrue(card.left >= 12.px() && card.right <= width - 12.px())
            assertTrue(card.bottom <= height - 48.px())
        }
    }

    @Test @Config(qualifiers = "w320dp-h568dp", fontScale = 2f) fun `can be read on a small phone with large text`() = build(exact = false).run {
        assertTrue(getChildAt(0).top >= 0)
        for (text in all().filterIsInstance<TextView>()) assertEquals(0, (0 until text.lineCount).sumOf { text.layout.getEllipsisCount(it) })
    }
}
