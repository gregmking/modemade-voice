package com.gregmking.modemade.voice

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class GeminiTranscriberTest {
    private val server = MockWebServer()
    private val frames = LinkedBlockingQueue<JSONObject>()
    private lateinit var peer: WebSocket
    private lateinit var live: GeminiTranscriber

    @Before fun setup() {
        server.start()
        live = GeminiTranscriber("test-key", server.url("/").toString())
    }

    private fun accept() {
        server.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { peer = webSocket }
            override fun onMessage(webSocket: WebSocket, text: String) { frames.add(JSONObject(text)) }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
        }).build())
    }

    @After fun stop() {
        live.close()
        server.close()
    }

    private fun frame() = checkNotNull(frames.poll(4, TimeUnit.SECONDS))
    private fun input() = frame().getJSONObject("realtimeInput")
    private fun acknowledge(mode: String = "SMART") {
        val setup = frame().getJSONObject("setup")
        assertEquals("models/gemini-transcribe-live-1", setup.getString("model"))
        assertTrue(setup.getJSONObject("realtimeInputConfig").getJSONObject("automaticActivityDetection").getBoolean("disabled"))
        assertEquals("TEXT", setup.getJSONObject("generationConfig").getJSONArray("responseModalities").getString(0))
        val config = setup.getJSONObject("inputAudioTranscription")
        assertEquals(mode, config.getString("mode"))
        assertFalse(config.has("sourceText"))
        assertEquals(setOf("mode"), config.keys().asSequence().toSet())
        assertNull(frames.poll(100, TimeUnit.MILLISECONDS))
        peer.send("""{"setupComplete":{}}""".encodeUtf8())
    }

    @Test fun earlyStopPreservesEverySampleAndReplacesFinals() = runBlocking {
        accept()
        val bytes = ByteArray(6412) { it.toByte() }
        val recording = Recording()
        live.start(this, recording)
        recording.add(bytes)
        live.added()
        val result = async(kotlinx.coroutines.Dispatchers.IO) { live.finish() }
        acknowledge()
        val request = server.takeRequest()
        assertEquals("test-key", request.headers["x-goog-api-key"])
        assertTrue(input().has("activityStart"))
        val audio = ByteArrayOutputStream()
        repeat(3) {
            val chunk = input().getJSONObject("audio")
            assertEquals("audio/pcm;rate=16000", chunk.getString("mimeType"))
            audio.write(Base64.decode(chunk.getString("data"), Base64.NO_WRAP))
        }
        assertArrayEquals(bytes, audio.toByteArray())
        assertTrue(input().has("activityEnd"))
        peer.send("""{"serverContent":{"interimInputTranscription":{"text":"Interim"}}}""")
        peer.send("""{"serverContent":{"inputTranscription":{"text":"Meet Tuesday"}}}""")
        peer.send("""{"serverContent":{"inputTranscription":{"text":"Meet Wednesday."},"turnComplete":true}}""")
        assertEquals("Meet Wednesday.", result.await())
    }

    @Test fun verbatimAppendsFinalsAndSendsOnlySavedTerms() = runBlocking {
        live = GeminiTranscriber("test-key", server.url("/").toString(),
            options = SpeechOptions(true, listOf("Sooner Said", "Kotlin")))
        accept()
        val result = async(kotlinx.coroutines.Dispatchers.IO) { live.replay(Recording(ByteArray(80))) }
        val config = frame().getJSONObject("setup").getJSONObject("inputAudioTranscription")
        assertEquals("VERBATIM", config.getString("mode"))
        assertEquals("Kotlin", config.getJSONArray("customVocabulary").getString(1))
        assertFalse(config.has("sourceText"))
        peer.send("""{"setupComplete":{}}""")
        assertTrue(input().has("activityStart"))
        assertTrue(input().has("audio"))
        assertTrue(input().has("activityEnd"))
        peer.send("""{"serverContent":{"inputTranscription":{"text":"Well, um,"}}}""")
        peer.send("""{"serverContent":{"interimInputTranscription":{"text":"discard"}}}""")
        peer.send("""{"serverContent":{"inputTranscription":{"text":" yes."},"turnComplete":true}}""")
        assertEquals("Well, um, yes.", result.await())
    }

    /** What is shown while talking: what is certain, then the guess. Only the certain part is ever the result. */
    private fun preview(verbatim: Boolean): Pair<List<String>, String> = runBlocking {
        val heard = java.util.concurrent.LinkedBlockingQueue<String>()
        fun next() = checkNotNull(heard.poll(5, java.util.concurrent.TimeUnit.SECONDS))
        live = GeminiTranscriber("test-key", server.url("/").toString(), options = SpeechOptions(verbatim), heard = heard::add)
        accept()
        live.start(this, Recording(ByteArray(80)))
        live.added()
        acknowledge(if (verbatim) "VERBATIM" else "SMART")
        assertTrue(input().has("activityStart"))
        assertTrue(input().has("audio"))
        val seen = ArrayList<String>()
        fun hear(message: String) {
            peer.send("""{"serverContent":{$message}}""")
            seen += next()
        }
        hear(""""interimInputTranscription":{"text":"um meet"}""")
        hear(""""interimInputTranscription":{"text":"um meet Tuesday"}""")
        hear(""""inputTranscription":{"text":"Meet Tuesday."}""")
        hear(""""interimInputTranscription":{"text":"at three"}""")
        val result = async(kotlinx.coroutines.Dispatchers.IO) { live.finish() }
        assertTrue(input().has("activityEnd"))
        peer.send("""{"serverContent":{"interimInputTranscription":{"text":"late"}}}""")
        peer.send("""{"serverContent":{"inputTranscription":{"text":" At 3."},"turnComplete":true}}""")
        val text = result.await()
        assertTrue("nothing is shown any more", heard.isEmpty())
        seen to text
    }

    private val previews = listOf("um meet", "um meet Tuesday", "Meet Tuesday.", "Meet Tuesday. at three")

    @Test fun showsWhatIsHeardWordForWord() = assertEquals(previews to "Meet Tuesday. At 3.", preview(verbatim = true))
    @Test fun showsWhatIsHeardInSmartMode() = assertEquals(previews to "At 3.", preview(verbatim = false))

    @Test fun interruptedSetupReconnectsOnceBeforeAudio() = runBlocking {
        server.enqueue(MockResponse.Builder().code(503).build())
        accept()
        val settings = Settings(org.robolectric.RuntimeEnvironment.getApplication())
        settings.geminiKey = "sample"
        val recording = Recording(ByteArray(3200))
        val session = LiveConnection(this, settings, server.url("/").toString(), recording, firstPause = 10) {}
        try {
            acknowledge()
            assertTrue(input().has("activityStart"))
            assertTrue(input().has("audio"))
            val result = async(kotlinx.coroutines.Dispatchers.IO) { session.finish() }
            assertTrue(input().has("activityEnd"))
            peer.send("""{"serverContent":{"interimInputTranscription":{"text":"ok"},"inputTranscription":{"text":"ok"},"turnComplete":true}}""")
            assertEquals("ok", result.await())
            assertEquals(2, server.requestCount)
        } finally {
            session.close()
        }
    }

    @Test fun aDroppedConnectionStartsOverWithTheWholeRecording() = runBlocking {
        accept()
        accept()
        val settings = Settings(org.robolectric.RuntimeEnvironment.getApplication()).apply { geminiKey = "sample" }
        val before = ByteArray(3200) { 1 }
        val recording = Recording(before)
        val session = LiveConnection(this, settings, server.url("/").toString(), recording, firstPause = 10) {}
        try {
            acknowledge()
            assertTrue(input().has("activityStart"))
            assertTrue(input().has("audio"))
            assertFalse(session.offline)
            peer.close(1001, null)
            acknowledge()
            assertTrue(input().has("activityStart"))
            assertEquals(Base64.encodeToString(before, Base64.NO_WRAP), input().getJSONObject("audio").getString("data"))
            assertFalse("connected again", session.offline)
            recording.add(byteArrayOf(1, 2))
            val result = async(kotlinx.coroutines.Dispatchers.IO) { session.finish() }
            assertEquals("AQI=", input().getJSONObject("audio").getString("data"))
            assertTrue(input().has("activityEnd"))
            peer.send("""{"serverContent":{"interimInputTranscription":{"text":"all"},"inputTranscription":{"text":"All."},"turnComplete":true}}""")
            assertEquals("All.", result.await())
        } finally {
            session.close()
        }
    }

    @Test fun aRefusedKeyIsNotTriedAgain() = runBlocking {
        repeat(2) { server.enqueue(MockResponse.Builder().code(403).build()) }
        val settings = Settings(org.robolectric.RuntimeEnvironment.getApplication()).apply { geminiKey = "sample" }
        val session = LiveConnection(this, settings, server.url("/").toString(), Recording(ByteArray(80)), firstPause = 10) {}
        val end = System.nanoTime() + 4_000_000_000
        while (!session.offline && System.nanoTime() < end) kotlinx.coroutines.delay(10)
        assertTrue(session.offline)
        kotlinx.coroutines.delay(200)
        assertEquals(1, server.requestCount)
        try {
            session.finish()
            fail("Expected a refusal")
        } catch (e: IOException) {
            assertEquals(Trouble.Key, Trouble.of(e))
        } finally {
            session.close()
        }
    }

    @Test fun closeReasonsTellAKeyFromAQuotaAndAnOutage() {
        for ((close, trouble) in listOf(
            (1007 to "API key not valid. Please pass a valid API key.") to Trouble.Key,
            (1007 to "Invalid argument") to Trouble.Service,
            (1011 to "You exceeded your current quota") to Trouble.Limit,
            (1011 to "Internal error") to Trouble.Service,
        )) {
            accept()
            val error = assertThrows(IOException::class.java) {
                runBlocking {
                    val verified = async(kotlinx.coroutines.Dispatchers.IO) { runCatching { GeminiTranscriber("test-key", server.url("/").toString()).verify() } }
                    assertTrue(frame().has("setup"))
                    peer.close(close.first, close.second)
                    verified.await().getOrThrow()
                }
            }
            assertEquals(close.second, trouble, Trouble.of(error))
        }
    }

    @Test fun aLongBacklogArrivesInOrder() = runBlocking {
        accept()
        val bytes = ByteArray(BYTES_PER_SECOND * 14) { (it / 3200).toByte() }
        live.start(this, Recording(bytes))
        live.added()
        val result = async(kotlinx.coroutines.Dispatchers.IO) { live.finish() }
        acknowledge()
        assertTrue(input().has("activityStart"))
        val audio = ByteArrayOutputStream()
        repeat(140) { audio.write(Base64.decode(input().getJSONObject("audio").getString("data"), Base64.NO_WRAP)) }
        assertArrayEquals(bytes, audio.toByteArray())
        assertTrue(input().has("activityEnd"))
        peer.send("""{"serverContent":{"inputTranscription":{"text":"Long."},"turnComplete":true}}""")
        assertEquals("Long.", result.await())
    }

    /** A minute of speech takes longer to catch up with than a stalled connection is given. */
    @Test fun aSlowUploadMayTakeItsTime() = runBlocking {
        accept()
        live.start(this, Recording(ByteArray(BYTES_PER_SECOND * 60)))
        live.added()
        val result = async(kotlinx.coroutines.Dispatchers.IO) { live.finish() }
        acknowledge()
        assertTrue(input().has("activityStart"))
        repeat(600) { assertTrue(input().has("audio")) }
        assertTrue(input().has("activityEnd"))
        peer.send("""{"serverContent":{"inputTranscription":{"text":"All."},"turnComplete":true}}""")
        assertEquals("All.", result.await())
    }

    @Test fun verificationSendsNoAudio() = runBlocking {
        accept()
        val verified = async(kotlinx.coroutines.Dispatchers.IO) { live.verify() }
        acknowledge()
        verified.await()
        assertTrue(frames.isEmpty())
    }

    @Test fun replayRespectsEmptySmartFinal() = runBlocking {
        accept()
        val result = async(kotlinx.coroutines.Dispatchers.IO) { live.replay(Recording(ByteArray(80))) }
        acknowledge()
        assertTrue(input().has("activityStart"))
        assertTrue(input().has("audio"))
        assertTrue(input().has("activityEnd"))
        peer.send("""{"serverContent":{"inputTranscription":{"text":"Draft"}}}""")
        peer.send("""{"serverContent":{"inputTranscription":{},"generationComplete":true}}""")
        assertEquals("", result.await())
    }

    /** What becomes of [messages] in answer to [recording]. */
    private fun checked(recording: Recording, vararg messages: String) = runBlocking {
        accept()
        val result = async(kotlinx.coroutines.Dispatchers.IO) { runCatching { live.checked(recording) { replay(recording) } } }
        acknowledge()
        assertTrue(input().has("activityStart"))
        do { val sent = input() } while (!sent.has("activityEnd"))
        messages.forEach { peer.send("""{"serverContent":{$it}}""") }
        peer.send("""{"serverContent":{"turnComplete":true}}""")
        result.await()
    }

    private val voice = sample("voice.pcm")
    /** As loud, but nobody speaks. */
    private val noise = ByteArray(BYTES_PER_SECOND * 3).also { java.util.Random(7).nextBytes(it); for (i in it.indices) if (i % 2 == 1) it[i] = (it[i] / 40).toByte() }
    private fun heard(text: String) = """"interimInputTranscription":{"text":"$text"}"""
    private fun final(text: String) = """"inputTranscription":{"text":"$text"}"""
    private val reply = "I'm sorry, but I don't have any previous text to work with. Please provide the text you would like me to edit or continue."

    @Test fun anAnswerToNoiseIsNoText() = assertEquals("", checked(Recording(noise), final(reply)).getOrThrow())

    @Test fun textThatWasSaidIsKeptWhateverItSays() = assertEquals("How can I help you?", checked(Recording(voice), final("How can I help you?")).getOrThrow())

    @Test fun moreThanAnyoneCouldSayIsNoText() = assertEquals("", checked(Recording(noise.copyOf(BYTES_PER_SECOND)), final(reply)).getOrThrow())

    @Test fun moreThanWasSaidCanBeTriedAgain() {
        val error = checked(Recording(voice.copyOf(BYTES_PER_SECOND)), final(reply)).exceptionOrNull()
        assertEquals("about this recording only", 422, (error as GeminiError).code)
    }

    @Test fun punctuationIsOnlyTextWhenItWasSaid() = assertEquals("", checked(Recording(voice), final("...")).getOrThrow())

    @Test fun aSpokenQuestionMarkIsText() = assertEquals("?", checked(Recording(voice), heard("question mark"), final("?")).getOrThrow())

    /** The phone vibrates all the while. */
    private fun shaking() = Recording().apply { shake(); add(voice.copyOf(BYTES_PER_SECOND / 4)) }

    @Test fun aHumDuringTheBuzzIsNoText() = assertEquals("", checked(shaking(), final("Hello.")).getOrThrow())

    @Test fun aWordDuringTheBuzzIsTextWhenGeminiHeardIt() = assertEquals("No.", checked(shaking(), heard("no"), final("No.")).getOrThrow())

    @Test fun anUmWithoutTextIsNothing() = assertEquals("", checked(Recording(voice.copyOf(BYTES_PER_SECOND / 4))).getOrThrow())

    @Test fun wordsFromAConnectionThatDroppedStillCount() = runBlocking {
        accept()
        val result = async(kotlinx.coroutines.Dispatchers.IO) { live.checked(Recording(noise), heardBefore = true) { replay(Recording(ByteArray(3200))) } }
        acknowledge()
        do { val sent = input() } while (!sent.has("activityEnd"))
        peer.send("""{"serverContent":{${final("Meet me at six.")},"turnComplete":true}}""")
        assertEquals("Meet me at six.", result.await())
    }

    @Test fun smartModeMayWriteMoreThanWasSaid() =
        assertEquals(reply, checked(Recording(voice.copyOf(BYTES_PER_SECOND)), heard("write an apology"), final(reply)).getOrThrow())

    @Test fun aWhisperCountsWhenGeminiHeardWords() = assertEquals("Meet me at six.", checked(Recording(noise), heard("meet me"), final("Meet me at six.")).getOrThrow())

    @Test fun aGuessWithoutWordsIsNoProof() = assertEquals("", checked(Recording(noise), heard("..."), final("Hello.")).getOrThrow())

    @Test fun aTurnWithoutAnyTextIsNothingWhenNobodySpoke() = assertEquals("", checked(Recording(noise)).getOrThrow())

    @Test fun aTurnWithoutAnyTextIsAFailureWhenSomeoneSpoke() = assertTrue(checked(Recording(voice)).exceptionOrNull() is GeminiError)

    @Test fun textMayFollowTheEndOfGeneration() = assertEquals("Yes.", checked(Recording(voice.copyOf(BYTES_PER_SECOND / 2)),
        """"generationComplete":true""", final("Yes.")).getOrThrow())

    @Test fun rejectedHandshakeReportsAccessFailure() {
        server.enqueue(MockResponse.Builder().code(403).build())
        val error = assertThrows(GeminiError::class.java) { runBlocking { live.verify() } }
        assertEquals(Trouble.Key, Trouble.of(error))
    }

    @Test fun malformedFrameFailsWithoutDeliveringPartialText() = runBlocking {
        accept()
        live.start(this, Recording(ByteArray(20)))
        live.added()
        acknowledge()
        assertTrue(input().has("activityStart"))
        peer.send("""{"serverContent":{"interimInputTranscription":{"text":"Draft"}}}""")
        peer.send("{")
        try {
            live.finish()
            fail("Expected protocol error")
        } catch (e: IOException) {
            assertEquals(Trouble.Service, Trouble.of(e))
        }
    }

    @Test fun audioStreamsBeforeReleaseAndDrainsTheTail() = runBlocking {
        accept()
        val recording = Recording()
        live.start(this, recording)
        acknowledge()
        assertTrue(input().has("activityStart"))
        recording.add(ByteArray(3200) { 7 })
        live.added()
        assertTrue(input().has("audio"))
        recording.add(byteArrayOf(1, 2))
        val answer = async(kotlinx.coroutines.Dispatchers.IO) { live.finish() }
        assertEquals("AQI=", input().getJSONObject("audio").getString("data"))
        assertTrue(input().has("activityEnd"))
        peer.send("""{"serverContent":{"inputTranscription":{"text":"Done."}}}""")
        peer.send("""{"serverContent":{"generationComplete":true}}""")
        assertEquals("Done.", answer.await())
    }

    @Test fun cancellationBeforeSetupSendsNoAudio() = runBlocking {
        accept()
        live.start(this, Recording(ByteArray(3200)))
        live.added()
        assertTrue(frame().has("setup"))
        live.close()
        assertNull(frames.poll(200, TimeUnit.MILLISECONDS))
    }

    @Test fun aDeletedReplayStopsBeforeTheNextChunk() = runBlocking {
        accept()
        var sent = 0
        val answer = async(kotlinx.coroutines.Dispatchers.IO) {
            live.replay(Recording(ByteArray(9600))) { sent++ == 0 }
        }
        acknowledge()
        assertTrue(input().has("activityStart"))
        assertTrue(input().has("audio"))
        assertEquals("", answer.await())
        assertTrue(frames.isEmpty())
    }
}
