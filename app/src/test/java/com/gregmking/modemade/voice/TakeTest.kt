package com.gregmking.modemade.voice

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Intent
import android.os.Looper
import android.text.InputType
import android.view.inputmethod.EditorInfo
import java.time.Duration
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioRecord
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** What starts and ends a take, in the real service. No sound is recorded and nothing goes over the network. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class TakeTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val service = Robolectric.buildService(DictationService::class.java).get()
    private lateinit var input: InputMethod
    private val google = Google()

    private val state get() = service.state.toString()
    private val take get() = service.take
    private val bar get() = ReflectionHelpers.getField<KeyboardController>(service, "keyboard").bar
    private val pill get() = service.pill
    private val epoch get() = service.delivery.editor.epoch

    @Volatile private var broken = false

    @Before fun setUp() {
        // Shared by all tests in this process.
        History.of(service).run { clear(); unsent.value.forEach(::drop) }
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val voice = sample("voice.pcm")
        ShadowAudioRecord.setSourceProvider {
            object : ShadowAudioRecord.AudioRecordSource {
                private var at = 0
                override fun readInByteArray(audio: ByteArray, offset: Int, size: Int, blocking: Boolean): Int {
                    Thread.sleep(20) // The real one takes its time too.
                    if (broken) return android.media.AudioRecord.ERROR_DEAD_OBJECT
                    for (i in 0 until size) audio[offset + i] = voice[at++ % voice.size]
                    return size
                }
            }
        }
        Settings(service).geminiKey = "test-key-for-dictation"
        service.endpoint = google.address
        service.assemble()
        // Robolectric has no accessibility overlay token. Use the same measured fixture as PillTest.
        pill.drawnOnly = app.resources.displayMetrics.widthPixels
        input = service.onCreateInputMethod()
        ReflectionHelpers.setField(AccessibilityService::class.java, service, "mInputMethod", input)
    }

    @After fun tearDown() {
        service.end()
        // As when the service is switched off. Otherwise what it was still doing ends the next test's recording.
        ReflectionHelpers.getField<kotlinx.coroutines.CoroutineScope>(service, "scope").cancel()
        ShadowAudioRecord.clearSource()
        google.close()
    }

    /** Takes connections without a word, or refuses them. Either way, how fast this computer is makes no difference. */
    private class Google : AutoCloseable {
        private val socket = java.net.ServerSocket(0, 50, java.net.InetAddress.getLoopbackAddress())
        private val held = ArrayList<java.net.Socket>()
        val address = "http://127.0.0.1:${socket.localPort}/"
        var refusing = false
            set(value) = synchronized(held) {
                field = value
                if (value) hangUp()
            }

        init {
            kotlin.concurrent.thread(isDaemon = true) {
                try {
                    while (true) socket.accept().let { synchronized(held) { if (refusing) it.close() else held += it } }
                } catch (_: java.io.IOException) {
                    // Closed.
                }
            }
        }

        private fun hangUp() {
            held.forEach(java.net.Socket::close)
            held.clear()
        }

        override fun close() {
            socket.close()
            synchronized(held) { hangUp() }
        }
    }

    /** The cursor goes to a field, with the keyboard open and the button on it. */
    private fun type(kind: Int = InputType.TYPE_CLASS_TEXT) {
        input.onStartInput(EditorInfo().apply { packageName = "com.example.chat"; inputType = kind }, false)
        // It answers nothing, like an app that is slow to say what is around the cursor.
        val connection = Class.forName("com.android.internal.inputmethod.RemoteAccessibilityInputConnection")
        val unsafe = ReflectionHelpers.getStaticField<sun.misc.Unsafe>(sun.misc.Unsafe::class.java, "theUnsafe")
        ReflectionHelpers.setField(InputMethod::class.java, input, "mStartedInputConnection", unsafe.allocateInstance(connection))
        ReflectionHelpers.setField(bar, "visible", true)
    }

    private fun press() = bar.onMain()

    private fun dismiss() = pill.onCancel()

    /** Android starts the service that shows the microphone is on. */
    private fun microphone() {
        // Also those of takes that were given up before they began.
        while (shadowOf(app).peekNextStartedService() != null) {
            val intent = shadowOf(app).nextStartedService
            Robolectric.buildService(MicService::class.java, intent).create().get().onStartCommand(intent, 0, 1)
        }
        // In real time: the microphone really starts on another thread, and has four seconds before the app gives up.
        until(step = 5) { state != "Starting" }
        assertEquals("Listening", state)
        // A take that is finished before there is any sound ends as silence, and one with only the start buzz as nothing said.
        until(step = 5) { take!!.loudest > 0 && take!!.recording.millis >= 600 }
    }

    private fun await(expected: String) {
        until { state == expected }
        assertEquals(expected, state)
    }

    private fun until(step: Long = 50, done: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!done() && System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step))
            Thread.sleep(5)
        }
    }

    private val clipboard get() = app.getSystemService(android.content.ClipboardManager::class.java)

    /** What the pill tells someone who can't see it. */
    private val said get() = pill.plate.contentDescription

    private fun tap(label: Int) {
        val found = ArrayList<android.view.View>()
        pill.view.findViewsWithText(found, service.getString(label), android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
        found.single().performClick()
    }

    /** "yes" comes back from Gemini. */
    private fun deliver(current: RecordingSession) {
        // In the app only the take's own work delivers. Here that would go on beside this, and fail as nobody answers it.
        ReflectionHelpers.getField<kotlinx.coroutines.Job?>(service, "work")?.cancel()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main.immediate).launch { service.deliver(current, "yes") }
        until { state == "Idle" }
    }

    private fun listen() {
        type()
        press()
        microphone()
    }

    @Test fun `a tap starts and the next one finishes`() {
        type()
        press()
        assertEquals("Starting", state)
        press()
        assertEquals("a tap while it starts does nothing", "Starting", state)
        microphone()
        press()
        assertEquals("Finishing", state)
        press()
        assertEquals("a tap while it finishes does nothing", "Finishing", state)
    }

    /** As if Gemini had sent it. */
    private fun hear(text: String) {
        ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<String>?>(take, "heard")?.value = text
        shadowOf(Looper.getMainLooper()).idle()
    }

    private val shown get() = ReflectionHelpers.getField<LiveText>(pill, "live").text

    private fun live(on: Boolean = true, test: () -> Unit) {
        Settings(service).liveWords = on
        try { test() } finally { Settings(service).liveWords = false }
    }

    @Test fun `shows what is heard, until recording ends`() = live {
        listen()
        hear("so I was")
        assertEquals("so I was", shown)
        press()
        pass()
        assertEquals("", shown)
    }

    @Test fun `shows nothing of what is heard unless asked to`() {
        assertEquals(false, Settings(service).liveWords)
        listen()
        hear("so I was")
        assertEquals("", shown)
    }

    private val private = EditorInfo().apply {
        packageName = "com.example.browser"
        inputType = InputType.TYPE_CLASS_TEXT
        imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    }

    @Test fun `hides what is heard once the cursor is in a private field, for the rest of the take`() = live {
        listen()
        hear("so I was")
        input.onStartInput(private, false)
        pass()
        assertEquals("", shown)
        type()
        hear("so I was thinking")
        assertEquals("", shown)
    }

    @Test fun `never shows what is heard when it starts in a private field`() = live {
        input.onStartInput(private, false)
        service.toggle()
        until { state == "Starting" }
        microphone()
        hear("so I was")
        assertEquals("", shown)
    }

    /** Long enough for the capsule to come to rest. */
    private fun pass() = repeat(60) { pill.step(20) }

    /** A little noise, as in any quiet room. */
    private fun sayNothing() {
        ShadowAudioRecord.setSourceProvider {
            object : ShadowAudioRecord.AudioRecordSource {
                override fun readInByteArray(audio: ByteArray, offset: Int, size: Int, blocking: Boolean): Int {
                    Thread.sleep(20)
                    for (i in 0 until size) audio[offset + i] = if (i % 2 == 0) (if (i / 40 % 2 == 0) 9 else -9) else if (i / 40 % 2 == 0) 0 else -1
                    return size
                }
            }
        }
    }

    @Test fun `saying nothing types, copies and keeps nothing, and the pill closes`() {
        sayNothing()
        listen()
        until { take!!.recording.seconds >= 2 }
        press()
        await("Idle") // Although Gemini never answers here.
        assertNull(take)
        assertNull(clipboard.primaryClip)
        assertNull(Settings(service).trouble)
        until { !pill.visible }
        assertEquals(false, pill.visible)
        assertTrue(waiting().isEmpty())
        assertTrue(History.of(service).said.value.isEmpty())
    }

    @Test fun `saying nothing isn't kept for later without a connection, or after undo`() {
        google.refusing = true
        sayNothing()
        listen()
        press()
        await("Idle")
        assertTrue(waiting().isEmpty())
        listen()
        until { take!!.recording.seconds >= 2 }
        dismiss()
        tap(R.string.undo)
        await("Idle")
        assertNull(take)
        assertTrue(waiting().isEmpty())
    }

    @Test fun `saying nothing leaves the reason why others weren't sent`() {
        val settings = Settings(service)
        sayNothing()
        for ((before, after) in listOf(Trouble.Key to Trouble.Key, Trouble.Silence to null)) {
            settings.trouble = before
            listen()
            press()
            await("Idle")
            assertEquals(after, settings.trouble)
        }
    }

    /** As soft as the room, but Gemini made out some words. */
    private fun whisper() {
        sayNothing()
        listen()
        val live = take!!.live
        until { ReflectionHelpers.getField<GeminiTranscriber?>(live, "stream") != null }
        val stream = ReflectionHelpers.getField<GeminiTranscriber>(live, "stream")
        ReflectionHelpers.setField(stream, "recognized", true)
    }

    @Test fun `what Gemini recognized is never too soft`() {
        whisper()
        press()
        google.refusing = true
        await("Failed")
        assertEquals("kept for another try", 1, waiting().size)
    }

    @Test fun `switching the service off keeps soft words`() {
        whisper()
        disconnect()
        until { waiting().isNotEmpty() }
        assertEquals(1, waiting().size)
    }

    @Test fun `what couldn't be sent is tried again by a tap`() {
        google.refusing = true
        listen()
        press()
        await("Failed")
        google.refusing = false
        press()
        assertEquals("Finishing", state)
    }

    /** The keyboard goes, with the cursor still in the field. */
    private fun closeKeyboard() = ReflectionHelpers.getField<KeyboardController>(service, "keyboard").leave()

    @Test fun `goes on when the keyboard closes or the field goes away`() {
        listen()
        val before = epoch
        closeKeyboard()
        assertEquals("Listening", state)
        assertEquals("the field is still the same", before, epoch)
        input.onFinishInput()
        assertEquals("Listening", state)
        assertNotEquals("text that was meant for it can't go in by itself", before, epoch)
        type()
        press()
        assertEquals("the button still finishes it", "Finishing", state)
    }

    @Test fun `offers a copy when the field it was meant for is gone`() {
        listen()
        type()
        val current = checkNotNull(take)
        deliver(current)
        assertNull(clipboard.primaryClip)
        assertEquals(service.getString(R.string.text_ready), said)
    }

    @Test fun `waits for a tap when copying by itself is off`() {
        Settings(service).autoCopy = false
        listen()
        type()
        deliver(checkNotNull(take))
        assertNull(clipboard.primaryClip)
        assertEquals(service.getString(R.string.text_ready), said)
    }

    private val password = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

    @Test fun `a password field stops the microphone and leaves what was said before it for later`() {
        listen()
        type(password)
        assertEquals("Finishing", state)
        deliver(checkNotNull(take))
        assertEquals("neither typed nor copied", null, clipboard.primaryClip)
        assertEquals(service.getString(R.string.not_in_passwords), said)
        assertEquals("yes", service.recovery.news)
        assertEquals("yes", History.of(service).said.value.single().text)
    }

    @Test fun `without saving, a take isn't private`() {
        Settings(service).saveHistory = false
        try {
            listen()
            take!!.dontSave()
            type()
            shadowOf(app.getSystemService(android.app.KeyguardManager::class.java)).setIsDeviceLocked(true)
            deliver(checkNotNull(take))
            assertEquals("yes", service.recovery.news)
            assertTrue(History.of(service).said.value.isEmpty())
        } finally {
            Settings(service).saveHistory = true
        }
    }

    @Test fun `switching the service off keeps a take that was cancelled and then used after all`() {
        listen()
        until { take!!.recording.seconds >= 2 }
        dismiss()
        assertEquals("Idle", state)
        assertTrue(waiting().isEmpty())
        tap(R.string.undo)
        assertEquals("Finishing", state)
        until { take!!.stop!!.isCompleted }
        disconnect()
        until { waiting().isNotEmpty() }
        assertEquals(1, waiting().size)
    }

    @Test fun `is kept for later on a locked phone`() {
        listen()
        type()
        shadowOf(app.getSystemService(android.app.KeyguardManager::class.java)).setIsDeviceLocked(true)
        deliver(checkNotNull(take))
        assertNull(clipboard.primaryClip)
        assertEquals("yes", service.recovery.news)
    }

    @Test fun `the shortcut works without a field but stops at a password field`() {
        service.toggle()
        until { state == "Starting" }
        assertEquals("where nobody can tell, it does", "Starting", state)
        service.end()
        type(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        service.toggle()
        until { said == service.getString(R.string.not_in_passwords) }
        assertEquals("Idle", state)
        assertEquals(service.getString(R.string.not_in_passwords), said)
    }

    private val side = KeyIdentity(250, android.view.KeyEvent.KEYCODE_UNKNOWN, "")

    /** The button on the side of the phone. True when nobody else gets to see it. */
    private fun key(down: Boolean, held: Long = 0, scan: Int = 250, repeat: Int = 0, flags: Int = 0): Boolean {
        val event = android.view.KeyEvent(
            1_000, 1_000 + held, if (down) android.view.KeyEvent.ACTION_DOWN else android.view.KeyEvent.ACTION_UP,
            android.view.KeyEvent.KEYCODE_UNKNOWN, repeat, 0, 0, scan, flags,
        )
        return ReflectionHelpers.callInstanceMethod(service, "onKeyEvent", ClassParameter.from(android.view.KeyEvent::class.java, event))
    }

    private fun learned(hold: Boolean = true) {
        Settings(service).apply { actionKey = side; actionCanHold = true; actionHold = hold }
        ReflectionHelpers.setField(service, "actionKey", side)
    }

    private fun hold() {
        learned()
        type()
        assertEquals(true, key(down = true))
        microphone()
    }

    @Test fun `holding the button talks, and letting go finishes`() {
        hold()
        assertEquals("while it is held there is nothing else to press", emptyList<String>(), pill.buttons)
        key(down = true, held = 500, repeat = 1)
        assertEquals("Listening", state)
        assertEquals(true, key(down = false, held = 2_000))
        assertEquals("Finishing", state)
    }

    @Test fun `a short press leaves nothing behind`() {
        hold()
        key(down = false, held = 120)
        assertEquals("Idle", state)
        assertNull(take)
        learned()
        key(down = true)
        assertEquals("Starting", state)
        key(down = false, held = 80)
        assertEquals("before the microphone was on", "Idle", state)
    }

    @Test fun `letting go only ends the take that press started`() {
        hold()
        pill.onFinish()
        assertEquals("Finishing", state)
        key(down = false, held = 2_000)
        assertEquals("not finished twice", "Finishing", state)
        google.refusing = true
        await("Failed")
        service.end()
        listen()
        key(down = true)
        key(down = false, held = 900)
        assertEquals("the keyboard's take goes on", "Listening", state)
    }

    @Test fun `a release that got lost ends with the next press`() {
        hold()
        key(down = true)
        assertEquals("Finishing", state)
    }

    @Test fun `a press that Android takes back can be undone`() {
        hold()
        key(down = false, held = 900, flags = android.view.KeyEvent.FLAG_CANCELED)
        assertEquals("Idle", state)
    }

    @Test fun `without holding, one press starts and the next finishes`() {
        learned(hold = false)
        type()
        key(down = true)
        microphone()
        key(down = false, held = 90)
        assertEquals("Listening", state)
        key(down = true)
        assertEquals("Finishing", state)
    }

    @Test fun `other buttons, and a locked phone, are left alone`() {
        learned()
        assertEquals(false, key(down = true, scan = 115))
        assertEquals(false, key(down = false, scan = 115))
        shadowOf(app.getSystemService(android.app.KeyguardManager::class.java)).setIsDeviceLocked(true)
        assertEquals(false, key(down = true))
        assertEquals(false, key(down = false))
        assertEquals("Idle", state)
    }

    @Test fun `the widget says what a tap on it does`() {
        fun view(layout: Int = R.layout.widget_wide) = DictateWidget.view(app, layout).apply(app, android.widget.FrameLayout(app))
        fun shown(id: Int) = view().findViewById<android.view.View>(id).visibility == android.view.View.VISIBLE
        fun said() = view(R.layout.widget).findViewById<android.view.View>(R.id.button).contentDescription
        assertEquals(service.getString(R.string.dictate), said())
        assertTrue(shown(R.id.ready) && !shown(R.id.busy))
        val before = android.os.SystemClock.elapsedRealtime()
        type()
        press()
        // The microphone isn't on yet: a tap already stops it, but there's no time to show.
        assertEquals("Starting", state)
        assertEquals(service.getString(R.string.stop), said())
        assertTrue(shown(R.id.busy) && !shown(R.id.time))
        microphone()
        assertEquals(service.getString(R.string.stop), said())
        assertTrue(!shown(R.id.ready) && shown(R.id.time))
        assertTrue(view().findViewById<android.widget.Chronometer>(R.id.time).base >= before)
        dismiss()
        assertEquals(service.getString(R.string.dictate), said())
        assertNull(DictationService.listeningSince.value)
    }

    @Test fun `the widget as it's sent to the home screen says the same`() {
        fun said() = DictateWidget.views(app).apply(app, android.widget.FrameLayout(app)).findViewById<android.view.View>(R.id.button).contentDescription
        assertEquals(service.getString(R.string.dictate), said())
        listen()
        assertEquals(service.getString(R.string.stop), said())
    }

    @Test fun `nothing is copied unannounced`() {
        Settings(service).autoCopy = false
        listen()
        type()
        deliver(checkNotNull(take))
        assertNull(clipboard.primaryClip)
        assertEquals(service.getString(R.string.text_ready), said)
    }

    @Test fun `capture ends when its controls disappear`() {
        listen()
        pill.idle()
        until { state != "Listening" }
        assertEquals("Finishing", state)
    }

    /** Android takes the service away, or the user switches it off. */
    private fun disconnect() {
        ReflectionHelpers.setStaticField(DictationService::class.java, "running", service)
        app.registerReceiver(ReflectionHelpers.getField<BroadcastReceiver>(service, "screenOff"),
            android.content.IntentFilter(Intent.ACTION_SCREEN_OFF), android.content.Context.RECEIVER_NOT_EXPORTED)
        app.getSystemService(android.net.ConnectivityManager::class.java)
            .registerDefaultNetworkCallback(ReflectionHelpers.getField(service, "network"))
        ReflectionHelpers.callInstanceMethod<Unit>(service, "disconnect")
    }

    private fun waiting() = History.of(service).unsent.value

    @Test fun `switching the service off keeps the whole recording`() {
        listen()
        until { take!!.draft != null }
        val recording = take!!.recording
        val at = take!!.at
        disconnect()
        until { waiting().isNotEmpty() }
        assertEquals(at, waiting().single().madeAt)
        assertEquals("with the last words", recording.size, History.of(service).load(waiting().single())!!.size)
    }

    @Test fun `switching the service off keeps nothing of a private take`() {
        listen()
        until { take!!.draft != null }
        type(InputType.TYPE_NULL)
        disconnect()
        Thread.sleep(300)
        assertTrue(waiting().isEmpty())
    }

    @Test fun `disconnect with an unresolved stop target retires the checkpoint`() {
        listen()
        until { take!!.draft != null }
        val current = checkNotNull(take)
        val checkpoint = checkNotNull(current.draft)
        assertTrue(checkpoint.append(Recording(ByteArray(Checkpoint.INTERVAL))))
        // History is shared across service instances; inspect its checkpoint's actual path.
        val draftFile = ReflectionHelpers.getField<java.io.File>(checkpoint, "file")
        assertTrue(draftFile.exists())
        current.stop = kotlinx.coroutines.CompletableDeferred<Target>()
        disconnect()
        assertTrue("retired before cleanup", !draftFile.exists())
        Thread.sleep(300)
        assertTrue(waiting().isEmpty())
    }

    @Test fun `a private stop target invalidates an existing checkpoint`() {
        listen()
        until { take!!.draft != null }
        val current = checkNotNull(take)
        val checkpoint = checkNotNull(current.draft)
        assertTrue(checkpoint.append(Recording(ByteArray(Checkpoint.INTERVAL))))
        // History is shared across service instances; inspect its checkpoint's actual path.
        val draftFile = ReflectionHelpers.getField<java.io.File>(checkpoint, "file")
        current.stop = kotlinx.coroutines.CompletableDeferred(Target(Spot.Private, 0, 0))
        until { current.draft == null }
        assertNull(current.draft)
        assertTrue("retired before cleanup", !draftFile.exists())
        disconnect()
        Thread.sleep(300)
        assertTrue(waiting().isEmpty())
    }

    @Test fun `disconnect cannot rescue a checkpoint after saving is disabled`() {
        listen()
        until { take!!.draft != null }
        val current = checkNotNull(take)
        val checkpoint = checkNotNull(current.draft)
        assertTrue(checkpoint.append(Recording(ByteArray(Checkpoint.INTERVAL))))
        // History is shared across service instances; inspect its checkpoint's actual path.
        val draftFile = ReflectionHelpers.getField<java.io.File>(checkpoint, "file")
        Settings(service).saveHistory = false
        try {
            disconnect()
            assertTrue("retired before cleanup", !draftFile.exists())
            Thread.sleep(300)
            assertTrue(waiting().isEmpty())
        } finally {
            Settings(service).saveHistory = true
        }
    }

    @Test fun `off and on again cannot rescue a take that had a checkpoint`() {
        listen()
        until { take!!.draft != null }
        val current = checkNotNull(take)
        val checkpoint = checkNotNull(current.draft)
        assertTrue(checkpoint.append(Recording(ByteArray(Checkpoint.INTERVAL))))
        // History is shared across service instances; inspect its checkpoint's actual path.
        val draftFile = ReflectionHelpers.getField<java.io.File>(checkpoint, "file")
        val settings = Settings(service)
        settings.saveHistory = false
        settings.saveHistory = true
        disconnect()
        assertTrue("retired before cleanup", !draftFile.exists())
        Thread.sleep(300)
        assertTrue(waiting().isEmpty())
    }

    @Test fun `off and on while disconnect rescue is queued cannot save its audio`() {
        val dispatcher = kotlinx.coroutines.test.StandardTestDispatcher()
        val cleanup = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + dispatcher)
        ReflectionHelpers.setField(service, "cleanup", cleanup)
        val settings = Settings(service)
        try {
            listen()
            until { take!!.draft != null }
            val current = checkNotNull(take)
            val checkpoint = checkNotNull(current.draft)
            assertTrue(checkpoint.append(Recording(ByteArray(Checkpoint.INTERVAL))))
            val draftFile = ReflectionHelpers.getField<java.io.File>(checkpoint, "file")
            assertTrue(draftFile.exists())
            disconnect()
            // The rescue is queued, but has not yet drained/saved the recording.
            settings.saveHistory = false
            settings.saveHistory = true
            dispatcher.scheduler.runCurrent()
            assertTrue(waiting().isEmpty())
            assertTrue(!draftFile.exists())
        } finally {
            settings.saveHistory = true
            cleanup.cancel()
        }
    }

    @Test fun `no capture starts without an attached pill`() {
        type()
        press()
        pill.idle()
        val intent = shadowOf(app).nextStartedService
        Robolectric.buildService(MicService::class.java, intent).create().get().onStartCommand(intent, 0, 1)
        assertNull(take)
        assertEquals("Idle", state)
        assertEquals(Trouble.NoControl, Settings(service).trouble)
    }

    @Test fun `an interrupted microphone finishes the existing audio`() {
        listen()
        service.onAudioFocus(android.media.AudioManager.AUDIOFOCUS_LOSS)
        assertEquals("Finishing", state)
    }

    @Test fun `a microphone that gives out uses what there is`() {
        listen()
        broken = true
        until { state != "Listening" }
        assertEquals("Finishing", state)
        assertTrue(take!!.interrupted)
        assertTrue(take!!.recording.size > 0)
    }

    @Test fun `starts and cancels in quick succession leave one take at most`() {
        type()
        repeat(4) {
            press()
            assertEquals("Starting", state)
            service.end()
            assertEquals("Idle", state)
        }
        press()
        microphone()
        repeat(3) { press() }
        assertEquals("Finishing", state)
        google.refusing = true
        await("Failed")
        assertEquals("sent once, kept once", 1, waiting().size)
    }

    @Test fun `cancelling while it is transcribed keeps nothing`() {
        listen()
        press()
        assertEquals("Finishing", state)
        dismiss()
        assertEquals("Idle", state)
        assertNull(take)
        Thread.sleep(200)
        assertTrue(waiting().isEmpty())
        assertTrue(History.of(service).said.value.isEmpty())
    }

    @Test fun `deleting a recording ends its retry`() {
        google.refusing = true
        listen()
        press()
        await("Failed")
        google.refusing = false
        val file = checkNotNull(take?.saved)
        ReflectionHelpers.setStaticField(DictationService::class.java, "running", service)
        try {
            DictationService.sendNow(file)
            assertEquals("Finishing", state)
            DictationService.cancelRetry(file)
            assertEquals("Idle", state)
            assertNull(take)
        } finally {
            ReflectionHelpers.setStaticField(DictationService::class.java, "running", null)
        }
    }

    @Test fun `from a normal field through a private one to a password field`() {
        listen()
        until { take!!.draft != null }
        type(InputType.TYPE_NULL)
        assertEquals("Listening", state)
        assertNull("nothing is kept from here on", take!!.draft)
        type(password)
        assertEquals("Finishing", state)
        deliver(checkNotNull(take))
        assertTrue(waiting().isEmpty())
        assertTrue(History.of(service).said.value.isEmpty())
    }

    @Test fun `the screen going off finishes`() {
        listen()
        ReflectionHelpers.getField<BroadcastReceiver>(service, "screenOff").onReceive(service, Intent(Intent.ACTION_SCREEN_OFF))
        assertEquals("Finishing", state)
    }

    @Test fun `an interruption by Android finishes`() {
        listen()
        service.onInterrupt()
        assertEquals("Finishing", state)
    }

    @Test fun `the cross gives up a short take`() {
        listen()
        dismiss()
        assertEquals("Idle", state)
        assertNull(take)
    }

    @Test fun `nothing starts in a password field or on a locked phone`() {
        type(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        press()
        assertEquals("Idle", state)

        type()
        shadowOf(app.getSystemService(android.app.KeyguardManager::class.java)).setIsDeviceLocked(true)
        press()
        assertEquals("Idle", state)
    }

    @Test fun `nothing starts while the button isn't on a keyboard`() {
        type()
        ReflectionHelpers.setField(bar, "visible", false)
        press()
        assertEquals("Idle", state)
    }

    @Test fun `private field in the middle keeps the entire take private`() {
        listen()
        type(InputType.TYPE_NULL)
        type()
        deliver(checkNotNull(take))
        assertTrue(History.of(service).said.value.isEmpty())
        assertNull(clipboard.primaryClip)
    }

    @Test fun `a take needs no field`() {
        service.toggle()
        until { state == "Starting" }
        assertEquals("Starting", state)
        microphone()
        service.toggle()
        assertEquals("Finishing", state)
    }

    @Test fun `what was said without a field can be copied`() {
        service.toggle()
        until { state == "Starting" }
        microphone()
        deliver(checkNotNull(take))
        assertNull("only when asked", clipboard.primaryClip)
        tap(R.string.copy_short)
        assertEquals(service.getString(R.string.copied), said)
        assertEquals("yes", clipboard.primaryClip?.getItemAt(0)?.text)
        assertTrue(History.of(service).said.value.isEmpty())
    }

    @Test fun `what the cursor is in`() {
        fun spot(kind: Int, options: Int = 0) =
            Spot.of(EditorInfo().apply { inputType = kind; imeOptions = options })
        val text = InputType.TYPE_CLASS_TEXT
        assertEquals(Spot.None, Spot.of(null))
        assertEquals(Spot.Field, spot(text))
        assertEquals(Spot.Private, spot(text, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING))
        assertEquals(Spot.Private, spot(InputType.TYPE_NULL))
        for (variation in listOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )) assertEquals(Spot.Password, spot(text or variation))
        assertEquals(Spot.Password, spot(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertEquals("a password stays one in a private tab", Spot.Password,
            spot(text or InputType.TYPE_TEXT_VARIATION_PASSWORD, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING))
    }
}
