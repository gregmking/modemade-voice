package com.gregmking.modemade.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.concurrent.thread
import kotlin.math.sqrt

/** Reads the microphone in tenths of a second. Both callbacks come on the recorder's own thread. */
class Recorder(
    private val onChunk: (pcm: ByteArray, level: Float) -> Unit,
    /** The microphone stopped, or went silent because a call or another app has it. */
    private val onLost: () -> Unit,
) {
    @Volatile private var stopped = false
    @Volatile private var worker: Thread? = null
    @Volatile private var input: AudioRecord? = null

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (stopped) return false
        val record = try {
            val minimum = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minimum <= 0) return false
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, BYTES_PER_SECOND))
        } catch (_: RuntimeException) { return false }
        input = record
        try {
            if (stopped) return false
            record.startRecording()
            if (stopped || record.recordingState != AudioRecord.RECORDSTATE_RECORDING) return false
            worker = thread(name = "dictation-audio") { read(record) }
            return true
        } catch (_: RuntimeException) {
            return false
        } finally {
            if (worker == null) release(record)
        }
    }

    private fun read(record: AudioRecord) {
        val buffer = ByteArray(BYTES_PER_SECOND / 10)
        var total = 0
        var route: Int? = null
        try {
            while (!stopped && total < MAX_AUDIO) {
                var used = 0
                while (used < buffer.size && !stopped) {
                    val n = record.read(buffer, used, buffer.size - used)
                    if (n <= 0) break
                    used += n
                }
                if (used < 2) break
                // A changed input can mean a headset was disconnected. Never continue
                // unknowingly on the phone microphone. Check muting independently of PCM noise.
                val device = try { record.routedDevice?.id } catch (_: RuntimeException) { null }
                if (route != null && device != null && device != route) break
                if (device != null) route = device
                if (total > 0 && total % BYTES_PER_SECOND == 0) {
                    val config = try { record.activeRecordingConfiguration } catch (_: RuntimeException) { null }
                    if (config?.isClientSilenced == true) break
                }
                val pcm = buffer.copyOf(used and -2)
                total += pcm.size
                onChunk(pcm, level(pcm))
            }
        } catch (_: RuntimeException) {
            // A disconnected input device can invalidate the recorder.
        } finally {
            release(record)
            if (!stopped) onLost()
        }
    }

    private fun release(record: AudioRecord) {
        input = null
        try { record.stop() } catch (_: IllegalStateException) { /* Already disconnected. */ }
        record.release()
    }

    fun stop() { stopped = true }

    /** Drain the in-flight read before freezing the recording. Force a blocked HAL to return. */
    fun finish() {
        stop()
        val thread = worker ?: return
        thread.join(350)
        if (thread.isAlive) {
            try { input?.stop() } catch (_: IllegalStateException) { /* Released during the join. */ }
            thread.join(350)
        }
    }
}

/**
 * How loud a part of [pcm] is, from 0 to 1. Around its own average: some microphones have a constant offset, above all while
 * they start, and that is no sound.
 */
internal fun level(pcm: ByteArray, from: Int = 0, until: Int = pcm.size): Float {
    var sum = 0.0
    var squares = 0.0
    val count = (until - from) / 2
    if (count == 0) return 0f
    for (i in from until from + count * 2 step 2) {
        val sample = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xff)).toDouble()
        sum += sample
        squares += sample * sample
    }
    val mean = sum / count
    return (sqrt((squares / count - mean * mean).coerceAtLeast(0.0)) / Short.MAX_VALUE).toFloat()
}
