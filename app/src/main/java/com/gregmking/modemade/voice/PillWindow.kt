package com.gregmking.modemade.voice

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Region
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager

/**
 * A window of its own over every app and any keyboard. It never takes the cursor. [low], it is in the middle, just above where a
 * message is written. Otherwise it is at the left, and higher up. It is no wider than [widest], and the capsule in it is [tall].
 */
internal class PillWindow(
    private val context: Context, private val view: View, private val low: Boolean, private val widest: Int, private val tall: Int,
) {
    private val manager = context.getSystemService(WindowManager::class.java)
    private var hit: Rect? = null
    var open = false
        private set

    init {
        // A new window takes every tap until it is told otherwise.
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = tell()
            override fun onViewDetachedFromWindow(view: View) = Unit
        })
    }

    /** Where the keyboard began when this was opened, and how high the screen was: once that is turned, it tells nothing. */
    private var keyboard: Pair<Int, Int>? = null
    /** Where the capsule ends, from the top of the screen. */
    private var bottom = 0

    /** Clear of the camera and the navigation bar, which can be at the left when the phone is on its side. */
    @SuppressLint("RtlHardcoded")
    private fun place(height: Int): WindowManager.LayoutParams {
        val screen = manager.maximumWindowMetrics
        val free = screen.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout() or WindowInsets.Type.navigationBars())
        val edges = if (low) free.left + free.right else free.left
        val width = minOf(widest, screen.bounds.width() - edges)
        val top = keyboard?.takeIf { low && it.second == screen.bounds.height() }?.first
        val middle = middle(screen.bounds.height(), top, free.top, tall, (ABOVE * context.resources.displayMetrics.density).toInt())
        bottom = middle + tall / 2
        return WindowManager.LayoutParams(
            width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            title = "Modemade Voice"
            gravity = Gravity.LEFT or Gravity.TOP // Also where people read from right to left: it isn't part of their page.
            x = if (low) free.left + (screen.bounds.width() - edges - width) / 2 else free.left
            y = middle - height / 2
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            windowAnimations = 0
        }
    }

    /** Also when it is open, as the screen may have turned. Only a new one looks where the keyboard is: from then on it stays. */
    fun show(height: Int, keyboardTop: () -> Int?) {
        if (!open) keep(keyboardTop())
        show(height)
    }

    /** Goes above a keyboard that begins at [top], if it would be on it otherwise. */
    fun avoid(top: Int?) {
        if (!low || !open || top == null || top >= bottom) return
        keep(top)
        show(view.layoutParams.height)
    }

    private fun keep(top: Int?) {
        keyboard = top?.let { it to manager.maximumWindowMetrics.bounds.height() }
    }

    private fun show(height: Int) {
        try {
            if (open) manager.updateViewLayout(view, place(height)) else manager.addView(view, place(height))
            open = true
        } catch (e: RuntimeException) {
            // The service checks attachment before opening the microphone.
            Log.w("ModemadeVoice", "No pill: ${e.javaClass.simpleName}")
        }
    }

    fun close() {
        if (!open) return
        open = false
        manager.removeView(view) // Not at once: this may be its own tap or frame.
    }

    /** Taps anywhere else belong to the app below. */
    fun touchable(area: Rect) {
        if (area == hit) return
        hit = Rect(area)
        tell()
    }

    private fun tell() {
        view.rootSurfaceControl?.setTouchableRegion(hit?.let(::Region) ?: Region())
    }

    /** How wide it is, in pixels. */
    fun room() = place(0).width

    companion object {
        /** The middle of the pill, as a part of the height of the screen. */
        const val DOWN = 0.4f
        /** Between the capsule and the keyboard, in dp: enough for a message of one line and what is around it. */
        const val ABOVE = 80

        /** Of the capsule, from the top of the [screen]. [free] is what the camera takes there. */
        fun middle(screen: Int, keyboard: Int?, free: Int, tall: Int, above: Int) =
            if (keyboard == null) (screen * DOWN).toInt() else maxOf(keyboard - above - tall / 2, free + tall / 2)
    }
}
