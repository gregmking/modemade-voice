package com.gregmking.modemade.voice

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.InputMethod
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.EditorInfo
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android's side of dictation, and the one place that decides what happens next. The [keyboard] button, the [pill], and every other
 * way to start lead here. A [take] records and sends, [delivery] types, and [recovery] keeps what couldn't be sent.
 */
class DictationService : AccessibilityService() {
    internal enum class State { Idle, Starting, Listening, Finishing, Failed }

    private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    /** Music and the like pause for as long as this is held. */
    private val hush = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setOnAudioFocusChangeListener(::onAudioFocus).build()

    internal fun onAudioFocus(change: Int) {
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            scope.launch {
                take?.interrupted = true
                stopTake()
            }
        }
    }

    private lateinit var settings: Settings
    /** For the tests, which have a server of their own. */
    internal var endpoint = GeminiTranscriber.ENDPOINT
    private lateinit var keyboard: KeyboardController
    internal lateinit var pill: Pill
        private set
    internal lateinit var recovery: RecoveryManager
        private set
    internal val delivery = TranscriptDelivery(this, scope, ::awake, ::timing)
    private var pillDisplay = Display.DEFAULT_DISPLAY

    // Debug builds only. No package names, editor content, identifiers, or audio.
    private fun timing(event: String) {
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            Log.d("VoiceTiming", "${SystemClock.elapsedRealtime()} $event")
        }
    }

    internal var state = State.Idle
        private set(value) {
            field = value
            timing("state $value")
            if (::keyboard.isInitialized) showState()
            recordingState.value = value == State.Starting || value == State.Listening
            sinceState.value = if (value == State.Listening) SystemClock.elapsedRealtime() else null
        }
    /** The button that starts dictation, while it is down. */
    private var press: Press? = null
    private var actionKey: KeyIdentity? = null
    internal var take: RecordingSession? = null
        private set
    private var work: Job? = null
    /** Puts the pill away once there has been time to see it. */
    private var hold: Job? = null
    private var canceled: RecordingSession? = null
    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scope.launch { recovery.connected() }
        }
    }

    /** All that doesn't need Android to have connected the service. */
    internal fun assemble() {
        settings = Settings(this)
        recovery = RecoveryManager(this, scope, settings, endpoint, idle = { state == State.Idle }, sendingState, onNews = ::tellNews)
        createPill(this)
        keyboard = KeyboardController(this, scope, onKeyboard)
        showState()
    }

    override fun onServiceConnected() {
        assemble()
        // After an update nobody may open the app for a long time.
        SearchRecognizer.offer(this, settings.hasKey)
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), RECEIVER_NOT_EXPORTED)
        scope.launch {
            var known = settings.sealedKey to settings.saveHistory
            settings.changes.collect {
                val now = settings.sealedKey to settings.saveHistory
                take?.historyChanged()
                // Those that wait may only have been waiting for this.
                if (now != known) if (settings.saveHistory) recovery.restart() else recovery.pause()
                known = now
                keyboard.schedule()
                filterKeys()
            }
        }
        scope.launch { KeyEar.listening.collect { filterKeys() } }
        running = this
        connectionState.value = true
        // Also right away: they may still show a take that ended with the app.
        scope.launch { combine(recordingState, sinceState) { on, since -> on to since }.collect { showElsewhere() } }
        recovery.open()
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(network)
        keyboard.start()
    }

    override fun onCreateInputMethod(): InputMethod = object : InputMethod(this) {
        override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
            super.onStartInput(attribute, restarting)
            delivery.focus(attribute)
            if (state == State.Listening || state == State.Starting) {
                when (Spot.of(attribute)) {
                    Spot.Private, Spot.Unknown -> take?.restrict()
                    // Nothing was said in here yet, so what there is can still be used elsewhere.
                    Spot.Password -> if (state == State.Listening) finish(stop = take?.start) else {
                        end()
                        refuse()
                    }
                    else -> Unit
                }
            }
            if (::keyboard.isInitialized) keyboard.update()
        }

        override fun onUpdateSelection(oldStart: Int, oldEnd: Int, start: Int, end: Int, composingStart: Int, composingEnd: Int) {
            super.onUpdateSelection(oldStart, oldEnd, start, end, composingStart, composingEnd)
            delivery.editor.update(oldStart != start || oldEnd != end, composingStart >= 0 && composingEnd > composingStart)
        }

        override fun onFinishInput() {
            super.onFinishInput()
            delivery.blur()
            if (::keyboard.isInitialized) keyboard.unavailable()
        }
    }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            keyboard.unavailable()
            stopTake()
            pill.refresh()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName != packageName || event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            if (::keyboard.isInitialized) keyboard.schedule()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!::keyboard.isInitialized) return
        pill.refresh()
        keyboard.configure(newConfig)
    }

    override fun onInterrupt() {
        if (!::keyboard.isInitialized) return
        keyboard.unavailable()
        stopTake()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun disconnect() {
        if (running !== this) return
        running = null
        connectionState.value = false
        recordingState.value = false
        sinceState.value = null
        sendingState.value = null
        showElsewhere()
        unregisterReceiver(screenOff)
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(network)
        scope.cancel()
        stopListening()
        canceled?.close()
        // Unless there is another service by then, the next one sends it.
        take?.rescue { running?.run { scope.launch { recovery.wake() } } }
        keyboard.release()
        pill.release()
    }

    private fun showElsewhere() {
        DictateWidget.show(this)
        DictateTile.show(this)
    }

    /** Android only passes keys on while there is one to wait for. */
    private fun filterKeys() {
        actionKey = settings.actionKey
        val info = serviceInfo ?: return
        val flag = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        val flags = if (actionKey != null || KeyEar.listening.value) info.flags or flag else info.flags and flag.inv()
        if (flags != info.flags) serviceInfo = info.apply { this.flags = flags }
    }

    /** Every key on the phone comes by here. Only the chosen one is looked at any further, and none is written down. */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        val key = KeyIdentity.of(event)
        val down = event.action == KeyEvent.ACTION_DOWN
        if (KeyEar.listening.value) {
            if (!key.usable(event.isPrintingKey, event.device?.isExternal != false)) return false
            if (!down) KeyEar.heard.value = Heard(key, event.eventTime - event.downTime)
            else if (event.repeatCount == 0) KeyEar.heard.value = Heard(key)
            return true
        }
        val current = press
        if (!down) {
            if (current?.key != key) return false
            press = null
            letGo(current, event.eventTime - event.downTime, event.isCanceled)
            return true
        }
        if (key != actionKey) return false
        if (event.repeatCount > 0) return current != null
        if (!awake()) return false
        // It never came up, as far as anyone told: this press is the end of that one.
        if (current != null) letGo(current, HOLD, canceled = false)
        val new = Press(key)
        press = new
        if (!settings.actionHold) toggle()
        else if (current == null || state == State.Idle) when (state) {
            State.Idle -> begin(new)
            // What couldn't be sent is saved, or else trying again is all there is.
            State.Failed -> if (take?.saved != null) { end(); begin(new) } else retry()
            State.Starting, State.Listening, State.Finishing -> Unit
        }
        return true
    }

    /** Only ends the take that this press started, unless something else already did. */
    private fun letGo(press: Press, held: Long, canceled: Boolean) {
        press.over = true
        if (take?.press !== press) return
        when (state) {
            State.Starting -> end()
            State.Listening -> if (canceled) dismiss() else if (held < HOLD) end() else finish()
            else -> Unit
        }
    }

    /** Nothing is recorded on a locked phone or with the screen off. */
    private fun awake() = !getSystemService(KeyguardManager::class.java).isDeviceLocked &&
        getSystemService(android.os.PowerManager::class.java).isInteractive

    /** Whatever the take was started with. What was said so far is used. */
    private fun stopTake() {
        when (state) {
            State.Starting -> { work?.cancel(); end() }
            State.Listening -> finish()
            else -> Unit
        }
    }

    /** Whatever else it was showing is gone: this is for a new screen. */
    private fun createPill(context: Context) {
        pill = Pill(this, context, ::awake).apply {
            onFinish = { if (state == State.Listening) finish() }
            onCancel = ::dismiss
            roomy = settings.liveWords
        }
        when (state) {
            State.Idle -> Unit
            State.Starting -> pill.starting(take?.press?.over == false, settings.verbatim)
            State.Listening -> { pill.starting(exact = settings.verbatim); showListening(take?.press?.over == false) }
            State.Finishing -> pill.working()
            State.Failed -> pill.failed(::retry, ::dismiss, take?.saved != null)
        }
    }

    private fun showListening(held: Boolean) = pill.listening(held, settings.verbatim)

    private fun showState() {
        keyboard.mode = when (state) {
            State.Idle -> KeyboardBar.Mode.Ready
            State.Starting -> KeyboardBar.Mode.Starting
            State.Listening -> KeyboardBar.Mode.Listening
            State.Finishing -> KeyboardBar.Mode.Working
            State.Failed -> KeyboardBar.Mode.Failed
        }
    }

    /** From the pill, or from the keyboard's button while there is no pill. */
    private fun buzz(kind: Int = HapticFeedbackConstants.CONFIRM) {
        pill.unsettle()
        take?.recording?.shake()
        if (!pill.haptic(kind)) keyboard.haptic(kind)
    }

    private val onKeyboard = object : KeyboardController.Host {
        // The pill, which shows that the microphone is on, isn't there on a locked phone.
        override fun beforeLook() { if (!awake()) stopTake() }
        override fun eligible() = delivery.eligible
        override fun onTap() = pressed()
        override var exact
            get() = settings.verbatim
            set(value) { settings.verbatim = value }
        override fun onSettled() = tellNews()
        override fun timing(event: String) = this@DictationService.timing(event)
        override fun onDisplay(context: Context, id: Int) {
            if (pillDisplay == id) return
            pill.release()
            createPill(if (id == Display.DEFAULT_DISPLAY) this@DictationService else context)
            pillDisplay = id
        }
    }

    private val onRecording = object : RecordingSession.Host {
        override fun listening(session: RecordingSession) = take === session && state == State.Listening
        override fun controllable() = pill.visible && awake()
        override fun level(value: Float, at: Long) = pill.level(value, at)
        override fun words(text: String) = pill.words(text)
        override fun lastMinute() = buzz()
        override fun finish() = this@DictationService.finish()
        override fun timing(event: String) = this@DictationService.timing(event)
        override fun notice(session: RecordingSession, text: Int?) {
            val held = session.press != null
            if (text == null) showListening(held) else pill.recordingNotice(text, held)
        }
    }

    private fun pressed() {
        if (!keyboard.visible || !delivery.eligible) return keyboard.unavailable()
        if (!delivery.connected) return
        toggle()
    }

    /** One tap, wherever it comes from. */
    internal fun toggle() {
        when (state) {
            State.Idle -> begin()
            State.Listening -> finish()
            State.Failed -> retry()
            State.Starting, State.Finishing -> Unit
        }
    }

    private fun begin(press: Press? = null) {
        if (!awake()) return
        if (delivery.eligible) return start(press)
        scope.launch {
            val spot = delivery.here()
            if (state != State.Idle || press?.over == true) return@launch
            if (spot.refused) refuse() else start(press)
        }
    }

    /** The caller has made sure that recording is allowed here. */
    private fun start(press: Press? = null) {
        if (!settings.hasKey || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        canceled?.close()
        canceled = null
        work?.cancel()
        hold?.cancel()
        state = State.Starting
        pill.roomy = settings.liveWords
        pill.starting(held = press != null, exact = settings.verbatim) // Before the microphone: Android wants to see that the app is in use.
        val pressed = SystemClock.elapsedRealtime()
        val new = RecordingSession(scope, settings, endpoint, recovery, cleanup, onRecording, delivery.note(), press)
        take = new
        new.jobs.launch {
            delay(800)
            if (take === new && state == State.Starting) pill.startingSlowly(held = press != null)
            delay(3_200)
            if (take === new && state == State.Starting) {
                end()
                problem(Trouble.NoStart)
            }
        }
        MicService.start(this, finish = {
            if (take === new) when (state) {
                State.Listening -> finish()
                State.Starting -> end()
                else -> Unit
            }
        }) { failure ->
            if (take !== new || state != State.Starting) return@start
            if (!pill.attached) {
                end()
                problem(Trouble.NoControl)
                return@start
            }
            new.jobs.launch {
                if (failure == null) audio.requestAudioFocus(hush)
                if (failure != null || !withContext(Dispatchers.IO) { new.recorder.start() }) {
                    end()
                    problem(failure ?: Trouble.NoStart)
                    return@launch
                }
                state = State.Listening
                showListening(held = press != null)
                new.listening()
                val listening = SystemClock.elapsedRealtime()
                Log.i(TAG, "Listening after ${SystemClock.elapsedRealtime() - pressed} ms")
                // A press too short to talk isn't worth a buzz. Whoever talks at once is seen first, as the buzz holds the meter still.
                if (press != null) delay(maxOf(pressed + HOLD, listening + SEEN) - SystemClock.elapsedRealtime())
                if (state == State.Listening) buzz()
            }
        }
    }

    /** The text goes where the cursor is now, unless it was to [stop] somewhere else. */
    private fun finish(stop: Deferred<Target>? = null) {
        val current = take ?: return
        current.recorder.stop()
        current.stop = stop ?: delivery.note() // Before anything else: a tap from here on doesn't change where the text goes.
        state = State.Finishing
        pill.working()
        work = scope.launch {
            current.drain()
            timing("drained")
            stopListening()
            if (current.loudest == 0f) {
                end()
                problem(if (current.interrupted) Trouble.NoStart else Trouble.Silence)
                return@launch
            }
            if (!endQuiet(current)) transcribe(current, live = true)
        }
    }

    /** Without a voice, Gemini would make something up. This ends the same way as only words like "um". */
    private suspend fun endQuiet(current: RecordingSession): Boolean {
        if (withContext(Dispatchers.Default) { current.mayHaveSpeech() }) return false
        timing("quiet")
        // Nothing was sent, so what kept others from being sent still does.
        deliver(current, "", settings.trouble?.takeIf { it.sending })
        return true
    }

    private fun retry() {
        val current = take ?: return
        hold?.cancel()
        state = State.Finishing
        pill.working()
        work = scope.launch { transcribe(current) }
    }

    private suspend fun transcribe(current: RecordingSession, live: Boolean = false) {
        current.jobs.launch {
            delay(1_200)
            if (take === current && state == State.Finishing && !current.typing) pill.processing()
        }
        val text = try {
            if (live) current.live.finish() else recovery.replay(current.recording, current.saved)
        } catch (e: IOException) {
            Log.w(TAG, "Transcription failed: ${e.javaClass.simpleName}")
            // It is kept until it goes through or is deleted, even if Android stops the app meanwhile.
            val memoryOnly = !current.savable()
            val saved = current.saved ?: if (memoryOnly) null else recovery.keep(current.recording, current.at)
            if (saved != null) current.discardDraft()
            state = State.Failed
            current.saved = saved
            settings.trouble = when {
                saved != null -> Trouble.of(e)
                memoryOnly -> Trouble.Private
                else -> Trouble.NoRoom
            }
            pill.failed(::retry, ::dismiss, saved != null)
            // Without room to save it, it stays until the user decides.
            if (saved != null) after(TIME_TO_CHOOSE) { end() }
            else if (memoryOnly) after(30_000) { end() }
            return
        }
        deliver(current, text)
    }

    /** With the [trouble] that is left after it. */
    internal suspend fun deliver(current: RecordingSession, transcript: String, trouble: Trouble? = null) {
        timing("transcript")
        val start = current.start.await()
        val stop = current.stop?.await() ?: start
        val target = current.target()
        val place = target.place
        val secret = current.secret()
        val text = place.constrain(transcript)
        settings.trouble = if (current.interrupted) Trouble.Interrupted else trouble
        if (current.savable() && transcript.isNotBlank()) recovery.record(current.at, text, current.saved)
        current.typing = true
        val now = if (text.isEmpty()) Spot.None else delivery.here()
        fun outcome(unchanged: Boolean) = decide(start.spot, stop.spot, now, unchanged, settings.autoCopy && !secret)
        var outcome = outcome(delivery.unchanged(target))
        val inserted = text.isNotEmpty() && outcome == Outcome.Insert && delivery.insert(target, text) { current.dispatched = true }
        // The field turned out to have changed after all.
        if (outcome == Outcome.Insert && !inserted) outcome = outcome(false)
        timing(when {
            inserted -> "confirmed"
            current.dispatched -> "unconfirmed"
            else -> "withheld"
        })
        if (transcript.isBlank()) current.saved?.let { recovery.drop(it) }
        end()
        when {
            // Nothing was heard, or only words like "um".
            text.isEmpty() -> Unit
            inserted -> buzz()
            // It may well be there. Copied by itself, it would look as if it weren't.
            current.dispatched -> offerCopy(text)
            outcome == Outcome.Refuse -> {
                // Said elsewhere, it can be copied once the cursor has left the password field.
                if (!start.spot.refused && !stop.spot.refused) recovery.news = text
                refuse()
            }
            // Nobody would see it happen.
            !awake() -> if (!secret) recovery.news = text
            outcome == Outcome.Copy -> copyNow(text)
            else -> offerCopy(text)
        }
    }

    /** Once there is a keyboard to show it on, and nothing else to show. */
    private fun tellNews() {
        val text = recovery.news ?: return
        if (state != State.Idle || !keyboard.visible || hold?.isActive == true) return
        recovery.news = null
        offerCopy(text)
    }

    /** The cross beside the pill, and a tap on one that has nothing more to give. */
    private fun dismiss() {
        val current = take
        when {
            current?.typing == true -> Unit
            state == State.Failed || current?.saved != null -> {
                work?.cancel()
                // Without room to save it, this is where it goes.
                end()
            }
            // Long enough to regret.
            current != null && current.recording.seconds >= 2 -> {
                work?.cancel()
                current.rest()
                canceled = current
                take = null
                end()
                val forget = {
                    canceled = null
                    current.close()
                    putAway()
                }
                pill.canceled(undo = { goOnWith(current) }, dismiss = forget)
                after(TIME_TO_CHOOSE) {
                    canceled = null
                    current.close()
                    pill.idle()
                }
            }
            else -> {
                work?.cancel()
                end()
            }
        }
    }

    /** A take that was cancelled is used after all. */
    private fun goOnWith(current: RecordingSession) {
        hold?.cancel()
        canceled = null
        take = current
        if (current.stop == null) current.stop = delivery.note()
        state = State.Finishing
        pill.working()
        work = scope.launch {
            current.drain()
            timing("drained")
            if (!endQuiet(current)) transcribe(current)
        }
    }

    private fun stopListening() {
        MicService.stop(this)
        audio.abandonAudioFocusRequest(hush)
    }

    /** The button is free again. What was saved is sent when it can be. */
    internal fun end() {
        stopListening()
        hold?.cancel()
        take?.close()
        take = null
        state = State.Idle
        if (running === this) recovery.wake()
        pill.idle()
        keyboard.update()
    }

    private fun putAway() {
        hold?.cancel()
        pill.idle()
    }

    private fun offerCopy(text: String) {
        pill.offerCopy(copy = { copyNow(text) }, dismiss = ::putAway)
        after(TIME_TO_PASTE, pill::idle)
    }

    private fun copyNow(text: String) {
        if (!copy(text)) {
            buzz(HapticFeedbackConstants.REJECT)
            return offerCopy(text)
        }
        buzz()
        pill.copied(::putAway)
        after(900, pill::idle)
    }

    /** Nothing is recorded, inserted or copied here. */
    private fun refuse() {
        buzz(HapticFeedbackConstants.REJECT)
        pill.problem(R.string.not_in_passwords, ::putAway)
        after(TIME_TO_SEE, pill::idle)
    }

    /** There is no recording to send again, so trying again means a new take. */
    private fun problem(trouble: Trouble) {
        settings.trouble = trouble
        pill.problem(when (trouble) {
            Trouble.NoControl -> R.string.no_control
            Trouble.Silence -> R.string.no_sound
            Trouble.NoStart, Trouble.Restricted -> R.string.no_microphone
            else -> R.string.not_sent
        }, ::putAway)
        after(TIME_TO_SEE, pill::idle)
    }

    /** Android knows who needs more time than this. */
    private fun after(milliseconds: Int, then: () -> Unit) {
        val time = getSystemService(AccessibilityManager::class.java)
            .getRecommendedTimeoutMillis(milliseconds, AccessibilityManager.FLAG_CONTENT_ICONS or AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS)
        hold?.cancel()
        hold = scope.launch {
            delay(time.toLong())
            hold = null
            then()
            delay(400) // The one is gone before the other comes.
            tellNews()
        }
    }

    companion object {
        private const val TAG = "ModemadeVoice"
        /** Shorter than this, a button that is held to talk was only touched. */
        private const val HOLD = 300L
        /** For the meter to show a voice, in milliseconds: the first tenth of a second is left out, and the next one is shown. */
        private const val SEEN = 250L
        private const val TIME_TO_SEE = 2_500
        private const val TIME_TO_CHOOSE = 6_000
        private const val TIME_TO_PASTE = 30_000

        /** Main thread only. */
        private val connectionState = kotlinx.coroutines.flow.MutableStateFlow(false)
        val connected: kotlinx.coroutines.flow.StateFlow<Boolean> = connectionState
        /** Whether the microphone is on, or about to be. */
        private val recordingState = kotlinx.coroutines.flow.MutableStateFlow(false)
        val recording: kotlinx.coroutines.flow.StateFlow<Boolean> = recordingState
        /** When the microphone came on, on the clock that counts from when the phone started. */
        private val sinceState = kotlinx.coroutines.flow.MutableStateFlow<Long?>(null)
        val listeningSince: kotlinx.coroutines.flow.StateFlow<Long?> = sinceState

        /** The saved recording that is being sent. */
        private val sendingState = kotlinx.coroutines.flow.MutableStateFlow<File?>(null)
        val sending: kotlinx.coroutines.flow.StateFlow<File?> = sendingState

        /** A tap from elsewhere, perhaps on the [shade], which goes first. False when the service isn't there. */
        fun toggle(shade: Boolean = false): Boolean {
            val service = running ?: return false
            if (shade) service.performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            service.toggle()
            return true
        }

        internal val showing get() = running?.keyboard?.visible == true
        private var running: DictationService? = null

        /** Retry only the selected item. False when the service isn't there. */
        fun sendNow(file: File): Boolean {
            val service = running ?: return false
            if (service.take?.saved == file) {
                if (service.state == State.Failed) service.retry()
            } else service.recovery.retry(file)
            return true
        }

        fun cancelRetry(file: File) {
            val service = running ?: return
            service.recovery.cancel(file)
            if (service.take?.saved == file) {
                service.work?.cancel()
                service.end()
            }
        }
    }
}
