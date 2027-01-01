package com.gregmking.modemade.voice

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import androidx.core.view.isVisible

/**
 * The capsule: what is happening, and what can be done about it. It stays in one place, whether a keyboard is open or not, and
 * is gone when there is nothing to tell. How it looks comes from the skin's [CapsuleStyle].
 */
class Pill(
    private val service: AccessibilityService, private val context: Context = service,
    /** Not on a locked phone, or with the screen off. */
    private val allowed: () -> Boolean = { true },
) {
    var onFinish: () -> Unit = {}
    var onCancel: () -> Unit = {}

    /** A button with an icon and a word. */
    private enum class Choice(val icon: Int, val label: Int) {
        Copy(R.drawable.ic_copy, R.string.copy_short),
        Undo(R.drawable.ic_undo, R.string.undo),
        Retry(R.drawable.ic_retry, R.string.retry_short),
    }

    /** All there is to one state. */
    private class Face(
        val description: Int,
        val words: Words? = null,
        val meter: Boolean = false,
        /** The microphone is on, or about to be. */
        val recording: Boolean = false,
        val clock: Boolean = false,
        val cancel: (() -> Unit)? = null,
        /** The cross only puts it away. */
        val dismiss: Boolean = false,
        val finish: (() -> Unit)? = null,
        val choice: Choice? = null,
        val onChoice: () -> Unit = {},
        /** Null when tapping the capsule itself does nothing. */
        val onTap: (() -> Unit)? = null,
        val problem: Boolean = false,
    )

    private data class Words(val text: Int, val icon: Int? = null)

    private val style = SelectedCapsule
    private val density = context.resources.displayMetrics.density
    private fun Int.dp() = (this * density).toInt()
    private val shade = context.getColor(R.color.capsule_shadow)

    private val meter = style.meter(context)
    private val live = LiveText(context, style)
    private val messages = List(2) { TextView(context).styled() }
    /** Only measured, never shown. */
    private val exactly = TextView(context).styled().apply { setText(R.string.style_exact) }
    private val clock = TextView(context).styled().apply {
        if (style.clockFont == style.font) fontFeatureSettings = "tnum" // Or what is beside it would move with every second.
        else if (style.clockFont != null) typeface = context.resources.getFont(style.clockFont)
    }
    /** The capsule itself, as far as it can be read out and pressed. */
    internal val plate = View(context).apply { pressing(HEIGHT / 2) { it.onTap } }
    private val cancel = ImageButton(context).apply {
        background = null
        setImageDrawable(context.getDrawable(R.drawable.ic_close))
        pressing(ROUND / 2) { it.cancel }
    }
    private val finish = FinishButton(context, style).apply {
        contentDescription = context.getString(R.string.stop)
        pressing(null) { it.finish }
    }
    private val choice = Button(context).apply {
        styled()
        background = shape(ACTION / 2)
        stateListAnimator = null
        minWidth = 0
        minimumWidth = 0
        minHeight = 0
        minimumHeight = 0
        isAllCaps = false
        setPadding(16.dp(), 0, 20.dp(), 0)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        pressing(ACTION / 2) { it.onChoice }
    }

    private fun <T : TextView> T.styled() = apply {
        gravity = Gravity.CENTER_VERTICAL
        maxLines = 1
        includeFontPadding = false
        typeface = context.resources.getFont(style.font)
        fontVariationSettings = "'wght' ${style.weight}"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, style.textSize)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Taps count for what was there when the finger came down. */
    @SuppressLint("ClickableViewAccessibility")
    private fun View.pressing(radius: Int?, what: (Face) -> (() -> Unit)?) {
        var meant: Face? = null
        if (radius != null) foreground = RippleDrawable(ColorStateList.valueOf(PRESSED), null, shape(radius))
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> meant = face
                MotionEvent.ACTION_CANCEL -> meant = null
            }
            false
        }
        setOnClickListener {
            val before = meant
            meant = null
            val now = face ?: return@setOnClickListener
            if (before != null && before !== now) return@setOnClickListener
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            what(now)?.invoke()
        }
    }

    private val leading = style.lead?.invoke(context)?.apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
    private val lead = leading?.let { Part(it, spoken = false) }
    private val graph = Part<View>(meter, spoken = false)
    private val hearing = Part<View>(live, spoken = false)
    private val said = messages.map { Part<View>(it, spoken = false) }
    private val time = Part<View>(clock, spoken = false)
    private val cancelling = Part<View>(cancel, pressable = true)
    private val finishing = Part<View>(finish, pressable = true)
    private val choosing = Part<View>(choice, pressable = true)
    private val parts = listOfNotNull(hearing, lead, graph, time, cancelling, finishing, choosing) + said
    /** The two ends of the capsule. */
    private val left = Spring()
    private val right = Spring()
    private val blend = Spring(near = 0.01f)
    /** How far it reaches up for the words that are heard. */
    private val rise = Spring()
    /** How much higher the row is than a message, at its top and at its bottom. */
    private val swell = Spring()
    /** How much wider the check is than it was. */
    private val ahead = Spring()
    /** How strong the light around it is. */
    private val shine = Spring(near = 0.01f)
    private val springs = listOf(left, right, rise, swell, ahead, blend, shine)
    private val cover = Fade(exitSeconds = 0.14f)

    internal val view = Drawn().apply {
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        fun add(view: View, width: Int, height: Int) = addView(view, ViewGroup.LayoutParams(width, height))
        add(plate, HEIGHT.dp(), HEIGHT.dp()) // First, so that the buttons on it come before it.
        add(live, 0, 0)
        add(meter, style.meterWidth.dp(), METER.dp())
        leading?.let { add(it, LEAD.dp(), LEAD.dp()) }
        for (message in messages) add(message, wrap, HEIGHT.dp())
        add(clock, wrap, HEIGHT.dp())
        add(finish, finish.full, style.finishHeight.dp())
        add(choice, wrap, ACTION.dp())
        (if (style.cancelInside) CROSS else ROUND).dp().let { add(cancel, it, it) }
    }
    private val window = PillWindow(context, view, style)
    /** Free above and below it in its window, for what surrounds it. */
    private val around = if (style.glow.isEmpty()) SHADOW else GLOW
    /** The most there is of the window. The light goes on beside the capsule. */
    private val widest = if (style.glow.isEmpty()) WIDEST else WIDEST + 2 * GLOW

    private var face: Face? = null
    /** The buttons there are. */
    internal val buttons get() = listOfNotNull(
        "Cancel".takeIf { face?.cancel != null }, "Finish".takeIf { face?.finish != null }, face?.choice?.name,
    )
    /** The message that is shown, or was last. */
    private var front = 0
    private val shown = arrayOfNulls<Words>(2)
    /** Set before a take for which [words] may come, so that the window needn't change its size while they do. */
    var roomy = false
    private var heard = ""
    /** Tenths of a second recorded. */
    private var ticks = 0
    /** Where the capsule will be once it stops moving. */
    internal val whole = RectF()
    private var moving = false
    private var steppedAt = 0L
    private val frame = Runnable {
        val now = AnimationUtils.currentAnimationTimeMillis()
        val passed = now - steppedAt
        steppedAt = now
        step(passed)
    }
    /** For the tests, which have no windows: how wide the screen is. */
    internal var drawnOnly = 0
    private val canMove get() = (window.open || drawnOnly > 0) && ValueAnimator.areAnimatorsEnabled()
    private val still get() = springs.none { it.moving } && parts.none { it.moving } && !cover.moving
    /** The colors now, and those they change from and to. */
    private var look: PillColors? = null
    private var lookBefore: PillColors? = null
    private var lookAfter: PillColors? = null

    val attached get() = (window.open || drawnOnly > 0) && face != null
    val visible get() = attached && (view.isAttachedToWindow || drawnOnly > 0)

    fun idle() = set(null)

    /** This take is word for word, which it says beside the meter. */
    private var exact = false

    /** Not recording yet. While a button is [held], letting go of it is how to stop. [exact] is word for word. */
    fun starting(held: Boolean = false, exact: Boolean = false) {
        this.exact = exact
        meter.clear()
        ticks = 0
        heard = ""
        set(Face(R.string.starting, meter = true, recording = true, cancel = onCancel.takeUnless { held }))
    }

    fun startingSlowly(held: Boolean = false) =
        set(Face(R.string.starting, Words(R.string.starting), recording = true, cancel = onCancel.takeUnless { held }))

    /** [exact] is word for word. */
    fun listening(held: Boolean = false, exact: Boolean = false) {
        this.exact = exact
        meter.listen()
        set(when {
            held -> Face(R.string.stop, Words(R.string.let_go), meter = true, recording = true, onTap = onFinish)
            exact -> Face(R.string.listening, Words(R.string.style_exact), meter = true, recording = true, clock = style.inWords, cancel = onCancel, finish = onFinish)
            else -> Face(R.string.listening, Words(R.string.listening).takeIf { style.inWords }, meter = true, recording = true, clock = style.clockFont != null, cancel = onCancel, finish = onFinish)
        })
    }

    fun recordingNotice(label: Int, held: Boolean) {
        set(if (held) Face(label, Words(label), recording = true, onTap = onFinish) else Face(label, Words(label), recording = true, cancel = onCancel, finish = onFinish))
        if (held) plate.contentDescription = context.getString(label) + ". " + context.getString(R.string.stop)
    }

    fun working() {
        meter.work()
        set(Face(R.string.finishing, Words(R.string.finishing).takeIf { style.inWords }, meter = true, cancel = onCancel))
    }

    fun processing() = set(Face(R.string.finishing, Words(R.string.finishing), cancel = onCancel))

    fun copied(dismiss: () -> Unit) = set(Face(R.string.copied, Words(R.string.copied, R.drawable.ic_check), onTap = dismiss))

    fun canceled(undo: () -> Unit, dismiss: () -> Unit) =
        set(Face(R.string.canceled, Words(R.string.canceled), choice = Choice.Undo, onChoice = undo, onTap = dismiss))

    fun offerCopy(copy: () -> Unit, dismiss: () -> Unit) = set(Face(
        // Beside the cross, the button says enough.
        R.string.text_ready, Words(R.string.text_ready).takeUnless { style.cancelInside && !style.inWords },
        cancel = dismiss, dismiss = true, choice = Choice.Copy, onChoice = copy,
    ))

    /** It couldn't be sent. */
    fun failed(retry: () -> Unit, dismiss: () -> Unit, saved: Boolean = false) {
        val label = if (saved) R.string.saved_retry else R.string.not_sent
        set(Face(
            label, Words(label), cancel = dismiss.takeUnless { style.cancelInside && !style.inWords }, dismiss = true,
            choice = Choice.Retry, onChoice = retry, onTap = dismiss, problem = true,
        ))
    }

    /** There is nothing to be done about it here. The main screen says more. */
    fun problem(text: Int, dismiss: () -> Unit) = set(Face(text, Words(text), onTap = dismiss, problem = true))

    /** How loud a tenth of a second was, and when that was recorded. */
    fun level(value: Float, at: Long = SystemClock.uptimeMillis()) {
        meter.level(value, at)
        ticks++
        if (ticks % 10 == 0 && face?.clock == true) tell()
        if (forward() != ahead.target) {
            arrange()
            if (canMove && !still) move() else settle()
        }
    }

    /** Once the voice has been gone for a while, the check steps forward, if the meter can spare all that its word needs. */
    private fun forward(): Float {
        val listens = face?.meter == true && face?.finish != null
        val more = finish.full - style.finishWidth.dp()
        return if (listens && meter.quiet && more <= meter.layoutParams.width - LEAST.dp()) more.toFloat() else 0f
    }

    private fun tell() {
        val seconds = ticks / 10
        clock.text = context.getString(R.string.clock, seconds / 60, seconds % 60)
    }

    /** What was heard so far. It grows upwards out of the capsule, which stays where it is. */
    fun words(text: String) {
        val face = face ?: return
        if (text == heard || !face.recording) return
        heard = text
        val before = rise.target
        val shown = hearing.shown
        arrange()
        if (rise.target == before && hearing.shown == shown) return
        if (canMove && !still) move() else settle()
    }

    /** How many lines there is room for between the top of the screen and the capsule. */
    private fun most(): Int {
        if (!roomy) return 0
        val screen = if (drawnOnly > 0) context.resources.displayMetrics.heightPixels else window.height()
        val above = screen * style.down - (style.talkHeight / 2 + LIVE_PAD + around + TOP).dp()
        return (above / live.line).toInt().coerceIn(0, LINES)
    }

    /** For the words above the capsule, and as much below it, which keeps the capsule in the middle of its window. */
    private var room = 0

    /** Whether there was a capsule to feel it from. */
    fun haptic(kind: Int): Boolean = window.open && view.performHapticFeedback(kind)

    /** The phone is about to vibrate, wherever that comes from. */
    fun unsettle() = meter.unsettle()

    /** The screen was turned, locked or got other colors. */
    fun refresh() {
        if (face != null && !allowed()) return idle()
        colors(gently = false)
        arrange()
        settle()
        if (window.open) open()
    }

    fun release() {
        view.removeCallbacks(frame)
        moving = false
        face = null
        window.close()
    }

    private fun set(next: Face?) {
        val face = next?.takeIf { allowed() }
        this.face = face
        view.keepScreenOn = face?.recording == true
        cover.shown = face != null
        if (face == null) {
            // It leaves as it is. Only it can't be pressed any more.
            for (command in listOf(plate, cancel, finish, choice)) {
                command.isClickable = false
                command.cancelPendingInputEvents()
                command.isPressed = false
            }
            plate.contentDescription = null
            plate.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_NONE
            if (canMove && cover.moving) move() else settle()
            return
        }
        val fresh = cover.value == 0f
        lead?.shown = face.recording && !face.meter && face.description != R.string.starting // The meter shows it by itself.
        graph.shown = face.meter
        time.shown = face.clock
        if (face.clock) tell()
        show(face.words)
        cancelling.shown = face.cancel != null
        if (face.cancel != null) cancel.contentDescription = context.getString(if (face.dismiss) R.string.discard else R.string.cancel)
        finishing.shown = face.finish != null
        choosing.shown = face.choice != null
        if (face.choice != null) {
            choice.setText(face.choice.label)
            choice.contentDescription = choice.text
            choice.setCompoundDrawables(icon(face.choice.icon), null, null, null)
            choice.compoundDrawablePadding = 8.dp()
        }
        plate.isClickable = face.onTap != null
        // Said aloud only when it is news: any sooner, and the microphone would hear it.
        plate.accessibilityLiveRegion = if (face.meter || face.recording && face.description != R.string.starting) View.ACCESSIBILITY_LIVE_REGION_NONE else View.ACCESSIBILITY_LIVE_REGION_POLITE
        plate.contentDescription = context.getString(face.description)
        colors(gently = !fresh)
        arrange()
        if (fresh) {
            // Nothing to come from: it appears as it will be.
            left.jump()
            right.jump()
            rise.jump()
            swell.jump()
            ahead.jump()
            shine.jump()
            for (part in parts) part.jump()
        }
        open()
        if (canMove && !still) move() else settle()
    }

    private fun icon(id: Int) = context.getDrawable(id)?.mutate()?.apply { setBounds(0, 0, 20.dp(), 20.dp()) }

    /** The other of the two takes over, unless it is the same message. */
    private fun show(words: Words?) {
        if (words == null || !said[front].shown || shown[front] != words) {
            said[front].shown = false
            if (words != null) {
                front = 1 - front
                shown[front] = words
                messages[front].run {
                    setText(words.text)
                    setCompoundDrawables(words.icon?.let(::icon), null, null, null)
                    compoundDrawablePadding = 8.dp()
                }
            }
        }
        if (words != null) said[front].shown = true
    }

    /** What there is from edge to edge, in pixels. */
    private fun span() = minOf(screen(), widest.dp())

    private fun screen() = if (drawnOnly > 0) drawnOnly else window.room()

    /** How wide it is for a whole take, unless what is on it needs more. */
    private fun talkWidth(): Int {
        val share = style.talkShare ?: return style.talkWidth.dp()
        val wide = minOf(style.talkWidth.dp(), (screen() * share).toInt())
        return if (exact) maxOf(wide, exactWidth()) else wide
    }

    /** What the cross, the meter, "Word for word", the clock if it is there, and the check need. Known before the words are there, so that it needn't grow for them. */
    private fun exactWidth() = 2 * CROSS_INSET.dp() + CROSS.dp() + (if (style.inWords) style.meterWidth else style.shortMeterWidth).dp() + exactly.measured() +
        (if (style.inWords) style.gap.dp() + clock.paint.measureText(context.getString(R.string.clock, 0, 0)).toInt() + 1 else 0) + style.finishWidth.dp() + 3 * style.gap.dp() + (style.talkHeight - style.finishHeight).dp() / 2

    private fun TextView.measured() = apply { measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED) }.measuredWidth

    /** Sizes the capsule for what is on it, and puts everything in its place. */
    private fun arrange() {
        val face = face ?: return
        val inside = face.cancel != null && style.cancelInside
        /** The cross is after what can be done. */
        val closes = inside && style.inWords && face.dismiss
        val outside = face.cancel != null && !style.cancelInside
        val most = most()
        val talking = most > 0 && heard.isNotBlank() && face.recording && face.description != R.string.starting
        // What is heard says well enough that it listens.
        val words = face.words.takeUnless { talking && it?.text == R.string.listening }
        said[front].shown = words != null
        val texts = listOfNotNull(messages[front].takeIf { words != null }, choice.takeIf { face.choice != null }, clock.takeIf { face.clock })
        for (text in texts) text.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.textSize)
        var measure = (if (words == null || style.inWords) style.meterWidth else style.shortMeterWidth.takeIf { face.finish != null } ?: style.meterWidth).dp()

        /** Everything between the ends in order, with its width. */
        fun items() = buildList {
            if (inside && !closes) add(cancelling to CROSS.dp())
            if (lead?.shown == true) add(lead to LEAD.dp())
            if (face.meter && !style.inWords) add(graph to measure)
            if (words != null) add(said[front] to messages[front].measured())
            if (face.meter && style.inWords) add(graph to measure)
            if (face.clock) add(time to clock.measured())
            if (face.finish != null) add(finishing to style.finishWidth.dp())
            if (face.choice != null) add(choosing to choice.measured())
            if (closes) add(cancelling to CROSS.dp())
        }
        val before = (if (inside && !closes) (if (face.recording) 2 * CROSS_INSET else CROSS_INSET) else style.rim).dp()
        val after = (if (closes) CROSS_INSET else if (face.finish != null) (style.talkHeight - style.finishHeight) / 2 else if (face.choice != null) INSET else style.rim).dp()
        var items = items()
        fun width() = before + items.sumOf { it.second } + (items.size - 1) * style.gap.dp() + after
        val room = span() - (2 * style.edge + if (outside) GAP + ROUND else 0).dp()
        // On a small phone with large text, better a little smaller than cut off.
        if (face.meter && width() > room) {
            measure = minOf(measure, style.shortMeterWidth.dp())
            items = items()
        }
        val over = width() - room
        if (over > 0 && texts.isNotEmpty()) {
            val now = texts.sumOf { if (it === choice) it.paint.measureText(it.text.toString()).toInt() else it.measuredWidth }
            val less = ((now - over).toFloat() / now * 0.98f).coerceAtLeast(0.3f)
            for (text in texts) text.setTextSize(TypedValue.COMPLEX_UNIT_PX, text.textSize * less)
            items = items()
        }
        // As wide as it will be from the start, so that nothing moves when the check comes or the first words do.
        // The meter takes what is left, or else it is free before the check.
        var spare = if (talking || face.recording && face.cancel != null) (minOf(talkWidth(), room) - width()).coerceAtLeast(0) else 0
        val width = width() + spare
        if (spare > 0 && face.meter && style.cancelInside && !style.inWords) {
            measure += spare
            spare = 0
            items = items()
        }
        if (face.meter && meter.layoutParams.width != measure) meter.layoutParams = meter.layoutParams.apply { this.width = measure }
        swell.target = if (face.recording) (style.talkHeight - HEIGHT).dp() / 2f else 0f
        ahead.target = forward()
        shine.target = if (face.recording && face.description != R.string.starting && style.glow.isNotEmpty()) 1f else 0f
        hearing.shown = talking
        val start = if (style.centered) (span() - width) / 2 else style.edge.dp()
        if (talking) {
            val wide = width - 2 * LIVE_RIM.dp()
            live.set(heard, wide)
            val high = most * live.line
            if (live.layoutParams.width != wide || live.layoutParams.height != high) live.layoutParams = live.layoutParams.apply { this.width = wide; height = high }
            live.translationY = -(style.talkHeight.dp() + high) / 2f + LIVE_LAP.dp()
            hearing.at(start + LIVE_RIM.dp())
        }
        rise.target = if (talking) minOf(live.lines, most) * live.line.toFloat() + LIVE_PAD.dp() else 0f
        left.target = start.toFloat()
        right.target = left.target + width
        var at = left.target.toInt() + before
        for ((part, wide) in items) {
            // What comes in at the end of a growing capsule comes with that end.
            val last = part === finishing || part === choosing || style.inWords && (part === time || part === cancelling && closes || part === graph && words != null)
            // In words, the meter is beside the clock, or in the middle of what is free when there are none.
            val parted = style.inWords && face.meter
            if (parted && part === graph) at += if (words == null) spare / 2 else spare
            if (!parted && part === finishing) at += spare
            val place = when {
                part === finishing -> at + wide - finish.full // It is drawn at its end.
                part === said[front] && face.meter -> at - ahead.target.toInt()
                else -> at
            }
            part.at(place, if (last) right.value - right.target else left.value - left.target)
            at += wide + style.gap.dp()
            if (parted && part === graph && words == null) at += spare - spare / 2
        }
        if (!style.cancelInside) {
            val away = right.value - right.target
            if (outside) cancelling.at((right.target + GAP.dp()).toInt(), away) else cancelling.follow(-away)
        }
        plate.translationX = left.target
        if (plate.layoutParams.width != width) plate.layoutParams = plate.layoutParams.apply { this.width = width }
        for (text in texts) text.requestLayout()
        whole.set(left.target, -rise.target - swell.target, right.target, HEIGHT.dp() + swell.target)
    }

    private fun open() {
        room = most().let { (if (it == 0) 0 else it * live.line + LIVE_PAD.dp()) + (style.talkHeight - HEIGHT).dp() / 2 }
        if (drawnOnly == 0) window.show(widest.dp(), (HEIGHT + 2 * around).dp() + 2 * room)
        touch()
    }

    /** What it takes to get from here to there, a frame at a time. */
    internal fun step(milliseconds: Long) {
        if (!moving) return
        // When the phone was too busy to draw, it goes on from there rather than skip ahead.
        val seconds = milliseconds.coerceIn(0, 20) / 1000f
        for (spring in springs) spring.step(seconds, PACE)
        for (part in parts) part.step(seconds, PACE)
        cover.step(seconds)
        if (still) return settle()
        draw()
        view.postOnAnimation(frame)
    }

    private fun move() {
        draw()
        if (moving) return
        moving = true
        steppedAt = AnimationUtils.currentAnimationTimeMillis()
        view.postOnAnimation(frame)
    }

    /** Everything is where it should be. */
    private fun settle() {
        moving = false
        view.removeCallbacks(frame)
        for (spring in springs) spring.jump()
        for (part in parts) part.jump()
        cover.jump()
        draw()
        if (face == null) {
            hearing.shown = false
            hearing.jump()
            heard = ""
            window.close()
        }
        if (!hearing.shown) live.set("", 0)
    }

    private fun draw() {
        view.pill.set(left.value, -rise.value - swell.value, right.value, HEIGHT.dp() + swell.value)
        finish.grown = ahead.value
        meter.covered = ahead.value
        view.alpha = cover.value
        view.invalidate()
        touch()
        val before = lookBefore ?: return
        val after = lookAfter ?: return
        paint(if (blend.moving) before.mix(after, blend.value) else after)
    }

    private fun touch() {
        val face = face
        val area = Rect()
        if (face != null) {
            val top = around.dp() + room
            area.set(left.value.toInt(), top - (rise.value + swell.value).toInt(), right.value.toInt(), top + HEIGHT.dp() + swell.value.toInt())
            if (face.cancel != null && !style.cancelInside) area.right = (cancel.translationX + ROUND.dp()).toInt()
        }
        window.touchable(area)
    }

    private fun colors(gently: Boolean) {
        val after = PillColors.of(context, problem = face?.problem == true)
        if (after == lookAfter && gently) return
        lookBefore = look?.takeIf { gently } ?: after
        lookAfter = after
        blend.jump(if (gently) 0f else 1f)
        blend.target = 1f
    }

    private fun paint(look: PillColors) {
        if (look == this.look) return
        this.look = look
        view.color = look.bar
        meter.color = look.onBar
        live.color = look.onBar
        for (text in messages + clock) {
            text.setTextColor(look.onBar)
            text.compoundDrawableTintList = ColorStateList.valueOf(look.onBar)
        }
        cancel.imageTintList = ColorStateList.valueOf(look.onBar)
        finish.paint(look.action, look.onAction)
        val (ground, ink) = if (style.inWords) Color.TRANSPARENT to look.action else look.action to look.onAction
        choice.background.setTint(ground)
        choice.setTextColor(ink)
        choice.compoundDrawableTintList = ColorStateList.valueOf(ink)
        if (style.inWords) clock.setTextColor(ColorUtils.blendARGB(look.onBar, look.bar, 0.3f))
    }

    private fun shape(radius: Int) = GradientDrawable().apply {
        cornerRadius = radius * density
        setColor(Color.WHITE)
    }

    /** Draws the capsule and the shadows. What is on it never shows beside it. */
    internal inner class Drawn : Strip(context) {
        /** From the top of a message, not of the view. Words that are heard are above that, and a higher row goes over both ends. */
        val pill = RectF()
        var color = Color.TRANSPARENT
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = density
        }
        private val shape = Path()
        private val now = RectF()
        private val shadows = listOf(Triple(3, 1, 0.18f), Triple(18, 6, 0.2f)).map { (blur, down, alpha) ->
            Triple(BlurMaskFilter(blur * density / 2, BlurMaskFilter.Blur.NORMAL), down * density, alpha)
        }

        private val light = if (this@Pill.style.glow.isEmpty()) null else CapsuleGlow(context, this@Pill.style)

        init {
            clipChildren = false
        }

        private fun round(area: RectF) = minOf(area.height() / 2, this@Pill.style.radius * density)

        private fun Canvas.capsule(area: RectF, strength: Float) {
            val radius = round(area)
            fun Int.faded(part: Float) = ColorUtils.setAlphaComponent(this, (Color.alpha(this) * part).toInt())
            // One close by for the edge, and a soft one below, so that it can be seen on its own color.
            for ((blur, down, alpha) in shadows) {
                paint.maskFilter = blur
                paint.color = shade.faded(alpha * strength)
                withTranslation(y = down) { drawRoundRect(area, radius, radius, paint) }
            }
            paint.maskFilter = null
            paint.color = color.faded(strength)
            drawRoundRect(area, radius, radius, paint)
            rim.color = context.getColor(R.color.overlay_edge).faded(strength)
            if (rim.color == Color.TRANSPARENT) return
            val half = rim.strokeWidth / 2
            drawRoundRect(area.left + half, area.top + half, area.right - half, area.bottom - half, radius - half, radius - half, rim)
        }

        override fun dispatchDraw(canvas: Canvas) {
            val beside = !this@Pill.style.cancelInside && cancel.isVisible
            if (beside && cancel.alpha > 0) {
                now.set(0f, 0f, cancel.width.toFloat(), cancel.height.toFloat())
                now.offset(cancel.translationX, cancel.top.toFloat())
                canvas.capsule(now, cancel.alpha)
            }
            now.set(pill)
            now.offset(0f, (height - HEIGHT.dp()) / 2f)
            light?.around(canvas, now, round(now), shine.value)
            canvas.capsule(now, 1f)
            light?.edge(canvas, now, round(now), shine.value)
            shape.rewind()
            shape.addRoundRect(now, round(now), round(now), Path.Direction.CW)
            canvas.withClip(shape) {
                for (i in 0 until childCount) getChildAt(i).let { if (it.isVisible && !(beside && it === cancel)) drawChild(canvas, it, drawingTime) }
            }
            if (beside) drawChild(canvas, cancel, drawingTime)
        }
    }

    internal companion object {
        const val HEIGHT = 56
        const val SHADOW = 26 // above and below, for the shadow
        const val GLOW = 44 // the same, for the light
        const val ROUND = 56 // the cross, when it is beside the capsule
        const val GAP = 10 // between the two
        private const val ACTION = 44
        private const val INSET = 6 // around the buttons on it
        private const val CROSS = 48 // when it is on the capsule
        private const val CROSS_INSET = 4
        private const val METER = 56
        private const val LEAST = 40 // of the meter, beside the check that stepped forward
        private const val LEAD = 10
        private const val WIDEST = 400
        private const val LIVE_RIM = 22 // beside them
        private const val LIVE_LAP = 4 // over the free space above the buttons
        private const val LIVE_PAD = 16 // what they add to that
        private const val LINES = 3
        private const val TOP = 8 // free above it
        private const val PACE = 27f
    }
}
