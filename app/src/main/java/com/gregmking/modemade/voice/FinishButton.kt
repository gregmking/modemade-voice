package com.gregmking.modemade.voice

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button

/** The check. Its end stays where it is, and from there it can grow until there is room for a word. */
@SuppressLint("ViewConstructor")
internal class FinishButton(context: Context, private val capsule: CapsuleStyle) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = context.resources.getFont(capsule.font)
        fontVariationSettings = "'wght' 720"
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 17f, resources.displayMetrics)
    }
    private val icon = checkNotNull(context.getDrawable(R.drawable.ic_check)).mutate()
    private val word = context.getString(R.string.done)
    private val wide = letters.measureText(word)
    private var plate = 0
    private var ink = 0

    /** As wide as it can get, in pixels, which is how much room it takes. */
    val full = maxOf(capsule.finishWidth, capsule.doneWidth ?: 0).times(density).toInt()
        .let { if (capsule.doneWidth == null) it else maxOf(it, (wide + 78 * density).toInt()) }

    /** How much wider it is than at first, in pixels. */
    var grown = 0f
        set(value) {
            if (value != field) invalidate()
            field = value
        }
    private val start get() = width - capsule.finishWidth * density - grown

    fun paint(color: Int, onColor: Int) {
        plate = color
        ink = onColor
        icon.setTint(onColor)
        invalidate()
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = accessibilityClassName
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    /** What isn't there yet can't be tapped. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent) =
        if (event.actionMasked == MotionEvent.ACTION_DOWN && event.x < start) false else super.onTouchEvent(event)

    override fun onDraw(canvas: Canvas) {
        val most = (full - capsule.finishWidth * density).coerceAtLeast(1f)
        val part = (grown / most).coerceIn(0f, 1f)
        val end = width.toFloat()
        val high = height.toFloat()
        val inset = capsule.finishInset * density
        val radius = minOf(high / 2 - inset, (capsule.finishRadius + (32 - capsule.finishRadius) * part) * density)
        paint.color = plate
        canvas.drawRoundRect(start + inset, inset, end - inset, high - inset, radius, radius, paint)
        // The word comes last, and only where there is room for all of it.
        val seen = ((part - 0.6f) / 0.4f).coerceIn(0f, 1f)
        val size = (capsule.finishSign + 4 * part) * density
        val left = (start + end - size - part * (6 * density + wide)) / 2
        icon.setBounds(left.toInt(), ((high - size) / 2).toInt(), (left + size).toInt(), ((high + size) / 2).toInt())
        icon.draw(canvas)
        if (seen > 0) {
            letters.color = ink
            letters.alpha = (255 * seen).toInt()
            canvas.drawText(word, left + size + 6 * density, high / 2 - (letters.ascent() + letters.descent()) / 2, letters)
        }
        if (isPressed) {
            paint.color = ink
            paint.alpha = 0x29
            canvas.drawRoundRect(start + inset, inset, end - inset, high - inset, radius, radius, paint)
        }
    }
}
