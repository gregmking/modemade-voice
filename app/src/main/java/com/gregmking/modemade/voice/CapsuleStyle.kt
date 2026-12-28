package com.gregmking.modemade.voice

import android.animation.ValueAnimator
import android.content.Context
import android.os.SystemClock
import android.view.View

/** What a skin decides about the capsule and the keyboard's button. What they do is the same in every skin. Sizes in dp. */
internal class CapsuleStyle(
    val font: Int,
    val weight: Int,
    /** In sp. */
    val textSize: Float,
    /** For how long it has been recording, or null to leave that out. */
    val clockFont: Int?,
    /** Cancel is on the capsule, at its start. Otherwise it is a button of its own beside it. */
    val cancelInside: Boolean,
    /** In the middle, just above the message box. Otherwise at the left, higher up. */
    val aboveKeyboard: Boolean,
    /** Between two things on the capsule. */
    val gap: Int,
    /** Before the first and after the last of them, unless that is a button. */
    val rim: Int,
    val finishRadius: Int,
    /** Of the keyboard's button while it records. */
    val recordingRadius: Int,
    val meterWidth: Int,
    /** With words beside it. */
    val shortMeterWidth: Int,
    val meter: (Context) -> Meter,
    /** Shows that the microphone is on. */
    val lead: ((Context) -> View)?,
)

/** Follows the voice while listening, and shows that something is happening while working. */
internal abstract class Meter(context: Context) : View(context) {
    protected enum class Stage { Waiting, Listening, Working }

    var color = 0
        set(value) {
            if (value != field) invalidate()
            field = value
        }
    protected val density = resources.displayMetrics.density
    protected val moves get() = ValueAnimator.areAnimatorsEnabled()
    protected var stage = Stage.Waiting
        private set
    /** How loud it is now compared to the rest, from 0 to 1. */
    protected var size = 0f
        private set
    private var loudest = SOFT_SPEECH
    private var since = 0L
    /** In this stage. */
    protected val seconds get() = (SystemClock.uptimeMillis() - since) / 1000f

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun enter(next: Stage) {
        if (stage != next) since = SystemClock.uptimeMillis()
        stage = next
        invalidate()
    }

    /** Nothing is being recorded yet. */
    open fun clear() {
        size = 0f
        loudest = SOFT_SPEECH
        enter(Stage.Waiting)
    }

    fun listen() = enter(Stage.Listening)

    fun work() = enter(Stage.Working)

    /** Call for every tenth of a second recorded. */
    fun level(value: Float) {
        // Microphones and voices differ, so what counts is how this compares to the rest. A single bang is soon forgotten.
        loudest = maxOf(loudest * 0.995f, value, SOFT_SPEECH)
        val now = ((value / loudest - 0.12f) / 0.5f).coerceIn(0f, 1f)
        size += (now - size) * if (now > size) 0.7f else 0.4f
        heard()
        if (stage == Stage.Listening) invalidate()
    }

    /** There is a new [size]. */
    protected open fun heard() = Unit

    private companion object {
        const val SOFT_SPEECH = 0.02f
    }
}
