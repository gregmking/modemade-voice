package com.gregmking.modemade.voice

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Smart or word for word, above the keyboard's button. A tap anywhere else only closes it. It never takes the cursor. */
internal class ModeMenu(private val context: Context, private val choose: (exact: Boolean) -> Unit) {
    private val style = SelectedCapsule
    private val density = context.resources.displayMetrics.density
    private fun Int.dp() = (this * density).toInt()
    private val manager = context.getSystemService(WindowManager::class.java)
    private var shown: View? = null
    val open get() = shown != null

    /** [button] is where the keyboard's button is on the screen. */
    fun show(button: Rect, exact: Boolean) {
        close()
        val screen = manager.maximumWindowMetrics.bounds
        val view = build(button, screen.width(), screen.height(), exact)
        try {
            manager.addView(view, WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT,
            ).apply {
                title = "Modemade Voice"
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                windowAnimations = 0
            })
            shown = view
        } catch (e: RuntimeException) {
            Log.w("ModemadeVoice", "No menu: ${e.javaClass.simpleName}")
        }
    }

    fun close() {
        val view = shown ?: return
        shown = null
        manager.removeView(view) // Not at once: this may be its own tap.
    }

    /** All of the screen, with the menu on it. */
    @SuppressLint("RtlHardcoded")
    internal fun build(button: Rect, width: Int, height: Int, exact: Boolean) = FrameLayout(context).apply {
        contentDescription = context.getString(R.string.close)
        setOnClickListener { close() }
        val card = ScrollView(context).apply {
            accessibilityPaneTitle = context.getString(R.string.style_title)
            background = GradientDrawable().apply {
                cornerRadius = style.menuRadius * density
                setColor(context.getColor(R.color.menu))
                setStroke(1.dp(), context.getColor(R.color.overlay_edge))
            }
            elevation = 8 * density
            clipToOutline = true
            isClickable = true // Beside its choices, a tap does nothing.
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(PAD.dp(), PAD.dp(), PAD.dp(), PAD.dp())
                addView(row(R.string.style_smart, R.string.style_smart_short, !exact) { pick(false) })
                addView(row(R.string.style_exact, R.string.style_exact_short, exact) { pick(true) })
            })
        }
        val wide = minOf(WIDTH.dp(), width - 2 * EDGE.dp())
        addView(card, FrameLayout.LayoutParams(wide, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.LEFT or Gravity.BOTTOM).apply {
            leftMargin = (button.right - wide).coerceIn(EDGE.dp(), maxOf(EDGE.dp(), width - wide - EDGE.dp()))
            bottomMargin = height - button.top + GAP.dp()
            topMargin = TOP.dp()
        })
        if (ValueAnimator.areAnimatorsEnabled()) card.run {
            alpha = 0f
            translationY = 8 * density
            animate().alpha(1f).translationY(0f).setDuration(120).start()
        }
    }

    private fun View.pick(exact: Boolean) {
        performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        choose(exact)
        close()
    }

    private fun row(name: Int, about: Int, chosen: Boolean, onPick: View.() -> Unit) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = ROW.dp()
        setPadding(12.dp(), 8.dp(), 12.dp(), 8.dp())
        isSelected = chosen
        foreground = RippleDrawable(ColorStateList.valueOf(PRESSED), null, GradientDrawable().apply {
            cornerRadius = (style.menuRadius - PAD) * density
            setColor(Color.WHITE)
        })
        setOnClickListener { onPick() }
        val mark = ImageView(context).apply {
            setImageDrawable(context.getDrawable(R.drawable.ic_check))
            imageTintList = ColorStateList.valueOf(context.getColor(R.color.menu_check))
            visibility = if (chosen) View.VISIBLE else View.INVISIBLE
        }
        val names = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(name, 16f, style.weight, if (chosen && !style.checkFirst) R.color.menu_check else R.color.on_menu))
            addView(text(about, 14f, 400, R.color.on_menu_dim))
        }
        val (first, second) = if (style.checkFirst) 10 to 0 else SIDE to 10
        if (style.checkFirst) addView(mark, LinearLayout.LayoutParams(24.dp(), 24.dp()))
        addView(names, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = first.dp(); marginEnd = second.dp() })
        if (!style.checkFirst) addView(mark, LinearLayout.LayoutParams(22.dp(), 22.dp()).apply { marginEnd = SIDE.dp() })
    }

    private fun text(words: Int, size: Float, weight: Int, color: Int) = TextView(context).apply {
        setText(words)
        typeface = context.resources.getFont(style.font)
        fontVariationSettings = "'wght' $weight"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(context.getColor(color))
    }

    private companion object {
        const val WIDTH = 270
        const val ROW = 60
        const val PAD = 6
        const val EDGE = 12 // free beside it
        const val GAP = 8 // above the button
        const val TOP = 32
        const val SIDE = 4 // more beside the words, where the check is after them
    }
}
