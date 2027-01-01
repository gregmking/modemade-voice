package com.gregmking.modemade.voice

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

/** The light around a capsule that listens, for a skin that has one: a soft one behind it, and a fine line along its edge. */
internal class CapsuleGlow(context: Context, style: CapsuleStyle) {
    private val density = context.resources.displayMetrics.density
    private val colors = style.glow.map(context::getColor).toIntArray()
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(BLUR * density, BlurMaskFilter.Blur.NORMAL) }
    private val fine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeWidth = LINE * density
    }
    private val area = RectF()
    /** Between which its colors were last spread. */
    private var from = 0f
    private var to = 0f

    private fun spread(capsule: RectF) {
        if (soft.shader != null && from == capsule.left && to == capsule.right) return
        from = capsule.left
        to = capsule.right
        LinearGradient(from, 0f, to, 0f, colors, null, Shader.TileMode.CLAMP).let {
            soft.shader = it
            fine.shader = it
        }
    }

    fun around(canvas: Canvas, capsule: RectF, radius: Float, strength: Float) {
        if (strength <= 0) return
        spread(capsule)
        val out = OUT * density
        area.set(capsule)
        area.inset(-out, -out)
        soft.alpha = (255 * SOFT * strength).toInt()
        canvas.drawRoundRect(area, radius + out, radius + out, soft)
    }

    fun edge(canvas: Canvas, capsule: RectF, radius: Float, strength: Float) {
        if (strength <= 0) return
        val half = fine.strokeWidth / 2
        area.set(capsule)
        area.inset(half, half)
        fine.alpha = (255 * strength).toInt()
        canvas.drawRoundRect(area, radius - half, radius - half, fine)
    }

    private companion object {
        const val OUT = 7
        const val BLUR = 21f
        const val LINE = 2f
        const val SOFT = 0.6f
    }
}
