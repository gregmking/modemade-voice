package com.gregmking.modemade.voice

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Keeps what was said, and turns recordings that couldn't be sent into text later. Main thread only. */
internal class RecoveryManager(
    context: Context,
    private val scope: CoroutineScope,
    private val settings: Settings,
    private val endpoint: String,
    /** While there is a take, nothing else starts. */
    private val idle: () -> Boolean,
    /** The saved recording that is being sent. */
    private val sending: MutableStateFlow<File?>,
    /** There may be [news]. */
    private val onNews: () -> Unit,
) {
    /** Reads from storage the first time, which is not for the main thread. */
    val history by lazy { History.of(context) }
    /** Null until [history] was read. */
    private var outbox: Outbox? = null
    /** Text the user hasn't been told about yet: from a saved recording, or finished while the phone was locked. */
    var news: String? = null

    /** Also sends what an earlier run couldn't. */
    fun open() = scope.launch {
        val history = withContext(Dispatchers.IO) { history }
        outbox = Outbox(
            scope, history, ready = { idle() && settings.hasKey && settings.saveHistory }, active = sending,
            onFailure = { settings.trouble = Trouble.of(it) }, deliver = ::deliver,
        ).apply { restart() }
    }

    fun restart() { outbox?.restart() }

    fun wake() { outbox?.wake() }

    fun connected() { outbox?.connected() }

    fun pause() { outbox?.pause() }

    fun retry(file: File) { outbox?.retry(file) }

    fun cancel(file: File) { outbox?.cancel(file) }

    /** Null when there is no room. */
    suspend fun keep(recording: Recording, at: Long) = withContext(Dispatchers.IO) { history }.savePending(recording, at)

    /** Puts text in the list, in place of the recording it was [saved] as. Without room for it, it can still be typed. */
    suspend fun record(at: Long, text: String, saved: File?) = withContext(Dispatchers.IO) {
        try {
            if (saved == null) history.add(Said(at, text)) else history.complete(saved, text)
        } catch (_: IOException) {
            Log.w("ModemadeVoice", "No room for the list of recent dictations")
        }
    }

    suspend fun drop(file: File) = withContext(Dispatchers.IO) { history.drop(file) }

    /** Sends all of [recording] again, unless its [file] is deleted meanwhile. Without a voice in it there is nothing to send. */
    suspend fun replay(recording: Recording, file: File? = null) = withContext(Dispatchers.IO) {
        if (!SpeechCheck.mayHaveVoice(recording)) return@withContext ""
        GeminiTranscriber(settings.geminiKey, endpoint, options = settings.speechOptions()).checked(recording) {
            replay(recording) { file == null || file in history.unsent.value }
        }
    }

    /** What was said in a saved recording goes in the list of recent dictations. It is never typed. */
    private suspend fun deliver(file: File, recording: Recording) {
        val text = history.cached(file) ?: replay(recording, file)
        if (!settings.saveHistory) return
        val saved = try {
            withContext(Dispatchers.IO) { history.complete(file, text) }
        } catch (e: StorageFailure) {
            settings.trouble = Trouble.NoRoom
            throw e
        }
        if (settings.trouble?.sending == true) settings.trouble = null
        if (saved && text.isNotBlank()) news = text
        onNews()
    }
}
