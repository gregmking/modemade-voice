package com.gregmking.modemade.voice

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Tells what was said from what Gemini makes up. It is a generative model: given a recording without speech, it can answer like an
 * assistant ("How can I help you?") instead of returning nothing, and it reports no confidence. So this never looks at what a text
 * says, only at whether someone spoke: by the sound, by the words Gemini heard along the way, and by the time there was to say it.
 */
internal object SpeechCheck {
    /**
     * Whether someone speaks in it for about [least] milliseconds, with no more than short pauses. Stops as soon as that is found,
     * so only a recording without it takes a while. The phone's own buzz sounds like a short hum, and only counts with [buzz].
     */
    fun hasSpeech(recording: Recording, least: Int = A_WORD, buzz: Boolean = false): Boolean {
        val detector = SpeechDetector()
        val end = recording.size
        var found = 0
        var pause = 0
        for (start in 0 until end step FRAME) {
            val likely = detector.next(recording.slice(start, minOf(start + FRAME, end)))
            if (likely > LIKELY && (buzz || !recording.shaking(start, start + FRAME))) {
                pause = 0
                if (++found * FRAME_MILLIS >= least) return true
            } else if (++pause > MOST_PAUSE) found = 0 // A few knocks far apart aren't a word.
        }
        return false
    }

    /** Whether anyone can have said [text] in a recording of [millis]. */
    fun fits(text: String, millis: Int) = text.count(Char::isLetterOrDigit) * 1000L <= millis.toLong() * MOST_LETTERS

    private const val FRAME = SpeechDetector.FRAME * 2
    /** What Silero recommends. */
    private const val LIKELY = 0.5f
    private const val FRAME_MILLIS = 32
    /** In milliseconds. Even a short "yes" is over it, and a knock is under it. */
    private const val A_WORD = 90
    /** More than an "um". */
    const val A_FEW_WORDS = 500
    /** In frames: about a quarter of a second. */
    private const val MOST_PAUSE = 8
    /** In a second. Quick speech has about 20. */
    private const val MOST_LETTERS = 45
}

/**
 * The result of [transcribe] for [recording], or nothing when nobody said it. [heardBefore] is whether an earlier connection gave
 * any words. Throws when someone spoke, but the text can't be what they said: the words are still in the recording.
 */
internal suspend fun GeminiTranscriber.checked(recording: Recording, heardBefore: Boolean = false, transcribe: suspend GeminiTranscriber.() -> String): String {
    val text = try {
        transcribe()
    } catch (e: NothingHeard) {
        // Gemini found no words either. If someone spoke for a while, though, something may have gone wrong.
        if (!heardBefore && !withContext(Dispatchers.Default) { SpeechCheck.hasSpeech(recording, SpeechCheck.A_FEW_WORDS) }) return ""
        throw e
    }
    val heard = recognized || heardBefore
    // Punctuation alone isn't speech, unless it was said as a word.
    if (text.isEmpty() || !heard && text.none(Char::isLetterOrDigit)) return ""
    // Two of three must agree, as each can be wrong: a whisper isn't always found in the sound, Gemini can be late with its
    // first words, and Smart mode can write more than was said.
    val fits = SpeechCheck.fits(text, recording.millis)
    if (heard && fits) return text
    val spoken = withContext(Dispatchers.Default) { SpeechCheck.hasSpeech(recording) }
    return when {
        spoken && (heard || fits) -> text
        // About this recording only: the others that wait are fine.
        spoken || heard -> throw GeminiError(422)
        else -> ""
    }
}
