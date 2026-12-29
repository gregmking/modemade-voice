package com.gregmking.modemade.voice

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechCheckTest {
    private val random = Random(7)

    /** Noise of that level, as a part of full scale. */
    private fun sound(level: Double, millis: Int, offset: Int = 0) = ByteArray(BYTES_PER_SECOND / 1000 * millis).also { pcm ->
        for (i in pcm.indices step 2) {
            val sample = (random.nextGaussian() * level * Short.MAX_VALUE + offset).toInt().coerceIn(-32768, 32767)
            pcm[i] = sample.toByte()
            pcm[i + 1] = (sample shr 8).toByte()
        }
    }

    private fun recording(vararg parts: ByteArray) = Recording().apply { parts.forEach(::add) }

    private fun heard(guess: String) = SpeechCheck.trace(guess).toSet()

    @Test fun `a room without a voice has none`() {
        assertFalse(SpeechCheck.mayHaveVoice(Recording()))
        assertFalse(SpeechCheck.mayHaveVoice(Recording(ByteArray(BYTES_PER_SECOND * 3))))
        for (level in listOf(0.0002, 0.0006, 0.002, 0.005))
            assertFalse("$level", SpeechCheck.mayHaveVoice(recording(sound(level, 5_000))))
        assertFalse("a microphone with an offset", SpeechCheck.mayHaveVoice(recording(sound(0.0003, 5_000, offset = 900))))
        assertFalse("a tap on the phone", SpeechCheck.mayHaveVoice(recording(sound(0.0003, 2_000), sound(0.05, 60), sound(0.0003, 2_000))))
    }

    @Test fun `an offset is no sound`() {
        assertEquals(0f, level(ByteArray(3200) { if (it % 2 == 0) 0 else 20 }), 0.0001f)
        assertEquals(0f, level(ByteArray(0)))
        assertEquals(0.01f, level(sound(0.01, 100, offset = 3000)), 0.001f)
    }

    @Test fun `a voice is found, also a soft or short one`() {
        assertTrue("whispered", SpeechCheck.mayHaveVoice(recording(sound(0.0003, 2_000), sound(0.0015, 600), sound(0.0003, 2_000))))
        assertTrue("one word", SpeechCheck.mayHaveVoice(recording(sound(0.0003, 1_000), sound(0.01, 200), sound(0.0003, 500))))
        assertTrue("in a noisy room", SpeechCheck.mayHaveVoice(recording(sound(0.003, 2_000), sound(0.02, 800))))
        assertTrue("without a pause", SpeechCheck.mayHaveVoice(recording(sound(0.03, 4_000))))
        val long = recording(sound(0.0003, 59_990), sound(0.02, 300), sound(0.0003, 20_000))
        assertTrue("late in a long one", SpeechCheck.mayHaveVoice(long))
        assertEquals(300f, SpeechCheck.voice(long).toFloat(), 40f)
    }

    private val replies = listOf(
        "I'm ready to assist. What can I help you with?",
        "I’m ready to help! How can I assist you today?",
        "Hello! How can I help you today?",
        "Hi there, I'm here to help. What would you like to do?",
        "Okay, I'm ready. Please provide the audio you would like me to transcribe.",
        "I'm sorry, I can't hear anything.",
        "It seems like there is no speech in the audio.",
        "No speech detected.",
        "The audio is silent.",
        "Please start speaking.",
        "As an AI language model, I cannot hear audio.",
    )

    @Test fun `what an assistant says to silence is not text`() {
        for (reply in replies) {
            assertTrue(reply, SpeechCheck.isReply(reply))
            // However loud the room was.
            assertEquals(reply, "", SpeechCheck.spoken(reply, emptySet(), 10_000))
        }
        val reply = replies.first()
        assertEquals("nobody can say it that fast", "", SpeechCheck.spoken(reply, heard(reply), 120))
    }

    @Test fun `the same words are kept when they were said`() {
        for (reply in replies) assertEquals(reply, SpeechCheck.spoken(reply, heard(reply), 3_000))
    }

    @Test fun `an answer to what was said can be tried again`() {
        val error = assertThrows(GeminiError::class.java) { SpeechCheck.spoken(replies.first(), heard("buy milk and eggs on the way home"), 3_000) }
        assertEquals("about this recording only, so that the others are still sent", 422, error.code)
    }

    @Test fun `a long dictation doesn't confirm a reply with its common words`() {
        val heard = heard("I asked how you got there and whether we can go to the shop to help them, what a day, with you in it")
        assertThrows(GeminiError::class.java) { SpeechCheck.spoken("How can I help you?", heard, 60_000) }
        assertThrows(GeminiError::class.java) { SpeechCheck.spoken("[silence]", heard, 60_000) }
    }

    @Test fun `a reply that was said is kept when the guesses lag behind or have more`() {
        val text = "How can I help you?"
        for (guess in listOf("how", "how can", "um how can I uh help you")) assertEquals(guess, text, SpeechCheck.spoken(text, heard(guess), 1_500))
        assertThrows(GeminiError::class.java) { SpeechCheck.spoken(text, heard("you"), 1_500) }
    }

    @Test fun `ordinary dictation is never a reply`() {
        for (text in listOf(
            "Hello", "Okay, thanks.", "Sure!", "Yes.", "I'm ready to leave.", "I'm here.", "I'm ready.", "Okay, I'm listening.", "I don't understand.", "I can't hear you.",
            "Please go ahead.", "I'm happy to help.", "What would you like to do?", "Let me know if you need help.", "No words.", "How can I get there?",
            "Hi Anna, how can I help you with the move? I have a van on Saturday.", "Please send me the invoice.",
            "Let me know when you arrive.", "I didn't understand why it closed so early. The shop was full.",
            "The audio in the video is too loud.", "What would you like for dinner?", "There is no milk left.",
        )) {
            assertFalse(text, SpeechCheck.isReply(text))
            assertEquals(text, SpeechCheck.spoken(text, emptySet(), 4_000))
        }
        assertEquals("Yes.", SpeechCheck.spoken("Yes.", emptySet(), 160))
    }

    @Test fun `more than was said, notes and bare punctuation are nothing`() {
        assertEquals("", SpeechCheck.spoken("Thank you for watching this video.", emptySet(), 120))
        for (note in listOf("[silence]", "(no speech)", "[ Inaudible ]", "*background noise*", "[BLANK_AUDIO]", "<no speech>"))
            assertEquals(note, "", SpeechCheck.spoken(note, emptySet(), 5_000))
        assertEquals("", SpeechCheck.spoken("...", emptySet(), 5_000))
        assertEquals("", SpeechCheck.spoken(" \n", setOf("um"), 5_000))
        assertEquals("[silence]", "", SpeechCheck.spoken("[silence]", heard("silence"), 5_000))
        assertEquals("(music)", SpeechCheck.spoken("(music)", heard("open parenthesis music close parenthesis"), 2_000))
        val soft = "Meet me at the station at six."
        assertEquals("a soft voice in a loud room", soft, SpeechCheck.spoken(soft, emptySet(), 500))
        assertEquals("said as a word", "?", SpeechCheck.spoken("?", setOf("question", "mark"), 900))
        assertEquals("(no)", SpeechCheck.spoken("(no)", setOf("no"), 900))
        assertEquals("你好，明天见。", SpeechCheck.spoken("你好，明天见。", emptySet(), 900))
    }
}
