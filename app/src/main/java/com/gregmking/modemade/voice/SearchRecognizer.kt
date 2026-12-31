package com.gregmking.modemade.voice

import android.content.ComponentName
import android.content.Context
import android.content.ContextParams
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.io.IOException
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Writes down what Modemade Search hears, for whoever turned that on there. Search has the microphone and sends the sound.
 * No other app may use it: each question costs the owner of the key. Nothing of it is saved, not even to try again.
 */
open class SearchRecognizer : RecognitionService() {
    private val jobs = MainScope()
    private var take: Take? = null
    internal open val endpoint get() = GeminiTranscriber.ENDPOINT

    override fun onStartListening(intent: Intent, listener: Callback) {
        take?.close()
        take = null
        val sound = intent.getParcelableExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, ParcelFileDescriptor::class.java)
        val settings = Settings(this)
        val refusal = when {
            !isSearch(listener.callingUid) -> SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
            // It never turns the microphone on by itself.
            sound == null || intent.getIntExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SAMPLE_RATE) != SAMPLE_RATE -> SpeechRecognizer.ERROR_CLIENT
            !settings.hasKey -> SpeechRecognizer.ERROR_SERVER
            else -> null
        }
        if (refusal != null || sound == null) {
            sound?.close()
            return listener.tell { error(refusal ?: SpeechRecognizer.ERROR_CLIENT) }
        }
        // Search has the microphone, and answers for it. Without this, Android would want Voice to be allowed to use it right now too, which it is only while its button is on.
        createContext(ContextParams.Builder().setNextAttributionSource(listener.callingAttributionSource).build())
        take = Take(jobs, settings, sound, listener)
    }

    override fun onStopListening(listener: Callback) { take?.finish() }

    override fun onCancel(listener: Callback) {
        take?.close()
        take = null
    }

    override fun onDestroy() {
        take?.close()
        jobs.cancel()
        super.onDestroy()
    }

    /** By its certificate: any app can call itself Search. */
    internal open fun isSearch(uid: Int) = packageManager.getPackagesForUid(uid).orEmpty().any {
        (it == SEARCH || it.startsWith("$SEARCH.")) &&
            // The second is for builds made on one computer.
            (packageManager.hasSigningCertificate(it, certificate, PackageManager.CERT_INPUT_SHA256) || packageManager.checkSignatures(packageName, it) == PackageManager.SIGNATURE_MATCH)
    }

    /** From the first sound to the text. Main thread only, but for the sound. */
    private inner class Take(scope: CoroutineScope, settings: Settings, sound: ParcelFileDescriptor, private val listener: Callback) {
        private val recording = Recording()
        @Volatile private var isClosed = false
        private var isFinishing = false
        private val live = LiveConnection(scope, settings, endpoint, recording, heard = { words -> tell { partialResults(words(words)) } }) {}

        init {
            thread(name = "search-audio") { read(sound) }
            scope.launch {
                val why = live.lost() ?: return@launch
                // No use in talking on.
                if (!isFinishing) fail(why)
            }
        }

        private fun read(sound: ParcelFileDescriptor) {
            try {
                ParcelFileDescriptor.AutoCloseInputStream(sound).use { input ->
                    while (!isClosed && recording.size < MAX_AUDIO) {
                        // Only the last piece can be shorter. It ends with a whole sample.
                        val pcm = input.readNBytes(BYTES_PER_SECOND / 10)
                        if (pcm.size < 2) break
                        recording.add(if (pcm.size % 2 == 0) pcm else pcm.copyOf(pcm.size - 1))
                        live.added()
                    }
                }
            } catch (_: IOException) {
                // Search let go of it.
            }
            jobs.launch { finish() }
        }

        fun finish() {
            if (isClosed || isFinishing) return
            isFinishing = true
            recording.freeze()
            jobs.launch(Dispatchers.Main) {
                try {
                    val text = live.finish()
                    tell { results(words(text)) }
                    close()
                } catch (e: IOException) {
                    fail(e)
                }
            }
        }

        private fun fail(why: IOException) {
            tell { error(if (why is GeminiError) SpeechRecognizer.ERROR_SERVER else SpeechRecognizer.ERROR_NETWORK) }
            close()
        }

        private fun tell(what: Callback.() -> Unit) { if (!isClosed) listener.tell(what) }

        fun close() {
            isClosed = true
            live.close()
        }
    }

    companion object {
        private const val SEARCH = "com.gregmking.modemade.search"
        /** Of its releases, as SHA-256. Certificates are public. */
        private val certificate = "9fe9de33808e1cac8293ba4e8ee0de6ba97d2f610c66f70f6a09277e6c797ce4".hexToByteArray()

        private fun words(text: String) = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text)) }

        private fun Callback.tell(what: Callback.() -> Unit) = try {
            what()
        } catch (_: RemoteException) {
            // Nobody is waiting for it any more.
        }

        /** Search only sees it while there is a key to use. */
        internal fun offer(context: Context, hasKey: Boolean) = context.packageManager.setComponentEnabledSetting(
            ComponentName(context, SearchRecognizer::class.java),
            if (hasKey) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP,
        )
    }
}
