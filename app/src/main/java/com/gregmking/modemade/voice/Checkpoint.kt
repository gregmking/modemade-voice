package com.gregmking.modemade.voice

import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Append only whole authenticated intervals. A crash can leave one incomplete trailing interval.
 * Live files never enter the outbox. On a cold start they become manual recovery items. */
internal class Checkpoint(private val file: File, private val vault: Vault) {
    private var offset = 0
    private var failed = false
    @Volatile private var retired = false
    /** Only opens and renames/unlinks the file, never encrypts, writes or syncs audio under this lock. */
    private val opening = Any()
    private val retiredFile = retirementOf(file)

    @Synchronized
    fun append(recording: Recording, until: Int = recording.size): Boolean {
        try {
            while (!retired && !failed && offset + INTERVAL <= until) {
                val encrypted = vault.encrypt(recording.slice(offset, offset + INTERVAL), "draft:${file.madeAt}:$offset")
                val stream = synchronized(opening) {
                    if (retired) return false
                    FileOutputStream(file, true)
                }
                stream.use {
                    it.write(encrypted)
                    it.fd.sync()
                }
                offset += INTERVAL
            }
            return !retired && !failed
        } catch (_: IOException) {
            // Stop appending, but an earlier complete interval can still be recoverable if public.
            failed = true
            return false
        }
    }

    /** A stop target is not yet known to be public. Leave a durable exclusion marker until it is. */
    fun holdRecovery() {
        synchronized(opening) {
            if (retired) return
            try {
                retiredFile.createNewFile()
            } catch (_: IOException) {
                // If temporarily withholding is impossible, retire instead of risking recovery.
                retire()
            }
        }
    }

    /** A public stop target has been confirmed. Never release a permanently retired draft. */
    fun releaseRecovery() {
        synchronized(opening) {
            if (!retired) retiredFile.delete()
        }
    }

    /**
     * Make the draft unrecoverable before returning (and before queuing cleanup). Only short
     * metadata operations happen here, so a privacy change need not wait for encryption or
     * fd.sync(). An already-open stream may write to the renamed/unlinked inode; it cannot
     * recreate the original path, because opening the stream shares this lock.
     */
    fun retire() {
        retired = true
        synchronized(opening) {
            if (!file.exists() || file.renameTo(retiredFile) || file.delete()) return
            // If neither move nor unlink works, leave a marker that cold-start recovery honors.
            try {
                retiredFile.createNewFile()
            } catch (_: IOException) {
                Log.w("ModemadeVoice", "Unable to retire a recording checkpoint")
            }
        }
    }

    @Synchronized
    fun discard() {
        file.delete()
        // Keep the marker while an original draft remains, even when deletion fails.
        if (!file.exists()) retiredFile.delete()
    }

    companion object {
        const val INTERVAL = 5 * BYTES_PER_SECOND
        const val FRAME = INTERVAL + 28

        fun retirementOf(draft: File) = File(draft.parentFile, "${draft.nameWithoutExtension}.retired")

        fun read(file: File, vault: Vault): Recording? {
            if (file.length() !in FRAME.toLong()..(MAX_AUDIO / INTERVAL * FRAME).toLong()) return null
            val recording = Recording()
            java.io.DataInputStream(file.inputStream()).use { input ->
                val block = ByteArray(FRAME)
                repeat((file.length() / FRAME).toInt()) {
                    input.readFully(block)
                    recording.add(vault.decrypt(block, "draft:${file.madeAt}:${recording.size}"))
                }
            }
            return recording.apply { freeze() }
        }
    }
}
