package com.gregmking.modemade.voice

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
            for (at in pcm.indices step FRAME) levels[index++] = level(pcm, at, at + FRAME)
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

    /**
     * The [text] when it can have been said in [voice] milliseconds of a recording of [length], or nothing. [heard] is the [trace]
     * of what Gemini reported meanwhile. Throws when something else was said: the words are still in the recording.
     */
    fun spoken(text: String, heard: Set<String>, voice: Int, length: Int): String {
        if (text.isBlank()) return ""
        val note = NOTE.matches(text.trim())
        // With little sound, nobody talks this fast. With more of it, a soft voice in a loud room isn't counted in full.
        val letters = text.count(Char::isLetterOrDigit)
        val tooFast = voice < HARDLY_ANY && letters * 1000L > voice.toLong() * MOST_LETTERS
        // Nor does it fit in the recording, however loud that is. A button, the buzz and a hand on the phone can sound like a voice.
        val tooLong = letters * 1000L > length.toLong() * MOST_LETTERS
        // Punctuation alone isn't speech either, unless it was said as a word.
        if (heard.isEmpty()) return if (note || letters == 0 || tooFast || tooLong || isReply(text)) "" else text
        if (note) {
            val inside = words(text)
            // "Open bracket, music" is dictated. The note by itself isn't.
            if (heard.none { ' ' !in it && it !in inside }) return ""
            if (inside.all { it in heard }) return text
        } else {
            if (!isReply(text)) return text
            if (tooFast) return ""
            if (!tooLong && confirmed(text, heard)) return text
        }
        // About this recording only: the others that wait are fine.
        throw GeminiError(422)
    }

    fun words(text: String): List<String> = WORD.findAll(text.lowercase().replace('’', '\'')).map { it.value }.toList()

    /** The words of a guess, and each two that follow each other. A long dictation has most common words, but not in that order. */
    fun trace(guess: String): List<String> = words(guess).let { it + pairs(it) }

    private fun pairs(words: List<String>) = words.zipWithNext { one, next -> "$one $next" }

    private fun confirmed(text: String, heard: Set<String>): Boolean {
        val said = words(text)
        // The guesses can lag behind, and have only the beginning.
        val single = heard.filter { ' ' !in it }.toSet()
        if (said.distinct().take(single.size).toSet() == single) return true
        val pairs = pairs(said)
        return pairs.isNotEmpty() && pairs.count { it in heard } * 2 >= pairs.size
    }

    /** Whether all of it is what an assistant says to someone who said nothing. One other sentence, and it isn't. */
    fun isReply(text: String): Boolean {
        val sentences = text.lowercase().replace('’', '\'').split(END).map { it.trim(' ', ',', '"', '*') }.filter(String::isNotEmpty)
            .filterNot { GREETING.matches(it) }.map { OPENING.replace(it, "") }
        // What people say to each other as well only counts beside something that they don't.
        return sentences.all { said -> (REPLIES + ORDINARY).any { it.matches(said) } } &&
            sentences.any { said -> ORDINARY.none { it.matches(said) } }
    }

    private const val FRAME_MILLIS = 20
    private const val FRAME = BYTES_PER_SECOND / 1000 * FRAME_MILLIS
    /** Below this, as a part of full scale, is a silent room. */
    private const val FAINT = 0.0008f
    private const val LOUD = 0.008f
    private const val STANDS_OUT = 2.5f
    private const val LEAST_VOICE = 100
    /** Under this much, in milliseconds, it may have been a few taps or knocks. */
    const val HARDLY_ANY = 500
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
        // As if it were asked to edit something, which is what Smart mode can do.
        "(?:(?:i|we) (?:don't|do not) (?:have|see) (?:any|a|the)|(?:there is|there's|i have|i see) no) (?:\\w+ )?(?:text|transcript|content|context)(?: here)? (?:to|for me to) (?:work with|edit|continue|format|rewrite|correct|transcribe)\\b.*",
        "ready (?:to (?:assist|help|transcribe|listen)|when you are)\\b.*",
        "(?:feel free to|you can) (?:start speaking|begin speaking|ask)\\b.*",
        "is there (?:something|anything)(?: else)? i can (?:help|assist|do)\\b.*",
        "(?:just )?let me know (?:how|what|if|when)\\b.*\\b(?:help|assist|need|ready|like)\\b.*",
    ).map(::Regex)
    /** Replies that are just as likely to be dictated, as in a chat. */
    private val ORDINARY = listOf(
        "(?:i'm|i am) (?:here|ready|happy|glad|listening|all ears)(?: and (?:ready|listening|happy))?",
        "(?:i'm|i am) (?:(?:happy|glad) to help|ready to (?:begin|start))\\b.*",
        "ready (?:when you are|to help)\\b.*",
        "what would you like (?:me )?to (?:do|say|talk about|discuss|know|write)\\b.*",
        "please (?:go ahead|speak|say something)(?: now| when(?:ever)? (?:you're |you are )?ready)?",
        "please (?:send|share)\\b.*",
        "(?:i|we) (?:can't|cannot|can not|couldn't|could not|didn't|did not|don't|do not) (?:hear|catch|process|understand)\\b(?! any| (?:the |your )?(?:audio|speech|recording)).*",
        "(?:there (?:is|was) |there's )?no (?:audio|sound|words)",
        "(?:i|we) (?:don't|do not) (?:have|see) (?:any|a|the) (?:\\w+ )?(?:text|audio|recording|transcript|content|context)",
        "you can ask\\b.*",
        "(?:just )?let me know\\b.*",
    ).map(::Regex)
}

/** The result of [transcribe] for [recording], or nothing when nobody said it. */
internal suspend fun GeminiTranscriber.checked(recording: Recording, transcribe: suspend GeminiTranscriber.() -> String): String {
    suspend fun voice() = withContext(Dispatchers.Default) { SpeechCheck.voice(recording) }
    val text = try {
        transcribe()
    } catch (e: NothingHeard) {
        // Gemini found no words either. With this much sound, though, something may have gone wrong.
        if (voice() < SpeechCheck.HARDLY_ANY) return ""
        throw e
    }
    return if (text.isEmpty()) "" else SpeechCheck.spoken(text, guessed, voice(), recording.millis)
}
