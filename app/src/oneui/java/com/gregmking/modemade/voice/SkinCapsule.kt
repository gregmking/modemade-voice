package com.gregmking.modemade.voice

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import com.gregmking.modemade.design.oneui.R as Design
import kotlin.math.PI
import kotlin.math.cos

internal val SelectedCapsule = CapsuleStyle(
    font = Design.font.figtree, weight = 600, textSize = 16f, clockFont = Design.font.figtree,
    cancelInside = true, gap = 8, rim = 20, radius = 30, talkHeight = 62, talkWidth = 372, talkShare = 0.93f,
    finishWidth = 48, finishHeight = 48, finishRadius = 24, finishInset = 3, finishSign = 22, doneWidth = null, liveSize = 17f, liveWeight = 600, recordingRadius = 20, menuRadius = 26,
    meterWidth = 46, shortMeterWidth = 33, meter = ::VoiceBars, lead = null,
    // A soft wave goes through them.
    dots = { seconds, dot -> (1 + cos(2 * PI.toFloat() * (seconds % 1.2f / 1.2f - dot / 6f))) / 2 },
    inWords = true, edge = 14, centered = true, down = 0.52f, glow = listOf(R.color.glow_start, R.color.glow_middle, R.color.glow_end), checkFirst = false,
)

/** A few bars, as tall as it is loud. While working, a swell goes through them. */
internal class VoiceBars(context: Context) : Meter(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    /** How tall they are drawn. It follows the voice more smoothly than ten steps a second. */
    private var tall = 0f
    private var drawnAt = 0L

    override fun clear() {
        tall = 0f
        super.clear()
    }

    override fun onDraw(canvas: Canvas) {
        paint.color = context.getColor(R.color.voice) // The phone can turn dark in between.
        val now = SystemClock.uptimeMillis()
        val passed = (now - drawnAt).coerceIn(0, 50) / 1000f
        drawnAt = now
        val goal = if (stage == Stage.Listening) LEAST + (1 - LEAST) * size else 0f
        tall = if (moves) tall + (goal - tall) * (passed * 12).coerceAtMost(1f) else goal
        val wide = WIDE * density
        val step = STEP * density
        val count = ((width - wide) / step + 1.01f).toInt().coerceIn(1, BARS.size)
        val start = (width - (count - 1) * step - wide) / 2
        for (i in 0 until count) {
            val part = if (stage == Stage.Working) swell(i) else tall * BARS[i]
            val high = wide + (HIGHEST * density - wide) * part
            val left = start + i * step
            canvas.drawRoundRect(left, (height - high) / 2, left + wide, (height + high) / 2, wide / 2, wide / 2, paint)
        }
        if (moves && (stage == Stage.Working || stage == Stage.Listening && kotlin.math.abs(goal - tall) > 0.01f)) postInvalidateOnAnimation()
    }

    private fun swell(bar: Int) = if (moves) 0.6f * (1 + cos(2 * PI.toFloat() * (seconds % PERIOD / PERIOD - bar / 7f))) / 2 else 0.3f

    private companion object {
        val BARS = floatArrayOf(0.42f, 0.83f, 0.58f, 1f, 0.5f, 0.75f, 0.38f)
        const val WIDE = 3.5f
        const val STEP = 6.5f
        const val HIGHEST = 26f
        const val LEAST = 0.15f
        const val PERIOD = 1.2f // seconds
    }
}
