package com.gregmking.modemade.voice

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import java.io.IOException
import androidx.core.content.edit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/** Kept in the app's private storage and left out of backups (allowBackup is off), since it holds the API key. */
class Settings(context: Context) {
    private val app = context.applicationContext
    private val prefs = context.applicationContext.getSharedPreferences("dictation", Context.MODE_PRIVATE)

    private val vault = Vault.of(context)
    val hasKey get() = prefs.contains(KEY)

    /** Encrypted, and different each time one is saved. Only good for noticing that. */
    internal val sealedKey get() = prefs.getString(KEY, null)

    var geminiKey: String
        get() {
            val encoded = prefs.getString(KEY, null) ?: return ""
            return try {
                vault.decrypt(Base64.decode(encoded, Base64.NO_WRAP), KEY).decodeToString().takeIf(::validKey).orEmpty()
            } catch (_: IOException) {
                ""
            } catch (_: IllegalArgumentException) {
                ""
            }
        }
        set(value) {
            val key = value.trim()
            if (key.isNotEmpty() && !validKey(key)) return
            val encoded = try {
                if (key.isEmpty()) null else Base64.encodeToString(vault.encrypt(key.toByteArray(), KEY), Base64.NO_WRAP)
            } catch (_: IOException) {
                return
            }
            prefs.edit { putString(KEY, encoded); remove("trouble") }
            SearchRecognizer.offer(app, hasKey)
        }

    private companion object {
        const val KEY = "gemini_key"
        const val VOCABULARY = "vocabulary"
    }

    var verbatim: Boolean
        get() = prefs.getBoolean("verbatim", false)
        set(value) = prefs.edit { putBoolean("verbatim", value) }

    /** Show what is heard while talking. Never in private fields. */
    var liveWords: Boolean
        get() = prefs.getBoolean("live_words", false)
        set(value) = prefs.edit { putBoolean("live_words", value) }

    fun vocabulary(): List<String> {
        val encoded = prefs.getString(VOCABULARY, null) ?: return emptyList()
        val bytes = try {
            Base64.decode(encoded, Base64.NO_WRAP)
        } catch (e: IllegalArgumentException) {
            throw IOException("Unreadable vocabulary", e)
        }
        return vault.decrypt(bytes, VOCABULARY).decodeToString().lines()
    }

    fun saveVocabulary(terms: List<String>): Boolean {
        val encoded = if (terms.isEmpty()) null else {
            val bytes = vault.encrypt(terms.joinToString("\n").toByteArray(), VOCABULARY)
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        }
        return prefs.edit().putString(VOCABULARY, encoded).commit()
    }

    internal fun speechOptions() = SpeechOptions(verbatim, try { vocabulary() } catch (_: IOException) { emptyList() })

    /** What went wrong with the last dictation, if anything. */
    var trouble: Trouble?
        get() = Trouble.entries.find { it.name == prefs.getString("trouble", null) }
        set(value) = prefs.edit { putString("trouble", value?.name) }

    /** Something new each time a setting changes, also when the keyboard button's service does it. */
    val changes: Flow<Unit> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate()

    /** The button on the phone that starts dictation, if one was chosen. */
    var actionKey: KeyIdentity?
        get() = KeyIdentity.parse(prefs.getString("action_key", null))
        set(value) = prefs.edit { putString("action_key", value?.toString()) }

    /** Hold to talk, or press to start and stop. */
    var actionHold: Boolean
        get() = actionCanHold && prefs.getBoolean("action_hold", true)
        set(value) = prefs.edit { putBoolean("action_hold", value) }

    var actionCanHold: Boolean
        get() = prefs.getBoolean("action_can_hold", true)
        set(value) = prefs.edit { putBoolean("action_can_hold", value) }

    /** Without a field to put it in, the text goes to the clipboard. When this is off, that takes a tap. */
    var autoCopy: Boolean
        get() = prefs.getBoolean("auto_copy", true)
        set(value) = prefs.edit { putBoolean("auto_copy", value) }

    /** A take must not resume saving after an off/on toggle, even if a listener coalesces the changes. */
    internal val historyRevision get() = prefs.getLong("history_revision", 0L)

    var saveHistory: Boolean
        get() = prefs.getBoolean("history", true)
        // A completed disable must survive a process kill before the service observes it.
        // The preference file is small; persist only the disabling transition synchronously.
        set(value) = prefs.edit(commit = !value) {
            if (!value && saveHistory) putLong("history_revision", historyRevision + 1)
            putBoolean("history", value)
        }

    var showPreview: Boolean
        get() = prefs.getBoolean("preview", true)
        set(value) = prefs.edit { putBoolean("preview", value) }

    var setUp: Boolean
        get() = prefs.getBoolean("set_up", false)
        set(value) = prefs.edit { putBoolean("set_up", value) }
}

internal fun validKey(key: String) = key.length in 1..512 && key.all { it.code in 33..126 }
