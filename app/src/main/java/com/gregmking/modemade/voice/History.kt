package com.gregmking.modemade.voice

import android.content.Context
import androidx.annotation.WorkerThread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** One dictation: the [text] as it was typed. */
data class Said(val at: Long, val text: String)

/** The last dictations, and recordings that are still to be sent. Both stay on this phone and out of its backups. */
class History internal constructor(
    private val folder: File,
    private val vault: Vault,
    recoverDrafts: Boolean = true,
    historyRevision: Long = 0L,
) {
    private val saidFile = File(folder, "recent.enc")
    private val aside = File(folder, "recent.enc.part")
    private val recordings = File(folder, "pending")

    private val pendingResults = java.util.concurrent.ConcurrentHashMap<File, String>()
    private val _bytes = MutableStateFlow(0L)
    val bytes = _bytes.asStateFlow()
    private val _said = MutableStateFlow(read())
    /** Newest first. */
    val said: StateFlow<List<Said>> = _said.asStateFlow()

    private val _unsent = MutableStateFlow(list())
    /** Oldest first, each named after when it was made. */
    val unsent: StateFlow<List<File>> = _unsent.asStateFlow()

    init {
        // Android stopped the app while it wrote these.
        aside.delete()
        recordings.listFiles { file -> file.extension == "part" }?.forEach(File::delete)
        // A retired checkpoint must never be promoted, including if its original file could
        // not be deleted. A marker is removed only after the corresponding draft is gone.
        recordings.listFiles { file -> file.extension == "retired" }?.forEach { retired ->
            val draft = File(recordings, "${retired.nameWithoutExtension}.draft")
            draft.delete()
            if (!draft.exists()) retired.delete()
        }
        recordings.listFiles { file -> file.extension == "draft" }?.forEach { draft ->
            if (Checkpoint.retirementOf(draft).exists()) return@forEach
            val revision = draft.nameWithoutExtension.substringAfter('.', "0").toLongOrNull()
            if (!recoverDrafts || revision != historyRevision) {
                // Saving may have been turned off (and back on) just before the process stopped.
                Checkpoint(draft, vault).apply { retire(); discard() }
            } else {
                val recovered = File(recordings, "${draft.madeAt}.recover")
                if (draft.length() < Checkpoint.FRAME || File(recordings, "${draft.madeAt}.take").exists()) draft.delete()
                else draft.renameTo(recovered)
            }
        }
        expire()
        // A crash between the transcript rename and retiring the audio must not send it twice.
        _unsent.value.filter { file -> _said.value.any { it.at == file.madeAt } }.forEach(::drop)
    }

    /** Recordings are kept for a week. The button's service can run for longer than that. */
    @Synchronized
    fun expire(now: Long = System.currentTimeMillis()) {
        list().filter { it.lastModified() < now - java.util.concurrent.TimeUnit.DAYS.toMillis(7) }.forEach(File::delete)
        _unsent.value = list()
    }

    @Synchronized
    fun add(new: Said) = write((listOf(new) + _said.value.filterNot { it.at == new.at }).take(MOST))

    @Synchronized
    internal fun checkpoint(at: Long, historyRevision: Long = 0L): Checkpoint? {
        if (!recordings.isReady() || !fits(MAX_AUDIO) || _unsent.value.any { it.madeAt == at }) return null
        val name = if (historyRevision == 0L) "$at" else "$at.$historyRevision"
        val draft = File(recordings, "$name.draft")
        if (draft.exists() || Checkpoint.retirementOf(draft).exists()) return null
        return Checkpoint(draft, vault)
    }

    private fun fits(bytes: Int) = _unsent.value.size < MAX_FILES && _bytes.value + bytes + 16_384 <= BUDGET

    @Synchronized
    fun remove(at: Long) = write(_said.value.filterNot { it.at == at })

    fun cached(file: File) = pendingResults[file]

    @Synchronized
    fun complete(file: File, text: String): Boolean {
        if (file !in _unsent.value) return false
        if (text.isNotBlank() && !add(Said(file.madeAt, text))) {
            pendingResults[file] = text
            throw StorageFailure()
        }
        drop(file)
        return true
    }

    @Synchronized
    fun clear() {
        _said.value = emptyList()
        // Deleted rather than written anew, which takes room.
        saidFile.delete()
        aside.delete()
    }

    /** Null when there is no room for it. */
    @Synchronized
    fun save(recording: Recording, at: Long = System.currentTimeMillis()): File? {
        if (!recordings.isReady() || !fits(recording.size)) return null
        var name = at
        while (_unsent.value.any { it.madeAt == name } || _said.value.any { it.at == name }) name++
        val file = File(recordings, "$name.take")
        return try {
            recording.save(file, vault)
            _unsent.value = list()
            file.takeIf(File::exists)
        } catch (_: IOException) {
            null
        }
    }

    /** Keeps a recording that was cut off, unless its text made it. False when it could not be kept. */
    @Synchronized
    fun rescue(recording: Recording, at: Long) = _said.value.any { it.at == at } || save(recording, at) != null

    suspend fun savePending(recording: Recording, at: Long = System.currentTimeMillis()): File? {
        var pending: File? = null
        try {
            withContext(Dispatchers.IO) { pending = save(recording, at) }
            return pending
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) { pending?.let(::drop) }
            throw cancel
        }
    }

    @Synchronized
    fun drop(recording: File) {
        pendingResults.remove(recording)
        recording.delete()
        _unsent.value = list()
    }

    fun load(file: File): Recording? {
        if (file !in unsent.value) return null
        return if (file.extension == "recover") Checkpoint.read(file, vault) else Recording.read(file, vault)
    }

    private fun File.isReady() = isDirectory || mkdirs()

    private fun list() = recordings.listFiles { file -> file.extension == "take" || file.extension == "recover" }
        .orEmpty().sortedBy(File::madeAt).also { files ->
            _bytes.value = files.sumOf(File::length)
            pendingResults.keys.retainAll(files.toSet())
        }

    private fun read(): List<Said> = try {
        val all = JSONArray(vault.decrypt(saidFile.readBytes(), "history").decodeToString())
        List(all.length()) { i -> all.getJSONObject(i).run { Said(getLong("at"), getString("text")) } }
    } catch (_: IOException) {
        emptyList()
    } catch (_: JSONException) {
        emptyList()
    }

    private fun write(all: List<Said>): Boolean {
        val json = JSONArray(all.map { JSONObject().put("at", it.at).put("text", it.text) })
        try {
            aside.writeBytes(vault.encrypt(json.toString().toByteArray(), "history"))
            if (!aside.renameTo(saidFile)) return false
            _said.value = all
            return true
        } catch (_: IOException) {
            return false
        } finally {
            aside.delete()
        }
    }

    companion object {
        const val MOST = 10
        const val BUDGET = 128L * 1024 * 1024
        const val MAX_FILES = 100
        @Volatile private var shared: History? = null

        /** Null until it was read from storage, which [of] does. */
        val loaded get() = shared

        /** The keyboard button and the app's screens look at the same one. Reads from storage the first time. */
        @WorkerThread
        fun of(context: Context): History = shared ?: synchronized(this) {
            shared ?: Settings(context).let { settings ->
                History(context.applicationContext.noBackupFilesDir, Vault.of(context),
                    recoverDrafts = settings.saveHistory, historyRevision = settings.historyRevision,
                )
            }.also { shared = it }
        }
    }
}

class StorageFailure : IOException("Unable to store recovered text")

// Drafts include the saving-settings revision; the authenticated audio purpose still uses the take's time.
val File.madeAt get() = (if (extension == "draft") nameWithoutExtension.substringBefore('.') else nameWithoutExtension).toLongOrNull() ?: 0L
