package com.gregmking.modemade.voice

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Tells what was said from what Gemini makes up. It is a generative model: given a recording without speech, it can answer like an
 * assistant ("How can I help you?") instead of returning nothing, and it reports no confidence. So this never looks at what a text
 * says, only at whether someone spoke: by the sound, by the words Gemini heard along the way, and by the time there was to say it.
 */
internal object SpeechCheck {
    /** Whether someone speaks in it. Stops at the first few sounds of a voice, so only a recording without one takes a while. */
    fun hasSpeech(recording: Recording): Boolean {
        val detector = SpeechDetector()
        val end = recording.size
        var found = 0
        for (start in 0 until end step FRAME) {
            val likely = detector.next(recording.slice(start, minOf(start + FRAME, end)))
            // The phone's own buzz sounds like a short hum.
            if (likely > LIKELY && !recording.shaking(start, start + FRAME) && ++found >= LEAST) return true
        }
        return false
    }

    /** Whether anyone can have said [text] in a recording of [millis]. */
    fun fits(text: String, millis: Int) = text.count(Char::isLetterOrDigit) * 1000L <= millis.toLong() * MOST_LETTERS

    private const val FRAME = SpeechDetector.FRAME * 2
    /** What Silero recommends. */
    private const val LIKELY = 0.5f
    /** About a tenth of a second. Even a short "yes" is over it, and a knock is under it. */
    private const val LEAST = 3
    /** In a second. Quick speech has about 20. */
    private const val MOST_LETTERS = 45
}

/** The result of [transcribe] for [recording], or nothing when nobody said it. */
internal suspend fun GeminiTranscriber.checked(recording: Recording, transcribe: suspend GeminiTranscriber.() -> String): String {
    suspend fun spoken() = withContext(Dispatchers.Default) { SpeechCheck.hasSpeech(recording) }
    val text = try {
        transcribe()
    } catch (e: NothingHeard) {
        // Gemini found no words either. If someone spoke, though, something may have gone wrong.
        if (!spoken()) return ""
        throw e
    }
    if (text.isEmpty()) return ""
    // Two of three must agree, as each can be wrong: a whisper isn't always found in the sound, Gemini can be late with its
    // first words, and Smart mode can write more than was said.
    val fits = SpeechCheck.fits(text, recording.millis)
    return if (recognized && fits || (recognized || fits) && spoken()) text else ""
}
