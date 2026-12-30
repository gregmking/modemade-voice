package com.gregmking.modemade.voice

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import com.gregmking.modemade.voice.KeyboardBar.Mode
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

/** Draws the keyboard's button in every state, into build/screens/bar.png, and presses it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], qualifiers = "w390dp-h844dp-420dpi")
class KeyboardBarTest {
    private val service = Robolectric.buildService(DictationService::class.java).get()
    private val bar = KeyboardBar(service)
    private val density = service.resources.displayMetrics.density
    private fun Int.px() = (this * density).toInt()

    private fun layOut(width: Int = 56, row: Int = 48) {
        bar.arrange(width.px(), row.px())
        fun exactly(dp: Int) = View.MeasureSpec.makeMeasureSpec(dp.px(), View.MeasureSpec.EXACTLY)
        bar.strip.measure(exactly(width), exactly(row))
        bar.strip.layout(0, 0, bar.strip.measuredWidth, bar.strip.measuredHeight)
    }

    private val place get() = bar.button.run { listOf(left + translationX.toInt(), top, width, height) }

    @Test fun `every state shows its own colors`() {
        for (mode in Mode.entries) {
            bar.mode = mode
            layOut()
            val image = Bitmap.createBitmap(bar.button.width, bar.button.height, Bitmap.Config.ARGB_8888)
            bar.button.draw(Canvas(image))
            val pixels = IntArray(image.width * image.height)
            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
            val recording = mode == Mode.Starting || mode == Mode.Listening
            for (color in if (recording) listOf(R.color.key_recording, R.color.on_key_recording) else listOf(R.color.key_ready, R.color.on_key_ready))
                assertTrue("Missing color in $mode", service.getColor(color) in pixels)
        }
    }

    @Test fun drawn() {
        val backgrounds = listOf(0xFFE9EBF0, 0xFF1D1E22, 0xFF2438FF, 0xFF898989, 0xFFDEA7CE, 0xFF00665A)
        val sheet = Bitmap.createBitmap((Mode.entries.size * 160).px(), (backgrounds.size * 60).px(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        backgrounds.forEachIndexed { row, background ->
            Mode.entries.forEachIndexed { column, mode ->
                bar.mode = mode
                layOut()
                canvas.save()
                canvas.translate((column * 160).px().toFloat(), (row * 60).px().toFloat())
                canvas.clipRect(0, 0, 160.px(), 60.px())
                canvas.drawColor(background.toInt())
                canvas.translate(52.px().toFloat(), 6 * density)
                bar.strip.draw(canvas)
                canvas.restore()
            }
        }
        File("build/screens").apply { mkdirs() }.resolve("$skinName-bar.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun `keeps its size and place whatever happens`() {
        for (width in listOf(44, 56)) {
            bar.mode = Mode.Ready
            layOut(width)
            val before = place
            assertEquals(listOf(0, width.px(), 44.px()), listOf(before[0], before[2], before[3]))
            for (mode in Mode.entries) {
                bar.mode = mode
                layOut(width)
                assertEquals("$mode at $width", before, place)
            }
        }
    }

    @Test fun `stays clear of the keys in a low row`() {
        layOut(row = 36)
        assertEquals(32.px(), bar.button.height)
    }

    @Test fun `is drawn anew only when it changes`() {
        bar.mode = Mode.Working
        val dots = bar.button.drawable
        bar.mode = Mode.Working
        assertTrue(dots === bar.button.drawable)
    }

    @Test fun `its dots stop when they can't be seen or animations are off`() {
        val sheet = Canvas(Bitmap.createBitmap(56.px(), 44.px(), Bitmap.Config.ARGB_8888))
        fun asksAgain(seen: Boolean): Boolean {
            var asked = false
            Dots(service, SelectedCapsule.dots) { seen }.apply {
                setBounds(0, 0, 24.px(), 24.px())
                callback = object : Drawable.Callback {
                    override fun invalidateDrawable(who: Drawable) { asked = true }
                    override fun scheduleDrawable(who: Drawable, what: Runnable, at: Long) = Unit
                    override fun unscheduleDrawable(who: Drawable, what: Runnable) = Unit
                }
                draw(sheet)
            }
            return asked
        }
        assertTrue(asksAgain(seen = true))
        assertFalse(asksAgain(seen = false))
        fun animate(scale: Float) = ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, scale)
        try {
            animate(0f)
            assertFalse(asksAgain(seen = true))
        } finally {
            animate(1f)
        }
    }

    @Test fun `says what a tap does`() {
        val said = Mode.entries.associateWith { bar.mode = it; bar.button.contentDescription to bar.button.isEnabled }
        assertEquals(service.getString(R.string.dictate) to true, said[Mode.Ready])
        assertEquals(service.getString(R.string.starting) to false, said[Mode.Starting])
        assertEquals(service.getString(R.string.stop) to true, said[Mode.Listening])
        assertEquals(service.getString(R.string.finishing) to false, said[Mode.Working])
        assertEquals(service.getString(R.string.retry) to true, said[Mode.Failed])
    }

    @Test fun `holding it is for the mode, but only while there is nothing to finish`() {
        var held = 0
        var taps = 0
        bar.onHold = { held++ }
        bar.onMain = { taps++ }
        for (mode in Mode.entries) {
            bar.mode = mode
            assertEquals("$mode", mode == Mode.Ready, bar.button.performLongClick())
            assertEquals("$mode", mode == Mode.Ready, bar.button.isLongClickable)
        }
        assertEquals(1, held)
        assertEquals(0, taps)
    }

    @Test fun `a slow double tap doesn't finish what it started`() {
        var taps = 0
        bar.onMain = { taps++ }
        layOut()
        bar.button.performClick()
        assertEquals(1, taps)
        bar.mode = Mode.Starting
        ShadowSystemClock.advanceBy(Duration.ofMillis(200))
        bar.mode = Mode.Listening
        ShadowSystemClock.advanceBy(Duration.ofMillis(100))
        val down = SystemClock.uptimeMillis()
        bar.button.dispatchTouchEvent(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, 40f, 40f, 0))
        ShadowSystemClock.advanceBy(Duration.ofMillis(300))
        bar.button.performClick() // Without a window, the click has to be made by hand.
        assertEquals(1, taps)
        bar.button.performClick()
        assertEquals(2, taps)
    }
}
