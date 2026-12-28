package com.gregmking.modemade.voice

import android.accessibilityservice.AccessibilityService
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import androidx.annotation.WorkerThread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Where the cursor was when a take was started or stopped, and the text around it (null where the app doesn't tell). */
internal class Target(val spot: Spot, val epoch: Long, val revision: Long, val around: Around? = null, val place: Place = Place()) {
    /** The app asks keyboards not to remember what is typed there, as in a private browser tab, or nobody can tell. */
    val secret get() = spot != Spot.None && spot != Spot.Field
}

/** Knows the field the cursor is in, and puts text there at most once. Main thread only. */
internal class TranscriptDelivery(
    private val service: AccessibilityService,
    private val scope: CoroutineScope,
    /** Not on a locked phone, or with the screen off. */
    private val awake: () -> Boolean,
    private val timing: (String) -> Unit,
) {
    val editor = EditorSession()
    private var field: EditorInfo? = null
    private val reads = Dispatchers.IO.limitedParallelism(2)
    private val connection get() = service.inputMethod?.currentInputConnection

    /** Whether the cursor is in a field that takes text now. */
    val eligible get() = Spot.of(field).takesText && awake()
    val connected get() = connection != null

    fun focus(info: EditorInfo) {
        editor.invalidate()
        field = info
    }

    fun blur() {
        editor.invalidate()
        field = null
    }

    /** What the cursor is in. Without a field, that takes a look at the app in front. */
    suspend fun here(): Spot {
        // An app that is just coming back, from under the shade for one, takes a moment to have the focus.
        repeat(8) {
            val spot = glance()
            if (spot != Spot.Unknown) return spot
            delay(60)
        }
        return glance()
    }

    private suspend fun glance(): Spot {
        val info = field?.takeIf { connected }
        if (info != null) return Spot.of(info)
        val look = scope.async(reads) {
            try {
                front()
            } catch (_: RuntimeException) {
                Spot.Unknown
            }
        }
        return try {
            withTimeoutOrNull(500) { look.await() } ?: Spot.Unknown
        } finally {
            look.cancel()
        }
    }

    @WorkerThread
    private fun front(): Spot {
        val root = service.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused }?.root
        return when {
            root == null -> Spot.Unknown
            root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isPassword == true -> Spot.Password
            else -> Spot.None
        }
    }

    /** Where the cursor is at this moment. The other app can take seconds to say what is around it: everything else goes on. */
    fun note(): Deferred<Target> {
        val info = field?.takeIf { connected }
        val epoch = editor.epoch
        val revision = editor.revision
        return scope.async {
            if (info == null) return@async Target(here(), epoch, revision)
            val known = if (info.inputType == InputType.TYPE_NULL) null else around()
            Target(Spot.of(info), epoch, revision, known, Place.of(info))
        }
    }

    fun unchanged(since: Target) = editor.epoch == since.epoch && editor.revision == since.revision && !editor.composing

    /** Types [text] at the cursor. Returns true only after confirming the edit. From [dispatched] on, it may be there. */
    suspend fun insert(target: Target, text: String, dispatched: () -> Unit): Boolean {
        val before = around() ?: return false
        val connection = connection ?: return false
        if (!eligible || editor.epoch != target.epoch || !editor.unchanged(target.revision, target.around, before)) return false
        val fitted = if (Place.literal(checkNotNull(field).inputType)) text else Tidy.fit(text, before.before, before.after)
        dispatched()
        timing("commit")
        try {
            connection.commitText(fitted, 1, null)
        } catch (_: RuntimeException) {
            return false // The app may still have got it, so it isn't sent again.
        }
        repeat(3) {
            delay(65)
            if (editor.epoch != target.epoch) return false
            val now = around(300 + fitted.length)
            if (editor.epoch == target.epoch && editor.confirms(before, fitted, now)) return true
        }
        return false
    }

    private suspend fun around(before: Int = 300): Around? {
        if (!eligible || field?.inputType == InputType.TYPE_NULL) return null
        val epoch = editor.epoch
        val connection = connection ?: return null
        val read = scope.async(reads) {
            val near = runCatching { connection.getSurroundingText(before, 100, 0) }.getOrNull() ?: return@async null
            val text = near.text.toString()
            val start = minOf(near.selectionStart, near.selectionEnd)
            val end = maxOf(near.selectionStart, near.selectionEnd)
            if (start < 0 || end > text.length) return@async null
            Around(text.substring(0, start), text.substring(end), text.substring(start, end), if (near.offset < 0) -1 else near.offset + start)
        }
        return try {
            withTimeoutOrNull(300) { read.await() }?.takeIf { editor.epoch == epoch && eligible }
        } finally {
            read.cancel()
        }
    }
}
