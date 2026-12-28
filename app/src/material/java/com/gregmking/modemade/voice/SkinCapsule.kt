package com.gregmking.modemade.voice

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock

internal val SelectedCapsule = CapsuleStyle(
    font = com.gregmking.modemade.design.material.R.font.google_sans_flex, weight = 600, textSize = 16f, clockFont = null,
    cancelInside = true, aboveKeyboard = true, gap = 10, rim = 20, finishRadius = 16, recordingRadius = 13,
    meterWidth = 96, shortMeterWidth = 72, meter = ::WaveLine, lead = null,
)

/** A wavy line that grows with the voice. While working it lies flat, and a light runs along it. */
internal class WaveLine(context: Context) : Meter(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 4 * density
    }
    private val path = Path()
    /** How high it is drawn. It follows the voice more smoothly than ten steps a second. */
    private var height = 0f
    private var drawnAt = 0L

    override fun clear() {
        height = 0f
        super.clear()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val passed = (now - drawnAt).coerceIn(0, 50) / 1000f
        drawnAt = now
        val goal = if (stage == Stage.Listening) LEAST + (1 - LEAST) * size else 0f
        height = if (moves) height + (goal - height) * (passed * 12).coerceAtMost(1f) else goal
        val middle = getHeight() / 2f
        val end = 2 * density
        paint.color = color
        if (stage == Stage.Listening || height > 0.02f) {
            val half = 12 * density
            val reach = 2 * HIGHEST * density * height // the curve goes half as far as its handles
            var x = if (moves) -(now % ROUND) / ROUND.toFloat() * 4 * half else 0f
            var up = -1
            path.rewind()
            path.moveTo(x, middle)
            while (x < width + half) {
                path.rQuadTo(half / 2, up * reach, half, 0f)
                x += half
                up = -up
            }
            canvas.save()
            canvas.clipRect(0f, 0f, width.toFloat(), getHeight().toFloat())
            canvas.drawPath(path, paint)
            canvas.restore()
        } else {
            paint.alpha = if (stage == Stage.Working) 0x47 else 0xFF
            canvas.drawLine(end, middle, width - end, middle, paint)
            if (stage == Stage.Working) {
                paint.alpha = 0xFF
                val long = 38 * density
                val part = if (moves) (seconds % 1.2f) / 1.2f else 0.5f
                val from = -long + (width + long) * part * part * (3 - 2 * part)
                canvas.save()
                canvas.clipRect(0f, 0f, width.toFloat(), getHeight().toFloat())
                canvas.drawLine(from, middle, from + long, middle, paint)
                canvas.restore()
            }
        }
        if (moves && stage != Stage.Waiting) postInvalidateOnAnimation()
    }

    private companion object {
        const val LEAST = 0.2f
        const val HIGHEST = 7f
        const val ROUND = 1_100L
    }
}
