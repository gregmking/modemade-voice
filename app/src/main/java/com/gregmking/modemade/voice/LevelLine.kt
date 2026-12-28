package com.gregmking.modemade.voice

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.sin

/**
 * Follows the voice with a row of bars, newest at the right. A plain stand-in shared by both skins, until each gets its
 * own: a wavy line on Pixel, a dot grid on Nothing.
 */
class LevelLine(context: Context) : View(context) {
    var lineColor = 0
        set(value) {
            if (value != field) invalidate()
            field = value
        }
    /** For the newest bar. */
    var penColor = 0
        set(value) {
            if (value != field) invalidate()
            field = value
        }

    private enum class Stage { Waiting, Listening, Settling }

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = 3 * density }
    private var stage = Stage.Waiting
    /** The latest sizes, ten a second, oldest first. */
    private val sizes = FloatArray(BARS)
    private var latest = 0f
    private var loudest = SOFT_SPEECH
    private var settlingSince = 0L

    /** Nothing is being recorded yet. */
    fun clear() {
        stage = Stage.Waiting
        sizes.fill(0f)
        latest = 0f
        loudest = SOFT_SPEECH
        invalidate()
    }

    fun write() {
        stage = Stage.Listening
        invalidate()
    }

    /** The bars become a row of dots, along which a light runs until the text is there. */
    fun settle() {
        if (stage == Stage.Settling) return
        stage = Stage.Settling
        settlingSince = SystemClock.uptimeMillis()
        invalidate()
    }

    /** Call for every tenth of a second recorded. */
    fun level(value: Float) {
        // Microphones and voices differ, so what counts is how this compares to the rest. A single bang is soon forgotten.
        loudest = maxOf(loudest * 0.995f, value, SOFT_SPEECH)
        val size = ((value / loudest - 0.12f) / 0.5f).coerceIn(0f, 1f)
        latest += (size - latest) * if (size > latest) 0.7f else 0.4f
        sizes.copyInto(sizes, 0, 1)
        sizes[BARS - 1] = latest
        if (stage == Stage.Listening) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val seconds = (SystemClock.uptimeMillis() - settlingSince) / 1000f
        val moves = ValueAnimator.areAnimatorsEnabled()
        val height = if (stage == Stage.Settling) 1 - (seconds / 0.3f).coerceAtMost(1f) else 1f
        val step = width / (BARS + 1f)
        for (i in 0 until BARS) {
            val x = step * (i + 1)
            val reach = sizes[i] * (if (moves || stage != Stage.Settling) height else 0f) * 11 * density
            paint.color = if (i == BARS - 1 && stage == Stage.Listening) penColor else lineColor
            paint.alpha = when {
                stage == Stage.Waiting -> 0x66
                stage == Stage.Settling && moves -> {
                    val light = (BARS - 1) * (0.5f + 0.5f * sin(seconds * 4))
                    (255 * (1 - 0.6f * (abs(i - light) / 3).coerceAtMost(1f))).toInt()
                }
                else -> 255
            }
            canvas.drawLine(x, this.height / 2f - reach, x, this.height / 2f + reach + 0.01f, paint)
        }
        if (stage == Stage.Settling && moves) postInvalidateOnAnimation()
    }

    private companion object {
        const val BARS = 13
        const val SOFT_SPEECH = 0.02f
    }
}
