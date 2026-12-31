package com.gregmking.modemade.voice

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One press of the action button that is held to talk. */
internal class Press(val key: KeyIdentity) {
    var over = false
}

/**
 * One take, from the first sound to its text: the microphone, the connection, the encrypted checkpoint, and where the text is to
 * go. Main thread only, except where it says otherwise.
 */
internal class RecordingSession(
    parent: CoroutineScope,
    private val settings: Settings,
    endpoint: String,
    private val recovery: RecoveryManager,
    /** Outlives [parent], for what must not be cut short. */
    private val cleanup: CoroutineScope,
    private val host: Host,
    val start: Deferred<Target>,
    /** The press of the action button that lasts as long as the take does. */
    val press: Press? = null,
) {
    interface Host {
        /** Whether this is the take that is being recorded now. */
        fun listening(session: RecordingSession): Boolean
        /** Whether the user can see that the microphone is on, and stop it. */
        fun controllable(): Boolean
        /** For what was recorded [at] that time, by the clock that stands still while the phone sleeps. */
        fun level(value: Float, at: Long)
        /** What was heard so far, to be shown and nothing else. Empty to hide it. */
        fun words(text: String)
        /** Something to know while recording, or null when all is well again. */
        fun notice(session: RecordingSession, text: Int?)
        fun lastMinute()
        /** It can't go on. What there is can be used. */
        fun finish()
        fun timing(event: String)
    }

    val at = System.currentTimeMillis()
    val recording = Recording()
    val jobs = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]))
    private val heard = MutableStateFlow("").takeIf { settings.liveWords }
    val live = LiveConnection(jobs, settings, endpoint, recording, heard = heard?.let { flow -> { text -> flow.value = text } }, timing = host::timing)

    /** Null until recording stops. */
    var stop: Deferred<Target>? = null
        set(value) {
            field = value
            if (value != null) {
                if (!value.open()) draft?.holdRecovery()
                jobs.launch {
                    val target = value.await()
                    if (stop !== value) return@launch
                    if (target.secret) restrict()
                    else if (canKeep()) draft?.releaseRecovery()
                    else dontSave()
                }
            }
        }
    /** Something else than the user ended it. */
    var interrupted = false
    /** Its text is being typed: too late to cancel. */
    var typing = false
    /** Its text went to the field, whether or not that could be confirmed. */
    var dispatched = false
    /** Where the recording is kept, once it couldn't be sent. */
    var saved: java.io.File? = null

    @Volatile var loudest = 0f
        private set
    @Volatile private var inputLost = false
    @Volatile private var lastAudio = SystemClock.elapsedRealtime()
    private var firstSample = true
    private var warned = false
    private var notice: Int? = null
    @Volatile private var restricted = false
    @Volatile private var unsaved = false
    private val historyRevision = settings.historyRevision
    internal var draft: Checkpoint? = null
        private set

    val recorder = Recorder(
        onChunk = { pcm, level ->
            if (firstSample) {
                firstSample = false
                host.timing("first")
            }
            lastAudio = SystemClock.elapsedRealtime()
            loudest = maxOf(loudest, level)
            val at = SystemClock.uptimeMillis()
            recording.add(pcm)
            live.added()
            whileListening {
                host.level(level, at)
                if (recording.seconds >= MAX_SECONDS) {
                    host.finish()
                } else if (!warned && recording.seconds >= MAX_SECONDS - 60) {
                    warned = true
                    host.lastMinute()
                }
            }
        },
        onLost = {
            inputLost = true
            whileListening { interrupted = true; host.finish() }
        },
    )

    private fun whileListening(then: () -> Unit) {
        jobs.launch { if (host.listening(this@RecordingSession)) then() }
    }

    /** Once the microphone is on. */
    fun listening() {
        monitor()
        checkpoint()
        preview()
    }

    /** Not before it is certain that this isn't private, and never again once it is. */
    private fun preview() = jobs.launch {
        if (heard == null || secret()) return@launch
        heard.collect { if (!restricted && host.listening(this@RecordingSession)) host.words(it) }
    }

    private fun monitor() = jobs.launch {
        while (true) {
            delay(1_000)
            if (!host.listening(this@RecordingSession)) break
            if (!host.controllable() || inputLost || SystemClock.elapsedRealtime() - lastAudio > 3_000) {
                interrupted = true
                host.finish()
                break
            }
            val next = when {
                warned -> R.string.minute_left
                live.offline -> R.string.recording_local
                recording.seconds >= 4 && loudest < 0.0005f -> R.string.check_mic
                else -> null
            }
            if (next != notice) host.notice(this@RecordingSession, next)
            notice = next
        }
    }

    private fun checkpoint() = jobs.launch {
        if (!savable()) return@launch
        val checkpoint = withContext(Dispatchers.IO) { recovery.history.checkpoint(at, historyRevision) } ?: return@launch
        if (!canKeep() || !host.listening(this@RecordingSession)) return@launch
        draft = checkpoint
        while (true) {
            delay(5_000)
            if (draft !== checkpoint || !host.listening(this@RecordingSession)) break
            if (!canKeep()) { dontSave(); break }
            val until = recording.size
            if (!withContext(Dispatchers.IO) { checkpoint.append(recording, until) }) break
        }
    }

    /** The field the text is for: without one to start in, the one the cursor is in at the end. */
    suspend fun target() = start.await().let { if (it.spot == Spot.None) stop?.await() ?: it else it }

    /** Whether it is private: nothing of it may be kept, or copied without being asked. */
    suspend fun secret() = restricted || start.await().secret || stop?.await()?.secret == true || restricted

    /** Whether it may be kept at all. */
    suspend fun savable() = canKeep() && !secret() && canKeep()

    private fun canKeep() = settings.saveHistory && settings.historyRevision == historyRevision && !unsaved && !restricted

    fun historyChanged() {
        if (!settings.saveHistory || settings.historyRevision != historyRevision) dontSave()
    }

    /** From here on it is private, whatever field comes next. */
    fun restrict() {
        restricted = true
        if (heard != null) host.words("")
        discardDraft()
    }

    /** The user doesn't want anything saved. That alone doesn't make it private. */
    fun dontSave() {
        unsaved = true
        discardDraft()
    }

    fun discardDraft() {
        val checkpoint = draft ?: return
        checkpoint.retire()
        draft = null
        cleanup.launch { checkpoint.discard() }
    }

    /** Waits for the last words. */
    suspend fun drain() {
        withContext(Dispatchers.IO) { recorder.finish() }
        recording.freeze()
    }

    /**
     * Whether there may be words in it. What Gemini recognized counts, however soft it was. So does a sound during the buzz, as a
     * short word can be said right then: [checked] sorts that out. Once it has drained, on any thread.
     */
    fun mayHaveSpeech() = live.recognized || SpeechCheck.hasSpeech(recording, buzz = true)

    /** Stops recording and sending, but what there is can still be used. */
    fun rest() {
        discardDraft()
        live.close()
        recorder.stop()
        if (stop == null) cleanup.launch { recorder.finish() }
    }

    fun close() {
        rest()
        jobs.cancel()
        start.cancel()
        stop?.cancel()
    }

    /** The service is going away. What is eligible for history is kept whole, and [then] it can be sent by the next one. */
    fun rescue(then: () -> Unit) {
        val checkpoint = draft
        // A checkpoint is not proof that the whole take is still eligible for history.
        // In particular, an unresolved stop target cannot establish that the take is public.
        val eligible = saved == null && canKeep() && start.open() && stop?.open() != false
        if (eligible) {
            checkpoint?.releaseRecovery()
            draft = null // Stays as it is until there is something better.
        }
        close() // Otherwise retire the checkpoint before returning.
        if (!eligible) return
        settings.trouble = Trouble.Interrupted
        cleanup.launch {
            recorder.finish()
            recording.freeze()
            if (canKeep() && mayHaveSpeech() && !recovery.history.rescue(recording, at)) return@launch
            checkpoint?.retire()
            checkpoint?.discard()
            then()
        }
    }

    /** Whether it is certain that this isn't private. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun Deferred<Target>.open() = isCompleted && !isCancelled && !getCompleted().secret
}
