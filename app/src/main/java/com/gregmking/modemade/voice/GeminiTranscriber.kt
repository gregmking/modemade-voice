package com.gregmking.modemade.voice

import android.util.Base64
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal open class GeminiError(val code: Int) : IOException("Gemini status $code")

/** The turn ended normally, but without any text, not even a guess. */
internal class NothingHeard : GeminiError(502)

/** One turn in the chosen mode. No text from an editor or another session is sent to Gemini. */
internal class GeminiTranscriber(
    private val key: String,
    private val endpoint: String = ENDPOINT,
    private val timing: (String) -> Unit = {},
    private val options: SpeechOptions = SpeechOptions(),
    /** What was heard so far, as a preview. It can still change, and is never the result. Not on the main thread. */
    private val heard: ((String) -> Unit)? = null,
) {
    private val ready = CompletableDeferred<Unit>()
    private val result = CompletableDeferred<String>()
    private val updates = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var socket: WebSocket? = null
    @Volatile private var closed = false
    private var writer: Job? = null
    @Volatile private var ending = false

    private val sent = CompletableDeferred<Unit>()
    /** Moves on with the handshake and with each piece of audio handed to the socket. */
    @Volatile private var progress = 0

    /** Completes once this connection is of no more use. */
    val failed = CompletableDeferred<Unit>()
    /** What the guesses so far had in them, as [SpeechCheck.trace] gives it. They follow the sound, so they tell what was said. */
    val guessed: Set<String> get() = guesses
    private val guesses: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    val connected get() = ready.isCompleted && failure == null
    @Volatile var failure: IOException? = null
        private set
    @Volatile var sentAudio = false
        private set

    private fun fail(error: IOException) {
        if (!closed && !result.isCompleted) failure = error
        failed.complete(Unit)
        sent.complete(Unit)
        ready.completeExceptionally(error)
        result.completeExceptionally(error)
        updates.close()
    }

    private val listener = object : WebSocketListener() {
        private var finalText: String? = null
        private var generated = false

        private fun preview(guess: String) {
            if (heard == null || ending || closed) return
            val sure = finalText.orEmpty()
            val space = if (sure.isEmpty() || guess.isEmpty() || sure.last().isWhitespace() || guess.first().isWhitespace()) "" else " "
            heard((sure + space + guess).trim())
        }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (closed) return webSocket.cancel()
            val setup = JSONObject()
                .put("model", "models/gemini-transcribe-live-1")
                .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("TEXT")))
                .put("realtimeInputConfig", JSONObject().put("automaticActivityDetection", JSONObject().put("disabled", true)))
                .put("inputAudioTranscription", options.config())
            if (!webSocket.send(JSONObject().put("setup", setup).toString())) fail(IOException())
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) = onMessage(webSocket, bytes.utf8())

        override fun onMessage(webSocket: WebSocket, text: String) {
            try {
                val message = JSONObject(text)
                message.optJSONObject("error")?.let { return fail(GeminiError(it.optInt("code", 500))) }
                if (message.has("setupComplete")) ready.complete(Unit)
                val content = message.optJSONObject("serverContent") ?: return
                if (content.optBoolean("interrupted") || content.optString("turnCompleteReason") == "MAX_TOKENS") {
                    return fail(GeminiError(422))
                }
                // SMART replaces the document. Verbatim finals are successive segments.
                content.optJSONObject("inputTranscription")?.let {
                    val segment = if (it.isNull("text")) "" else it.getString("text")
                    finalText = if (options.verbatim) finalText.orEmpty() + segment else segment
                    preview("")
                }
                // Only what is being said right now, and only a guess.
                content.optJSONObject("interimInputTranscription")?.let {
                    if (it.isNull("text")) return@let
                    val guess = it.optString("text")
                    guesses += SpeechCheck.trace(guess)
                    preview(guess)
                }
                if (!ending) return
                if (content.optBoolean("generationComplete")) generated = true
                // The text may still follow the end of generation, but not the end of the turn.
                if (content.optBoolean("turnComplete") || generated && finalText != null) {
                    val final = finalText ?: return fail(if (guessed.isEmpty()) NothingHeard() else GeminiError(502))
                    result.complete(final.trim())
                }
            } catch (_: JSONException) {
                fail(GeminiError(502))
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            fail(response?.let { GeminiError(it.code) } ?: IOException())
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            fail(when (code) {
                // Google closes with the same few codes for different reasons, which only the text tells apart.
                1007 -> GeminiError(if (reason.contains("API key", ignoreCase = true)) 403 else 400)
                1008 -> GeminiError(403)
                1011 -> GeminiError(if (reason.contains("quota", ignoreCase = true)) 429 else 500)
                1013 -> GeminiError(429)
                else -> IOException()
            })
        }
    }

    private suspend fun connect(): WebSocket {
        if (!validKey(key)) throw GeminiError(401)
        val request = Request.Builder().url(endpoint).header("x-goog-api-key", key).build()
        val ws = client.newWebSocket(request, listener)
        socket = ws
        if (closed) {
            ws.cancel()
            throw IOException()
        }
        withTimeoutOrNull(STALLED) { ready.await() } ?: throw InterruptedIOException()
        timing("ready")
        progress++
        return ws
    }

    /** Verify access to this model without sending microphone audio. */
    suspend fun verify() {
        try {
            connect()
        } finally {
            close()
        }
    }

    /** Signals only. Audio stays in Recording even when connection setup is slow. */
    fun added() { updates.trySend(Unit) }

    fun start(scope: CoroutineScope, recording: Recording) {
        writer = scope.launch(Dispatchers.IO) {
            try {
                val ws = connect()
                ws.input("activityStart")
                var offset = 0
                for (signal in updates) {
                    offset = ws.sendThrough(recording, offset, recording.size)
                }
                if (!result.isCompleted) {
                    ws.sendThrough(recording, offset, recording.size)
                    ending = true
                    ws.input("activityEnd")
                    sent.complete(Unit)
                    timing("sent")
                }
            } catch (e: IOException) {
                fail(e)
            }
        }
    }

    private fun WebSocket.input(name: String, payload: JSONObject = JSONObject()) {
        val frame = JSONObject().put("realtimeInput", JSONObject().put(name, payload))
        if (queueSize() > 256 * 1024 || !send(frame.toString())) throw IOException()
    }

    private suspend fun WebSocket.sendThrough(recording: Recording, start: Int, end: Int): Int {
        for (i in start until end step CHUNK) {
            // A new connection starts with all that was said before it. Google documents no limit, so don't flood it.
            if (recording.size - i > BURST) delay(CHUNK_MILLIS / CATCH_UP)
            while (queueSize() > 128 * 1024 && !result.isCompleted) delay(20)
            val data = recording.slice(i, minOf(i + CHUNK, end))
            sentAudio = true
            input("audio", JSONObject().put("mimeType", "audio/pcm;rate=16000")
                .put("data", Base64.encodeToString(data, Base64.NO_WRAP)))
            progress++
        }
        return end
    }

    suspend fun finish(): String {
        updates.close()
        return try {
            // However much there is still to be sent, it may take its time for as long as it gets on.
            while (!sent.isCompleted) {
                val before = progress
                if (withTimeoutOrNull(STALLED) { sent.await() } == null && progress == before) throw InterruptedIOException()
            }
            awaitResult()
        } finally {
            close()
        }
    }

    /** A saved recording gets a fresh turn, paced like the microphone. */
    suspend fun replay(recording: Recording, pending: () -> Boolean = { true }): String = withContext(Dispatchers.IO) {
        try {
            val ws = connect()
            ws.input("activityStart")
            val started = System.nanoTime()
            for (offset in 0 until recording.size step CHUNK) {
                if (!pending()) return@withContext ""
                if (result.isCompleted) return@withContext result.await()
                ws.sendThrough(recording, offset, minOf(offset + CHUNK, recording.size))
                val elapsed = (System.nanoTime() - started) / 1_000_000
                delay(minOf(offset + CHUNK, recording.size) * 1000L / BYTES_PER_SECOND - elapsed)
            }
            ending = true
            ws.input("activityEnd")
            awaitResult()
        } finally {
            close()
        }
    }

    private suspend fun awaitResult(): String {
        val queued = (socket?.queueSize() ?: 0L) * 1000 / BYTES_PER_SECOND
        return withTimeoutOrNull(15_000 + queued.coerceAtMost(10_000)) { result.await() }
            ?: throw InterruptedIOException()
    }

    fun close() {
        if (closed) return
        closed = true
        writer?.cancel()
        updates.close()
        if (ready.isCompleted && (result.isCompleted || writer == null)) socket?.close(1000, null) else socket?.cancel()
    }

    companion object {
        const val ENDPOINT = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
        private const val CHUNK = BYTES_PER_SECOND / 10
        private const val CHUNK_MILLIS = 100L
        /** This long without any progress, in milliseconds, and the connection is no good. */
        private const val STALLED = 10_000L
        /** What may go at once, and how many times faster than speech the rest goes. */
        private const val BURST = 10 * BYTES_PER_SECOND
        private const val CATCH_UP = 4
        private val client = OkHttpClient.Builder()
            .followRedirects(false)
            .pingInterval(10, TimeUnit.SECONDS)
            .build()
    }
}
