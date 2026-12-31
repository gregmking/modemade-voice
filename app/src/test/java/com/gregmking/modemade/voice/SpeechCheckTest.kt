package com.gregmking.modemade.voice

import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** From src/test/resources. `voice.pcm` is made with `tools/test-voice.py`: vowels, and nobody's voice. */
internal fun sample(name: String): ByteArray = checkNotNull(SpeechCheckTest::class.java.getResourceAsStream("/$name")).use { it.readBytes() }

class SpeechCheckTest {
    private val random = Random(7)
    private val voice = sample("voice.pcm")

    private fun pcm(millis: Int, value: (Int) -> Double) = ByteArray(BYTES_PER_SECOND / 1000 * millis).also { pcm ->
        for (i in pcm.indices step 2) {
            val sample = (value(i / 2) * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767)
            pcm[i] = sample.toByte()
            pcm[i + 1] = (sample shr 8).toByte()
        }
    }

    /** Noise of that level, as a part of full scale. */
    private fun noise(level: Double, millis: Int) = pcm(millis) { random.nextGaussian() * level }
    private fun click() = pcm(30) { random.nextGaussian() * 0.2 * exp(-it / 80.0) }
    private fun buzz() = pcm(100) { 0.1 * sin(2 * PI * 170 * it / SAMPLE_RATE) }
    private fun handling(millis: Int) = pcm(millis) { random.nextGaussian() * 0.03 * sin(it / 900.0) }
    private fun recording(vararg parts: ByteArray) = Recording().apply { parts.forEach(::add) }
    private fun voice(millis: Int, volume: Double = 1.0) = pcm(millis) { ((voice[it * 2 + 1].toInt() shl 8) or (voice[it * 2].toInt() and 0xff)) * volume / 32768 }

    @Test fun `the detector gives what the original gives`() {
        val expected = sample("voice.txt").decodeToString().trim().split("\n").map(String::toFloat)
        val detector = SpeechDetector()
        for ((i, likely) in expected.withIndex()) assertEquals("frame $i", likely, detector.next(voice, i * SpeechDetector.FRAME * 2), 0.001f)
        assertTrue("both answers are in there", expected.any { it < 0.1f } && expected.any { it > 0.9f })
    }

    @Test fun `sound without a voice is no speech, however loud`() {
        assertFalse(SpeechCheck.hasSpeech(Recording()))
        assertFalse(SpeechCheck.hasSpeech(Recording(ByteArray(BYTES_PER_SECOND * 3))))
        for (level in listOf(0.0003, 0.005, 0.05)) assertFalse("$level", SpeechCheck.hasSpeech(recording(noise(level, 4_000))))
        assertFalse("handling", SpeechCheck.hasSpeech(recording(handling(3_000))))
    }

    @Test fun `short sounds far apart don't add up`() {
        val hum = voice(100)
        val parts = List(6) { listOf(hum, noise(0.0005, 1_500)) }.flatten().toTypedArray()
        assertTrue("each can be found", SpeechCheck.hasSpeech(recording(hum, noise(0.0005, 300)), least = 32))
        assertFalse(SpeechCheck.hasSpeech(recording(*parts), least = 300))
    }

    @Test fun `a word during the buzz is worth asking Gemini about`() {
        val recording = Recording().apply { shake(); add(voice(250)) }
        assertFalse(SpeechCheck.hasSpeech(recording))
        assertTrue(SpeechCheck.hasSpeech(recording, buzz = true))
    }

    @Test fun `the start buzz of a saved recording doesn't count either`() {
        val folder = java.nio.file.Files.createTempDirectory("take").toFile()
        val saved = java.io.File(folder, "1.take")
        val vault = Vault { javax.crypto.spec.SecretKeySpec(ByteArray(32), "AES") }
        try {
            recording(voice(500), noise(0.0005, 1_000)).save(saved, vault)
            assertFalse(SpeechCheck.hasSpeech(checkNotNull(Recording.read(saved, vault))))
            recording(voice(2_000)).save(saved, vault)
            assertTrue(SpeechCheck.hasSpeech(checkNotNull(Recording.read(saved, vault))))
        } finally { folder.deleteRecursively() }
    }

    @Test fun `a press with nothing said is no speech`() {
        for (rest in listOf(50, 400, 2_000)) {
            val recording = recording(noise(0.002, 100), click(), noise(0.002, 200))
            recording.shake()
            for (part in listOf(noise(0.002, 60), buzz(), noise(0.002, rest), click())) recording.add(part)
            assertFalse("$rest", SpeechCheck.hasSpeech(recording))
        }
    }

    @Test fun `a voice is found, also a soft or short one, or one over the buzz`() {
        assertTrue(SpeechCheck.hasSpeech(recording(voice(1_000))))
        assertTrue("one word", SpeechCheck.hasSpeech(recording(noise(0.0005, 500), voice(300), noise(0.0005, 300))))
        assertTrue("soft", SpeechCheck.hasSpeech(recording(noise(0.0003, 500), voice(600, 0.05), noise(0.0003, 300))))
        assertTrue("late in a long one", SpeechCheck.hasSpeech(recording(noise(0.0005, 20_000), voice(500))))
        val during = recording(noise(0.0005, 300)).apply { shake(); add(voice(600)) }
        assertTrue("over the buzz", SpeechCheck.hasSpeech(during))
    }

    @Test fun `what anyone can say in that time`() {
        assertTrue(SpeechCheck.fits("Yes, of course.", 700))
        assertTrue(SpeechCheck.fits("你好，明天见。", 900))
        assertFalse(SpeechCheck.fits("Please provide the text you would like me to edit or continue.", 1_000))
        assertTrue(SpeechCheck.fits("Please provide the text you would like me to edit or continue.", 3_000))
    }
}
