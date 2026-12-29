package com.gregmking.modemade.voice

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.text.LineBreaker
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import kotlin.math.ceil

/** What is heard while talking: the last few lines, the newest at the bottom. It is only shown, and never kept or read out. */
@SuppressLint("ViewConstructor")
internal class LiveText(context: Context, style: CapsuleStyle) : View(context) {
    private val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        typeface = context.resources.getFont(style.font)
        fontVariationSettings = "'wght' ${style.liveWeight}"
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, style.liveSize, resources.displayMetrics)
    }
    private var layout: StaticLayout? = null
    private var room = 0

    /** Of one line, in pixels. */
    val line = ceil(paint.textSize * 1.38f).toInt()
    var text = ""
        private set
    val lines get() = layout?.lineCount ?: 0
    var color
        get() = paint.color
        set(value) {
            if (paint.color != value) invalidate()
            paint.color = value
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Breaks the [words] into lines of this [width]. */
    fun set(words: String, width: Int) {
        if (words == text && width == room) return
        text = words
        room = width
        layout = if (words.isEmpty() || width <= 0) null else {
            val own = paint.fontMetricsInt.run { descent - ascent }
            StaticLayout.Builder.obtain(words, 0, words.length, paint, width).setIncludePad(false)
                .setLineSpacing((line - own).toFloat(), 1f).setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE).build()
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val layout = layout ?: return
        val whole = height / line
        val first = (layout.lineCount - whole).coerceAtLeast(0)
        val used = (layout.lineCount - first) * line
        canvas.save()
        canvas.clipRect(0, height - used, width, height)
        canvas.translate(0f, (height - used - layout.getLineTop(first)).toFloat())
        layout.draw(canvas)
        canvas.restore()
    }
}
