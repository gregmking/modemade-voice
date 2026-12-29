package com.gregmking.modemade.voice

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** How loud a voice is, from 0 to 1, compared to the rest of what was heard: microphones and voices differ. */
internal class Loudness {
    private var loudest = SOFT_SPEECH
    private var last = 0f
    private var started = false
    private var shaken: Long? = null

    /** For each tenth of a second, which was recorded [at] that time. It can be a while ago, when the app was busy. */
    fun of(level: Float, at: Long): Float {
        // The first one has the start of the microphone in it.
        val settling = !started
        started = true
        // Neither is remembered as the loudest, which would make the voice after it look soft.
        if (settling || shaken?.let { at - it in 0 until SHAKING } == true) return last
        // A single bang is soon forgotten.
        loudest = maxOf(loudest * 0.995f, level, SOFT_SPEECH)
        last = ((level / loudest - 0.12f) / 0.5f).coerceIn(0f, 1f)
        return last
    }

    /** The phone vibrates from [now] on, which isn't a voice. For what is recorded meanwhile, it stays as loud as it was. */
    fun unsettle(now: Long) {
        shaken = now
    }

    fun reset() {
        loudest = SOFT_SPEECH
        last = 0f
        started = false
        shaken = null
    }

    private companion object {
        const val SOFT_SPEECH = 0.02f
        /** In milliseconds. A vibration is short, but takes a while to come through the motor and the microphone. */
        const val SHAKING = 400L
    }
}

/** Listens to how loud it is, for as long as a page shows that. The sound itself is never kept or sent. */
@Stable
internal class Ear(level: Float = 0f, heard: Boolean = false) {
    /** From 0 to 1. Written by the recorder, and read while drawing. */
    @Volatile var level = level
        private set
    /** There was a voice, or something as loud. */
    var heard by mutableStateOf(heard)
        private set
    /** The microphone didn't start, or something else has it. */
    var lost by mutableStateOf(false)
        private set
    private val loudness = Loudness()

    fun hear(loud: Float) {
        level = loudness.of(loud, SystemClock.uptimeMillis())
        if (level > 0.6f) heard = true
    }

    fun lose(now: Boolean) {
        lost = now
        if (now) level = 0f else loudness.reset()
    }
}

@Composable
internal fun rememberEar(): Ear {
    val ear = remember { Ear() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(ear) {
        var here = true
        val recorder = Recorder(onChunk = { _, level -> ear.hear(level) }, onLost = { ear.lose(true) })
        // A dictation that is going on keeps the microphone to itself.
        val free = context.micAllowed() && !DictationService.recording.value
        ear.lose(!free)
        if (free) scope.launch(Dispatchers.IO) { if (!recorder.start() && here) ear.lose(true) }
        onPauseOrDispose {
            here = false
            recorder.stop()
        }
    }
    return ear
}
