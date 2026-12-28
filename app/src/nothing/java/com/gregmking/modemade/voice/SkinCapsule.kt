package com.gregmking.modemade.voice

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.math.abs

internal val SelectedCapsule = CapsuleStyle(
    font = com.gregmking.modemade.design.nothing.R.font.geist_sans, weight = 500, textSize = 15f,
    clockFont = com.gregmking.modemade.design.nothing.R.font.geist_mono,
    cancelInside = false, aboveKeyboard = false, gap = 12, rim = 18, finishRadius = 22, recordingRadius = 20,
    meterWidth = 84, shortMeterWidth = 49, meter = ::DotGrid, lead = ::RecordingDot,
)

/** Rows of dots that light up with the voice, newest at the right. While working, a band of light sweeps across. */
internal class DotGrid(context: Context) : Meter(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    /** How many dots of each column are lit, oldest first. */
    private val lit = IntArray(LONGEST)
    private var odd = false

    override fun clear() {
        lit.fill(1)
        odd = false
        super.clear()
    }

    override fun heard() {
        // Five columns a second. Any faster, and it flickers.
        odd = !odd
        if (odd) lit.copyInto(lit, 0, 1)
        val now = if (size < 0.25f) 1 else if (size < 0.7f) 3 else 5
        lit[LONGEST - 1] = if (odd) now else maxOf(now, lit[LONGEST - 1])
    }

    override fun onDraw(canvas: Canvas) {
        val pitch = 7 * density
        val columns = (width / pitch + 0.1f).toInt().coerceAtMost(LONGEST)
        val dim = context.getColor(R.color.capsule_dim)
        val band = if (moves) (seconds / 0.09f).toInt() % (columns + BAND) - BAND + 1 else (columns - BAND) / 2
        for (column in 0 until columns) for (row in 0 until ROWS) {
            val off = abs(row - ROWS / 2)
            val on = when (stage) {
                Stage.Waiting -> false
                Stage.Listening -> off <= (lit[LONGEST - columns + column] - 1) / 2
                Stage.Working -> column - off * 0.5f - band in 0f..(BAND - 0.5f)
            }
            paint.color = if (on) color else dim
            canvas.drawCircle((column + 0.5f) * pitch, height / 2f + (row - ROWS / 2) * pitch, 2.1f * density, paint)
        }
        if (moves && stage == Stage.Working) postInvalidateOnAnimation()
    }

    private companion object {
        const val LONGEST = 12
        const val ROWS = 5
        const val BAND = 4
    }
}

internal class RecordingDot(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        paint.color = context.getColor(R.color.capsule_record)
        canvas.drawCircle(width / 2f, height / 2f, 5 * resources.displayMetrics.density, paint)
    }
}
