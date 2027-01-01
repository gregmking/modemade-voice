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
    /** Between two things on the capsule. */
    val gap: Int,
    /** Before the first and after the last of them, unless that is a button. */
    val rim: Int,
    /** Of its corners, where it is higher than it would be round. */
    val radius: Int,
    /** While it listens, when there is more to it than a message. */
    val talkHeight: Int,
    val talkWidth: Int,
    /** The most of the screen's width that may take, or null for no such limit. What is on it always fits. */
    val talkShare: Float?,
    val finishWidth: Int,
    val finishHeight: Int,
    val finishRadius: Int,
    /** How wide it gets, with a word on it, once the voice has been gone for a while. Null if it stays as it is. */
    val doneWidth: Int?,
    /** Of what is heard, in sp. */
    val liveSize: Float,
    val liveWeight: Int,
    /** Of the keyboard's button while it records. */
    val recordingRadius: Int,
    /** Of the menu that holding that button opens. */
    val menuRadius: Int,
    val meterWidth: Int,
    /** With words beside it. */
    val shortMeterWidth: Int,
    val meter: (Context) -> Meter,
    /** Shows that the microphone is on. */
    val lead: ((Context) -> View)?,
    /** How the three dots on the keyboard's button move while working, see [Dots]. */
    val dots: (Float, Int) -> Float,
    /**
     * It says in words that it listens or works, before the meter. A message always names itself: what can be done about it
     * is a plain word, and the cross comes last.
     */
    val inWords: Boolean = false,
    /** Around the check: it can be tapped there, but isn't drawn. */
    val finishInset: Int = 0,
    /** Of its sign. */
    val finishSign: Int = 28,
    /** Free beside it, up to the edge of the screen. */
    val edge: Int = 10,
    /** It is in the middle between the sides of the screen. Otherwise it is at the left. */
    val centered: Boolean = false,
    /** Where its middle is, as a part of the height of the screen. */
    val down: Float = 0.4f,
    /** The colors of the light around it while the microphone is on, from its start to its end. */
    val glow: List<Int> = emptyList(),
    /** In the menu, the check is before the name of what is chosen. Otherwise it is after it, and both have its color. */
    val checkFirst: Boolean = true,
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
    private val loudness = Loudness()
    private var spoken = false
    private var still = 0
    /** There was a voice, and there hasn't been for longer than a pause to think. */
    val quiet get() = still >= PAUSE
    /** How much of its end is covered, in pixels. */
    var covered = 0f
        set(value) {
            if (value != field) invalidate()
            field = value
        }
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
        spoken = false
        still = 0
        loudness.reset()
        enter(Stage.Waiting)
    }

    fun listen() = enter(Stage.Listening)

    fun work() = enter(Stage.Working)

    /** The phone vibrates, which the microphone hears. That isn't shown. */
    fun unsettle() = loudness.unsettle(SystemClock.uptimeMillis())

    /** Call for every tenth of a second recorded, with the time when it was. */
    fun level(value: Float, at: Long) {
        val now = loudness.of(value, at)
        size += (now - size) * if (now > size) 0.7f else 0.4f
        if (now > 0.5f) spoken = true
        still = if (spoken && now < 0.2f) still + 1 else 0
        heard()
        if (stage == Stage.Listening) invalidate()
    }

    /** There is a new [size]. */
    protected open fun heard() = Unit

    private companion object {
        const val PAUSE = 50 // tenths of a second
    }
}
