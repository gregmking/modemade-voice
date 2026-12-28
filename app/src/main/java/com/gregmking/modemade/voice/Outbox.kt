package com.gregmking.modemade.voice

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sends the recordings that are still waiting in [history], one at a time. Main thread only. */
class Outbox(
    private val scope: CoroutineScope,
    private val history: History,
    /** Whether another may be sent now. One that is under way goes on. */
    private val ready: () -> Boolean,
    /** In milliseconds, after each time that it didn't work. */
    private val waits: List<Long> = listOf(60_000, 300_000, 1_800_000),
    /** The recording that is being sent. */
    private val active: MutableStateFlow<File?> = MutableStateFlow(null),
    /** Why one that the user asked for couldn't be sent. */
    private val onFailure: (IOException) -> Unit = {},
    /** Makes text of a recording and puts it where the user finds it. Throws when that isn't possible now. */
    private val deliver: suspend (File, Recording) -> Unit,
) {
    private var worker: Job? = null
    private var timer: Job? = null
    /** How often in a row it didn't work. */
    private var failures = 0
    /** A refusal from an earlier key must not put a newer one on hold. */
    private var credentialsGeneration = 0L
    private enum class Automatic { Ready, Waiting, Exhausted, Refused, Paused }

    private var automatic = Automatic.Paused
    /** What the user asked for goes first, unless it too is waiting for another attempt. */
    private val requested = linkedSetOf<File>()
    private val delayedRequests = mutableSetOf<File>()
    /** Trying these again by itself would only cost data. */
    private val setAside = mutableSetOf<File>()

    /** A new key or history setting: all of them now, and a few times later when that fails. */
    fun restart() {
        credentialsGeneration++
        resumeAutomatic()
    }

    private fun resumeAutomatic() {
        stopTimer()
        failures = 0
        automatic = Automatic.Ready
        delayedRequests.clear()
        work()
    }

    /** Done with a dictation: send what is due, without interrupting a wait or restarting refused uploads. */
    fun wake() = work()

    /** A newly available network can help transient failures, but not a refused key or disabled history. */
    fun connected() {
        if (automatic != Automatic.Refused && automatic != Automatic.Paused) resumeAutomatic()
        else wake()
    }

    private fun stopTimer() {
        timer?.cancel()
        timer = null
    }

    /** Only this one. When the others are due stays as it is. */
    fun retry(file: File) {
        if (file !in history.unsent.value || active.value == file) return
        delayedRequests -= file
        requested += file
        work()
    }

    /** It is about to be deleted. The others go on. */
    fun cancel(file: File) {
        requested -= file
        delayedRequests -= file
        setAside += file
        if (active.value != file) return
        stop()
        work()
    }

    /** Nothing is sent until the next [restart] or [retry]. */
    fun pause() {
        stopTimer()
        automatic = Automatic.Paused
        requested.clear()
        delayedRequests.clear()
        stop()
    }

    private fun stop() {
        worker?.cancel()
        active.value = null
    }

    private fun work() {
        if (worker?.isActive == true || history.unsent.value.isEmpty()) return
        worker = scope.launch {
            // Expire saved audio even when the queue has no eligible upload.
            withContext(Dispatchers.IO) { history.expire() }
            setAside.retainAll(history.unsent.value.toSet())
            while (true) {
                val file = next() ?: break
                active.value = file
                val goOn = attempt(file)
                active.value = null
                if (!goOn) break
            }
        }
    }

    private fun next(): File? {
        if (!ready()) return null
        val waiting = history.unsent.value
        val waitingSet = waiting.toSet()
        requested.retainAll(waitingSet)
        delayedRequests.retainAll(waitingSet)
        requested.firstOrNull { it !in delayedRequests }?.let { return it }
        if (automatic != Automatic.Ready) return null
        return waiting.find { it.extension == "take" && it !in setAside && history.cached(it) == null }
    }

    /** Whether there is any use in going on with the next one. */
    private suspend fun attempt(file: File): Boolean {
        val generation = credentialsGeneration
        val asked = file in requested
        val error = try {
            read(file)?.let { deliver(file, it) }
            null
        } catch (e: IOException) {
            e
        }
        // One that was stopped can take a moment to end, and must not speak for its successor.
        currentCoroutineContext().ensureActive()
        val code = (error as? GeminiError)?.code
        // The key changed during this request. Give the waiting recording a chance with the new key.
        if ((code == 401 || code == 403) && generation != credentialsGeneration) return true
        if (error != null && error !is StorageFailure && asked) onFailure(error)
        return when {
            code == 401 || code == 403 -> {
                stopTimer()
                automatic = Automatic.Refused
                requested.clear()
                delayedRequests.clear()
                false
            }
            error is StorageFailure || error == null || code != null && code != 429 && code < 500 -> {
                // Something about this one: the others may be fine. Also when it can't be read, or not be deleted: once is enough.
                if (error == null && automatic == Automatic.Ready) failures = 0
                requested -= file
                delayedRequests -= file
                setAside += file
                true
            }
            else -> {
                // Even a requested recording must wait after an unsuccessful attempt.
                if (asked) delayedRequests += file
                later()
                false
            }
        }
    }

    private fun later() {
        stopTimer()
        val wait = waits.getOrNull(failures++)
        if (wait == null) {
            automatic = Automatic.Exhausted
            return
        }
        automatic = Automatic.Waiting
        timer = scope.launch {
            delay(wait)
            timer = null
            automatic = Automatic.Ready
            delayedRequests.clear()
            work()
        }
    }

    /** Null when it's damaged, or was deleted a moment ago. */
    private suspend fun read(file: File) = withContext(Dispatchers.IO) {
        try {
            history.load(file)
        } catch (_: IOException) {
            null
        }
    }
}
