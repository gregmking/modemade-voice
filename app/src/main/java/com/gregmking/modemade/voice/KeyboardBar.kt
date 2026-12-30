package com.gregmking.modemade.voice

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Region
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageButton

/** The button in the row below the keys. It starts and finishes, and keeps its size and place. All else is up to the [Pill]. */
class KeyboardBar(private val service: AccessibilityService, private val context: Context = service) {
    var onMain: () -> Unit = {}
    /** Held while there is nothing to finish. */
    var onHold: () -> Unit = {}

    enum class Mode(internal val description: Int) {
        Ready(R.string.dictate),
        Starting(R.string.starting),
        Listening(R.string.stop),
        Working(R.string.finishing),
        Failed(R.string.retry),
    }

    private val density = context.resources.displayMetrics.density
    private fun Int.dp() = (this * density).toInt()

    /** When it was last tapped to dictate, and when a finger last came down on it, until it is known what for. */
    private var startedAt = 0L
    private var touchedAt: Long? = null

    private val shape = GradientDrawable()
    private val mask = GradientDrawable().apply { setColor(Color.WHITE) }
    /** Of its corners, in pixels. Half its height makes the ends round. */
    private var radius = 0f
        set(value) {
            field = value
            shape.cornerRadius = value
            mask.cornerRadius = value
        }
    private var turning: ValueAnimator? = null

    internal val button = object : ImageButton(context) {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> touchedAt = event.downTime
                MotionEvent.ACTION_CANCEL -> touchedAt = null
            }
            return super.dispatchTouchEvent(event)
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            if (isLongClickable) info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, context.getString(R.string.change_mode)))
        }
    }.apply {
        background = InsetDrawable(shape, INSET.dp())
        foreground = RippleDrawable(ColorStateList.valueOf(PRESSED), null, InsetDrawable(mask, INSET.dp()))
        setOnClickListener { if (!tooSoon()) onMain() } // also how TalkBack presses it
        setOnLongClickListener {
            if (mode != Mode.Ready) return@setOnLongClickListener false
            touchedAt = null
            onHold()
            true
        }
    }
    internal val strip = Strip(context).apply { addView(button, ViewGroup.LayoutParams(WIDTH.dp(), HEIGHT.dp())) }
    private var surface: KeyboardSurface? = null
    private var hit: Rect? = null
    var visible = false
        private set

    var mode = Mode.Ready
        set(value) {
            if (value == field) return
            if (value == Mode.Starting) startedAt = SystemClock.uptimeMillis()
            field = value
            draw()
        }

    init {
        // Every new window has to be told anew.
        strip.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = touch()
            override fun onViewDetachedFromWindow(view: View) = Unit
        })
        draw()
    }

    internal fun show(windowId: Int, area: Rect) {
        arrange(area.width(), area.height())
        val layer = surface ?: KeyboardSurface(service, context, strip).also { surface = it }
        layer.show(windowId, area)
        if (!visible) {
            hit = null // A hidden surface takes no taps, and has to be told anew.
            button.invalidate() // Its dots stood still.
        }
        visible = true
        touch()
    }

    fun hide() {
        if (!visible) return
        visible = false
        strip.cancelPendingInputEvents()
        touchedAt = null
        surface?.hide()
    }

    fun release() {
        visible = false
        turning?.cancel()
        surface?.release()
        surface = null
    }

    fun haptic(kind: Int) {
        strip.performHapticFeedback(kind)
    }

    /** To fill this much of the row, and stay clear of the keys above it. */
    internal fun arrange(width: Int, row: Int) {
        val high = (row - 2 * RIM.dp()).coerceIn(LEAST.dp(), HEIGHT.dp())
        val now = button.layoutParams
        if (now.width != width || now.height != high) button.layoutParams = now.apply { this.width = width; height = high }
    }

    private fun draw() {
        val recording = mode == Mode.Starting || mode == Mode.Listening
        button.setImageDrawable(if (mode == Mode.Working) Dots(context, SelectedCapsule.dots) { visible } else context.getDrawable(when {
            recording -> R.drawable.ic_check
            mode == Mode.Failed -> R.drawable.ic_retry
            else -> R.drawable.ic_mark
        }))
        shape.setColor(context.getColor(if (recording) R.color.key_recording else R.color.key_ready))
        shape.setStroke(1.dp(), if (recording) Color.TRANSPARENT else context.getColor(R.color.overlay_edge))
        turn((if (recording) SelectedCapsule.recordingRadius else ROUND) * density)
        button.imageTintList = ColorStateList.valueOf(context.getColor(if (recording) R.color.on_key_recording else R.color.on_key_ready))
        button.contentDescription = context.getString(mode.description)
        button.isLongClickable = mode == Mode.Ready
        button.isEnabled = mode != Mode.Starting && mode != Mode.Working
    }

    /** The second tap of a double one isn't meant to finish. It counts when the finger came down, as it may be slow to leave. */
    private fun tooSoon(): Boolean {
        val at = touchedAt ?: SystemClock.uptimeMillis()
        touchedAt = null
        return mode == Mode.Listening && at - startedAt < 400
    }

    private fun touch() {
        if (!visible) return
        val root = strip.rootSurfaceControl ?: return
        val now = Rect(0, 0, button.layoutParams.width, button.layoutParams.height + 2 * RIM.dp())
        if (now == hit) return
        root.setTouchableRegion(Region(now))
        hit = now
    }

    /** Its corners change while it can be seen, as the shapes of buttons do on Pixel. */
    private fun turn(to: Float) {
        turning?.cancel()
        if (!visible || radius == to || !ValueAnimator.areAnimatorsEnabled()) {
            radius = to
            return
        }
        turning = ValueAnimator.ofFloat(radius, to).apply {
            duration = 200
            addUpdateListener { radius = it.animatedValue as Float }
            start()
        }
    }

    internal companion object {
        const val WIDTH = 56
        private const val HEIGHT = 44
        /** Of what can be seen, 52 by 40. All 56 by 44 can be tapped. */
        private const val ROUND = 20
        private const val INSET = 2
        private const val RIM = 2 // left free above and below it
        private const val LEAST = 28 // to be tapped at all
    }
}
