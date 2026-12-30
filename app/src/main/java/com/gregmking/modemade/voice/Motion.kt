package com.gregmking.modemade.voice

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Goes to its target like a spring that doesn't bounce. The target may change on the way: it goes on from where it is. */
class Spring(private val near: Float = 0.5f) {
    var value = 0f
        private set
    var target = 0f
    private var speed = 0f

    val moving get() = value != target || speed != 0f

    fun jump(to: Float = target) {
        value = to
        target = to
        speed = 0f
    }

    /** With a higher [pace], it is there sooner: at 27 in about a quarter of a second. */
    fun step(seconds: Float, pace: Float) {
        val away = value - target
        val pull = speed + pace * away
        val left = exp(-pace * seconds)
        value = target + (away + pull * seconds) * left
        speed = (speed - pace * pull * seconds) * left
        if (abs(value - target) < near && abs(speed) < near * pace) jump()
    }
}

/** What leaves is gone soon. What comes waits for that, so the two are hardly seen together. */
class Fade(private val exitSeconds: Float = 0.06f) {
    var value = 0f
        private set
    private var wait = 0f
    var shown = false
        set(shown) {
            if (shown && !field && value == 0f) wait = 0.06f
            field = shown
        }

    val moving get() = value != if (shown) 1f else 0f

    fun jump() {
        value = if (shown) 1f else 0f
    }

    fun step(seconds: Float) {
        if (shown) {
            val rest = seconds - wait
            wait = max(0f, -rest)
            if (rest > 0) value = min(1f, value + rest / 0.14f)
        } else {
            value = max(0f, value - seconds / exitSeconds)
        }
    }
}

/** Something on the pill. It appears where it belongs, moves if it was there already, and leaves from where it was. */
class Part<out V : View>(val view: V, private val pressable: Boolean = false, private val spoken: Boolean = true) {
    private val x = Spring()
    private val fade = Fade()
    val moving get() = x.moving || fade.moving
    val seen get() = fade.value > 0

    var shown
        get() = fade.shown
        set(shown) {
            fade.shown = shown
            if (shown) view.visibility = View.VISIBLE
            // What is on its way out can't be pressed or read out.
            if (pressable) {
                view.isClickable = shown
                if (!shown) {
                    // The finger may still be on it, and nobody will tell when that leaves.
                    view.cancelPendingInputEvents()
                    view.isPressed = false
                }
            }
            if (spoken) view.importantForAccessibility =
                if (shown) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }

    /** What wasn't there yet comes in from [away]. */
    fun at(place: Int, away: Float = 0f) {
        if (!seen) x.jump(place + away)
        x.target = place.toFloat()
    }

    /** On its way out, it goes along with what is beside it. */
    fun follow(distance: Float) {
        if (seen && !shown) x.target += distance
    }

    fun step(seconds: Float, pace: Float) {
        x.step(seconds, pace)
        fade.step(seconds)
        draw()
    }

    fun jump() {
        x.jump()
        fade.jump()
        draw()
        if (!shown) view.visibility = View.GONE
    }

    private fun draw() {
        view.translationX = x.value
        view.alpha = fade.value
    }
}

/**
 * Three dots, for as long as there is something to wait for. [swell] moves them the way its skin does, from the seconds
 * so far and the dot, 0 to 2: from 0, at rest, to 1. They stand still where animations are off, and while not [seen].
 */
internal class Dots(context: Context, private val swell: (Float, Int) -> Float, private val seen: () -> Boolean) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE } // tinted by its button
    private var opacity = 255
    private val since = SystemClock.uptimeMillis()

    override fun draw(canvas: Canvas) {
        val moves = ValueAnimator.areAnimatorsEnabled()
        val seconds = (SystemClock.uptimeMillis() - since) / 1000f
        for (i in 0..2) {
            val now = if (moves) swell(seconds, i) else 1f
            paint.alpha = (opacity * (0.4f + 0.6f * now)).roundToInt()
            canvas.drawCircle(bounds.exactCenterX() + (i - 1) * 8 * density, bounds.exactCenterY(), (1.5f + now) * density, paint)
        }
        if (moves && seen()) invalidateSelf()
    }

    override fun getIntrinsicWidth() = (24 * density).toInt()
    override fun getIntrinsicHeight() = intrinsicWidth

    override fun setTintList(tint: ColorStateList?) {
        paint.color = tint?.defaultColor ?: android.graphics.Color.WHITE
        invalidateSelf()
    }

    override fun setAlpha(alpha: Int) {
        opacity = alpha
        invalidateSelf()
    }

    override fun setColorFilter(filter: ColorFilter?) {
        paint.colorFilter = filter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
