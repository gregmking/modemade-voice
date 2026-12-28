package com.gregmking.modemade.voice

import java.io.IOException
import java.io.InterruptedIOException

/** Why the last dictation didn't go as it should. The pill only has room for a word or two: the main screen says what. */
enum class Trouble(@androidx.annotation.StringRes val about: Int) {
    Restricted(R.string.error_restricted),
    NoStart(R.string.error_no_start),
    NoControl(R.string.error_control),
    Interrupted(R.string.error_interrupted),
    Silence(R.string.error_silence),
    Key(R.string.error_key),
    Limit(R.string.error_limit),
    Offline(R.string.error_offline),
    Service(R.string.error_service),
    Private(R.string.error_private),
    NoRoom(R.string.error_no_room);

    /** Whether it kept a recording from being sent, and is over once one is. */
    val sending get() = this in listOf(Key, Limit, Offline, Service)

    companion object {
        fun of(e: IOException?) = when ((e as? GeminiError)?.code) {
            401, 403 -> Key
            429 -> Limit
            null -> if (e is InterruptedIOException) Service else Offline
            else -> Service
        }
    }
}
