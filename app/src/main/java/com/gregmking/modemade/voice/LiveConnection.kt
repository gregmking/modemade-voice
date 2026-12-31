package com.gregmking.modemade.voice

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Keeps a live connection for as long as the microphone is on, which starts without waiting for the Keystore or the network.
 * A connection that drops is replaced by one that begins at the start of the recording, as Gemini needs the whole of it for one
 * result. Once recording has stopped, a failure is final here, and recovery owns the recording.
 */
internal class LiveConnection(
    scope: CoroutineScope,
    settings: Settings,
    endpoint: String,
    private val recording: Recording,
    /** Before trying again, in milliseconds. It doubles each time. */
    firstPause: Long = 500,
    heard: ((String) -> Unit)? = null,
    timing: (String) -> Unit,
) {
    @Volatile private var stream: GeminiTranscriber? = null
    @Volatile private var dropped = false
    @Volatile private var recognizedBefore = false
    private val stopping = CompletableDeferred<Unit>()
    private var closed = false

    /** Whether the recording is only on this phone for now. */
    val offline get() = dropped && stream?.connected != true

    /** Whether Gemini has reported any words, also over a connection that was replaced since. */
    val recognized get() = recognizedBefore || stream?.guessed?.isNotEmpty() == true

    private val connection = scope.async(Dispatchers.IO) {
        val key = settings.geminiKey
        val options = settings.speechOptions()
        var pause = firstPause
        var resent = 0
        while (true) {
            val next = GeminiTranscriber(key, endpoint, timing, options, heard)
            synchronized(this@LiveConnection) {
                if (closed) throw CancellationException()
                stream = next
                next.start(scope, recording)
                next.added()
            }
            select {
                stopping.onAwait {}
                next.failed.onAwait {}
            }
            if (stopping.isCompleted) return@async next
            dropped = true
            if (next.guessed.isNotEmpty()) recognizedBefore = true
            next.close()
            if (!passing(next.failure) || next.sentAudio && ++resent > MOST_RESENT) return@async next
            timing("reconnect")
            if (withTimeoutOrNull(pause) { stopping.await() } != null) return@async next
            pause = (pause * 2).coerceAtMost(LONGEST_PAUSE)
        }
        @Suppress("UNREACHABLE_CODE") error("Connection loop ended")
    }

    /** A refusal stays one, however often it is asked. */
    private fun passing(error: IOException?) = error !is GeminiError || error.code >= 500

    fun added() { stream?.added() }

    /** Waits until it is over. Gives the reason if it was lost for good, or null if it was finished or closed. */
    suspend fun lost(): IOException? {
        connection.join()
        return if (stopping.isCompleted) null else stream?.failure ?: IOException()
    }

    suspend fun finish(): String {
        stopping.complete(Unit)
        val last = connection.await()
        return last.checked(recording) { finish() }
    }

    @Synchronized
    fun close() {
        closed = true
        stopping.complete(Unit)
        connection.cancel()
        stream?.close()
    }

    private companion object {
        /** Google charges for audio each time it is sent. */
        const val MOST_RESENT = 3
        const val LONGEST_PAUSE = 10_000L
    }
}
