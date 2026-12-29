package com.gregmking.modemade.voice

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

    fun of(level: Float): Float {
        // A single bang is soon forgotten.
        loudest = maxOf(loudest * 0.995f, level, SOFT_SPEECH)
        return ((level / loudest - 0.12f) / 0.5f).coerceIn(0f, 1f)
    }

    fun reset() {
        loudest = SOFT_SPEECH
    }

    private companion object {
        const val SOFT_SPEECH = 0.02f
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
        level = loudness.of(loud)
        if (level > 0.6f) heard = true
    }

    fun lose(now: Boolean) {
        lost = now
        if (now) level = 0f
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
