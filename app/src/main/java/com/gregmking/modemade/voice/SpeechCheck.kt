package com.gregmking.modemade.voice

import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Tells what was said from what Gemini makes up. It is a generative model: given a recording without speech, it can answer like an
 * assistant ("How can I help you?") instead of returning nothing. It reports no confidence, so two things of our own are compared
 * with its text: how much of the recording could be a voice, and the words it heard along the way.
 *
 * When in doubt the text is kept, as losing real words is worse.
 */
internal object SpeechCheck {
    /** How long something was heard that could be a voice, in milliseconds. */
    fun voice(recording: Recording): Int {
        val levels = FloatArray(recording.size / FRAME)
        var index = 0
        // A second at a time, as a long recording is large.
        for (start in 0 until levels.size * FRAME step BYTES_PER_SECOND) {
            val pcm = recording.slice(start, minOf(start + BYTES_PER_SECOND, levels.size * FRAME))
            for (at in pcm.indices step FRAME) levels[index++] = level(pcm, at)
        }
        if (levels.isEmpty()) return 0
        // Rooms and microphones differ, so a voice is what stands out from the quietest part. What is loud always counts:
        // someone who never pauses leaves no quiet part.
        val quiet = levels.sortedArray()[levels.size / 10]
        val least = (quiet * STANDS_OUT).coerceIn(FAINT, LOUD)
        return levels.count { it >= least } * FRAME_MILLIS
    }

    /** Whether there is any use in asking for text. Even a short "yes" is well over this. */
    fun mayHaveVoice(recording: Recording) = voice(recording) >= LEAST_VOICE

    /** Around its own average, as some microphones have a constant offset. */
    private fun level(pcm: ByteArray, from: Int): Float {
        var sum = 0.0
        var squares = 0.0
        for (i in from until from + FRAME step 2) {
            val sample = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xff)).toDouble()
            sum += sample
            squares += sample * sample
        }
        val count = FRAME / 2
        val mean = sum / count
        return (sqrt((squares / count - mean * mean).coerceAtLeast(0.0)) / Short.MAX_VALUE).toFloat()
    }

    /** The [text] when it can have been said in [voice] milliseconds, or nothing. [heard] are the words Gemini reported meanwhile. */
    fun spoken(text: String, heard: Set<String>, voice: Int): String {
        if (text.isBlank() || NOTE.matches(text.trim())) return ""
        val letters = text.count(Char::isLetterOrDigit)
        val tooFast = letters * 1000L > voice.toLong() * MOST_LETTERS
        // Punctuation alone isn't speech either, unless it was said as a word.
        if (heard.isEmpty()) return if (letters == 0 || tooFast || isReply(text)) "" else text
        if (tooFast && isReply(text)) return ""
        // There was speech, but this answers it. Trying again can still give the words.
        if (isReply(text) && !confirmed(text, heard)) throw GeminiError(502)
        return text
    }

    fun words(text: String): List<String> = WORD.findAll(text.lowercase().replace('’', '\'')).map { it.value }.toList()

    private fun confirmed(text: String, heard: Set<String>) = words(text).let { all -> all.count { it in heard } * 2 >= all.size }

    /** Whether all of it is what an assistant says to someone who said nothing. One other sentence, and it isn't. */
    fun isReply(text: String): Boolean {
        val sentences = text.lowercase().replace('’', '\'').split(END).map { it.trim(' ', ',', '"', '*') }.filter(String::isNotEmpty)
        val rest = sentences.filterNot { GREETING.matches(it) }
        return rest.isNotEmpty() && rest.all { sentence -> OPENING.replace(sentence, "").let { said -> REPLIES.any { it.matches(said) } } }
    }

    private const val FRAME_MILLIS = 20
    private const val FRAME = BYTES_PER_SECOND / 1000 * FRAME_MILLIS
    /** Below this, as a part of full scale, is a silent room. */
    private const val FAINT = 0.0008f
    private const val LOUD = 0.008f
    private const val STANDS_OUT = 2.5f
    private const val LEAST_VOICE = 100
    /** In a second. Quick speech has about 20, and pauses between sounds aren't counted as voice. */
    private const val MOST_LETTERS = 45

    private val WORD = Regex("[\\p{L}\\p{N}']+")
    private val END = Regex("[.!?…\\n]+")
    /** A remark about the recording rather than words from it, such as "[silence]". */
    private val NOTE = Regex("[\\[(<*](?:\\s|_|no\\b)*(?:speech|audio|sound|silence|silent|inaudible|noise|background|music|blank|empty|unintelligible)(?:[\\s_]+(?:speech|audio|sound|noise|music|silence))*\\s*[\\])>*][.]?",
        RegexOption.IGNORE_CASE)
    private const val HELLO = "(?:hello|hi|hey|sure|okay|ok|certainly|of course|absolutely|great|thanks|thank you|sorry|i'm sorry|i apologize|understood|got it)"
    private val GREETING = Regex("$HELLO(?: there)?")
    private val OPENING = Regex("^(?:$HELLO(?: there)?(?:,| -| –| —)? |but |and |so |it (?:seems|looks|sounds) like )+")
    private val REPLIES = listOf(
        "(?:i'm|i am) (?:here|ready|happy|glad|listening|all ears)(?: and (?:ready|listening|happy))?(?: (?:to|and) (?:assist|help|listen|transcribe|begin|start)\\b.*)?",
        "(?:how|what) (?:can|may|could) i (?:help|assist|do for|transcribe)\\b.*",
        "what would you like (?:me )?to (?:do|say|talk about|discuss|dictate|transcribe|know|write)\\b.*",
        "what (?:can i help|do you need help)\\b.*",
        "please (?:go ahead|start speaking|begin speaking|speak|say something|provide|share|upload|send)\\b.*(?:audio|text|recording|speech|speaking|speak|transcribe|transcription|dictat\\w+|say something|go ahead)\\b.*",
        "please (?:go ahead|speak|say something|(?:start|begin) (?:speaking|talking|dictating))(?: now| when(?:ever)? (?:you're |you are )?ready)?",
        "(?:i|we) (?:can't|cannot|can not|couldn't|could not|didn't|did not|don't|do not|am unable to|was unable to) (?:hear|detect|catch|transcribe|process|understand)\\b.*",
        "(?:i'm|i am) (?:unable to|not able to) (?:hear|detect|transcribe|process|understand)\\b.*",
        "(?:there (?:is|was|'s) |there's |i (?:hear|heard|detect|detected) )?no (?:\\w+ )?(?:speech|audio|sound|spoken words|words)(?: (?:was |is |were )?(?:detected|provided|found|present|heard|in the|to transcribe)\\b.*)?",
        "the (?:audio|recording)(?: \\w+)? (?:is|was|appears|seems|contains|contained|does not|doesn't|did not|didn't)\\b.*\\b(?:silent|silence|empty|blank|speech|words)\\b.*",
        "(?:as an ai|i'm an ai|i am an ai|as a (?:large )?language model|i'm a (?:large )?language model|i am a (?:large )?language model)\\b.*",
        "ready (?:to (?:assist|help|transcribe|listen)|when you are)\\b.*",
        "(?:feel free to|you can) (?:start speaking|begin speaking|ask)\\b.*",
        "is there (?:something|anything)(?: else)? i can (?:help|assist|do)\\b.*",
        "(?:just )?let me know (?:how|what|if|when)\\b.*\\b(?:help|assist|need|ready|like)\\b.*",
    ).map(::Regex)
}

/** The result of [transcribe] for [recording], or nothing when nobody said it. */
internal suspend fun GeminiTranscriber.checked(recording: Recording, transcribe: suspend GeminiTranscriber.() -> String): String {
    suspend fun voice() = withContext(Dispatchers.Default) { SpeechCheck.voice(recording) }
    val text = try {
        transcribe()
    } catch (e: NothingHeard) {
        // Gemini found no words either. With this much sound, though, something may have gone wrong.
        if (voice() < 500) return ""
        throw e
    }
    return if (text.isEmpty()) "" else SpeechCheck.spoken(text, guessed, voice())
}
