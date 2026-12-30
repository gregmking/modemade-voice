package com.gregmking.modemade.voice

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val SelectedCapsule = CapsuleStyle(
    font = com.gregmking.modemade.design.material.R.font.google_sans_flex, weight = 600, textSize = 16f, clockFont = null,
    cancelInside = true, gap = 8, rim = 20, radius = 32, talkHeight = 64, talkWidth = 320, talkShare = 0.7f,
    finishWidth = 56, finishHeight = 48, finishRadius = 18, doneWidth = 120, liveSize = 17f, liveWeight = 570, recordingRadius = 13, menuRadius = 24,
    meterWidth = 96, shortMeterWidth = 40, meter = ::WaveLine, lead = null,
    // A soft wave goes through them.
    dots = { seconds, dot -> (1 + cos(2 * PI.toFloat() * (seconds % 1.2f / 1.2f - dot / 6f))) / 2 },
)

/** A wavy line that grows with the voice, and ripples on through a pause: the microphone is still on. While working, a light runs along it. */
internal class WaveLine(context: Context) : Meter(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = STROKE * density
    }
    private val path = Path()
    /** How high it is drawn. It follows the voice more smoothly than ten steps a second. */
    private var height = 0f
    private var drawnAt = 0L
    /** How many waves have gone by, without the whole ones. Counted a frame at a time: a Float can't hold the time since the phone was started finely enough. */
    private var phase = 0f
    /** Where the swell along the line is, in half turns. */
    private var swell = 0f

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
        val start = STROKE / 2 * density + density
        val end = width - covered - start
        if (end <= start) return
        paint.color = color
        if (height > 0.02f) {
            if (moves) {
                phase = (phase + passed / PERIOD) % 1f
                swell = (swell + passed / SWELL_PERIOD) % 1f
            }
            val turn = PI.toFloat()
            path.rewind()
            var x = start
            while (true) {
                val at = x / density
                // It is never the same twice along its length, the way speech isn't, and calms down at both ends.
                val bend = sin(at / 47 + swell * turn)
                val shape = 0.45f + 0.55f * bend * bend
                val edge = minOf(1f, (x - start) / (10 * density), (end - x) / (10 * density))
                val y = middle + sin((at / LENGTH - phase) * 2 * turn) * HIGHEST * density * height * shape * edge
                if (path.isEmpty) path.moveTo(x, y) else path.lineTo(x, y)
                if (x >= end) break
                x = minOf(x + STEP, end)
            }
            canvas.drawPath(path, paint)
        } else {
            paint.alpha = if (stage == Stage.Working) 0x47 else 0xFF
            canvas.drawLine(start, middle, end, middle, paint)
            if (stage == Stage.Working) {
                paint.alpha = 0xFF
                val long = 38 * density
                val part = if (moves) (seconds % 1.2f) / 1.2f else 0.5f
                val from = -long + (width + long) * part * part * (3 - 2 * part)
                val seen = maxOf(start, from)
                val until = minOf(end, from + long)
                if (until > seen) canvas.drawLine(seen, middle, until, middle, paint)
            }
        }
        if (moves && stage != Stage.Waiting) postInvalidateOnAnimation()
    }

    private companion object {
        const val LEAST = 0.2f
        const val HIGHEST = 11f
        const val STROKE = 6f
        const val LENGTH = 26f
        const val STEP = 2f // pixels
        const val PERIOD = 1.2f // seconds a wave, as in the rest of the Pixel look
        const val SWELL_PERIOD = 2.8f
    }
}
