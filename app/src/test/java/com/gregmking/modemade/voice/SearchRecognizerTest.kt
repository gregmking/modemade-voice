package com.gregmking.modemade.voice

import android.app.Application
import android.content.AttributionSource
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.io.File
import java.lang.reflect.Proxy
import java.time.Duration
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

internal class OpenRecognizer : SearchRecognizer() {
    override val endpoint get() = address
    override fun isSearch(uid: Int) = isKnown ?: super.isSearch(uid)
    fun start(intent: Intent, listener: Callback) = onStartListening(intent, listener)
    fun cancel(listener: Callback) = onCancel(listener)
    companion object {
        var address = ""
        var isKnown: Boolean? = true
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = TestApplication::class)
class SearchRecognizerTest {
    private val app = RuntimeEnvironment.getApplication() as Application
    private val server = MockWebServer()
    private val frames = LinkedBlockingQueue<JSONObject>()
    private lateinit var peer: WebSocket
    private val service by lazy { Robolectric.buildService(OpenRecognizer::class.java).create() }
    /** What Search was told, by name. */
    private val told = LinkedBlockingQueue<Pair<String, Any?>>()

    @Before fun setup() {
        server.start()
        OpenRecognizer.address = server.url("/").toString()
        OpenRecognizer.isKnown = true
    }

    @After fun stop() {
        service.destroy()
        server.close()
    }

    private val remote = Class.forName("android.speech.IRecognitionListener")
    private val proxy = Proxy.newProxyInstance(remote.classLoader, arrayOf(remote)) { _, method, with -> if (method.name.startsWith("on")) told.add(method.name to with?.firstOrNull()); if (method.name == "asBinder") binder else null }
    private val binder = Binder()

    /** Android makes it out of sight. */
    private val listener: RecognitionService.Callback by lazy {
        val made = RecognitionService.Callback::class.java.declaredConstructors.first { it.parameterTypes.any(remote::isAssignableFrom) }.apply { isAccessible = true }
        made.newInstance(*made.parameterTypes.map { type ->
            when {
                type.isAssignableFrom(remote) -> proxy
                type == AttributionSource::class.java -> AttributionSource.Builder(Process.myUid()).setPackageName(app.packageName).build()
                else -> service.get()
            }
        }.toTypedArray()) as RecognitionService.Callback
    }

    private fun accept() = server.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) { peer = webSocket }
        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = JSONObject(text)
            if (frame.has("setup")) webSocket.send("""{"setupComplete":{}}""")
            frames.add(frame)
        }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
    }).build())

    private fun request(sound: ByteArray? = ByteArray(16000) { 1 }) = Intent().apply {
        if (sound != null) putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, ParcelFileDescriptor.open(File(app.cacheDir, "sound").apply { writeBytes(sound) }, ParcelFileDescriptor.MODE_READ_ONLY))
    }
    private fun start(sound: ByteArray? = ByteArray(16000) { 1 }) = service.get().start(request(sound), listener)

    private fun <T> LinkedBlockingQueue<T>.next(): T {
        repeat(400) {
            poll(10, TimeUnit.MILLISECONDS)?.let { return it }
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
        }
        throw AssertionError("Nothing came")
    }
    private fun until(name: String) { while (frames.next().optJSONObject("realtimeInput")?.has(name) != true) Unit }
    private fun words(told: Any?) = (told as Bundle).getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)!!.single()

    @Test fun whatSearchHearsIsWrittenDownAndNotKept() {
        Settings(app).geminiKey = "sample"
        accept()
        start()
        until("activityEnd")
        peer.send("""{"serverContent":{"interimInputTranscription":{"text":"which night"},"inputTranscription":{"text":"Which night?"},"turnComplete":true}}""")
        var last = told.next()
        while (last.first == "onPartialResults") last = told.next()
        assertEquals("onResults", last.first)
        assertEquals("Which night?", words(last.second))
        val kept = app.filesDir.walk().filter { it.isFile }.toList()
        assertEquals("$kept", 0, kept.size)
    }

    @Test fun aKeyThatIsRefusedIsSaidWhileSomeoneStillTalks() {
        Settings(app).geminiKey = "sample"
        server.enqueue(MockResponse.Builder().code(403).build())
        start()
        assertEquals("onError" to SpeechRecognizer.ERROR_SERVER, told.next())
    }

    @Test fun nobodyElseMayUseIt() {
        Settings(app).geminiKey = "sample"
        OpenRecognizer.isKnown = null
        start()
        assertEquals("onError" to SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, told.next())
        OpenRecognizer.isKnown = true
        // Its own microphone stays off.
        start(sound = null)
        assertEquals("onError" to SpeechRecognizer.ERROR_CLIENT, told.next())
        assertEquals(0, server.requestCount)
    }

    @Test fun searchFindsItOnlyWithAKey() {
        val name = ComponentName(app, SearchRecognizer::class.java)
        fun state() = app.packageManager.getComponentEnabledSetting(name)
        assertNotEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, state())
        Settings(app).geminiKey = "sample"
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, state())
        Settings(app).geminiKey = ""
        assertNotEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, state())
    }

    /** As Android looks for it before it lets Search connect. */
    @Test fun androidKnowsItAsARecognizerButNotAsTheDefault() {
        fun found() = app.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), PackageManager.GET_META_DATA).map { it.serviceInfo }.filter { it.name == SearchRecognizer::class.java.name }
        assertEquals(0, found().size)
        Settings(app).geminiKey = "sample"
        found().single().loadXmlMetaData(app.packageManager, RecognitionService.SERVICE_META_DATA).use { xml ->
            while (xml.next() != XmlPullParser.START_TAG) Unit
            assertEquals("recognition-service", xml.name)
            assertFalse(xml.getAttributeBooleanValue("http://schemas.android.com/apk/res/android", "selectableAsDefault", true))
        }
    }

    /** Through Android's part of it, which asks about the microphone unless Voice says whose it is. */
    @Test fun itWorksWhileVoiceItselfMayNotUseTheMicrophone() {
        assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO))
        Settings(app).geminiKey = "sample"
        accept()
        val bound = service.get().onBind(Intent(RecognitionService.SERVICE_INTERFACE))!!
        val caller = AttributionSource.Builder(Process.myUid()).setPackageName(app.packageName).build()
        bound.javaClass.methods.first { it.name == "startListening" }.apply { isAccessible = true }.invoke(bound, request(), proxy, caller)
        shadowOf(app.mainLooper).idle()
        until("activityEnd")
        peer.send("""{"serverContent":{"inputTranscription":{"text":"Which night?"},"turnComplete":true}}""")
        var last = told.next()
        while (last.first == "onPartialResults") last = told.next()
        assertEquals("onResults", last.first)
    }
}
