package com.gregmking.modemade.voice

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.Region
import android.hardware.display.DisplayManager
import android.util.Log
import android.view.Choreographer
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.WorkerThread
import androidx.core.util.size
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Finds the open keyboard, and keeps the button on it for as long as there is a safe place. Main thread only. */
internal class KeyboardController(private val service: AccessibilityService, private val scope: CoroutineScope, private val host: Host) {
    interface Host {
        /** The keyboard may have changed, or the phone may have been locked. */
        fun beforeLook()
        /** Whether the cursor is somewhere the button can type. */
        fun eligible(): Boolean
        fun onTap()
        /** Whether dictation is word for word. */
        var exact: Boolean
        /** The button has come to rest. */
        fun onSettled()
        /** The keyboard is on another display. */
        fun onDisplay(context: Context, id: Int)
        fun timing(event: String)
    }

    internal var bar = create(service)
        private set
    var mode = KeyboardBar.Mode.Ready
        set(value) {
            field = value
            bar.mode = value
            if (value != KeyboardBar.Mode.Ready) menu.close()
        }
    val visible get() = bar.visible
    private var menu = ModeMenu(service) { host.exact = it }
    /** Where the button is on the screen. */
    private var spot: Rect? = null

    private var active = false
    private var displayId = -1
    private var configuration = Configuration(service.resources.configuration)
    /** The keyboard's window, and where the keyboard is on the screen. Null while it is closed. */
    private var lastFound: Pair<Int, Rect>? = null
    private var measured: Job? = null
    /** The keyboard has to be looked up, or something changed while it was. */
    private var again = false
    private var againSettled = false
    private var recheck: Job? = null
    private var pending = false
    private val frame = Choreographer.FrameCallback {
        pending = false
        update()
    }

    private fun create(context: Context) = KeyboardBar(service, context).apply {
        onMain = host::onTap
        onHold = { spot?.let { menu.show(it, host.exact) } }
    }

    fun start() {
        active = true
        update()
    }

    fun haptic(kind: Int) = bar.haptic(kind)

    /** With the next frame, and once more when nothing changes any more. */
    fun schedule() {
        if (pending || !active) return
        pending = true
        Choreographer.getInstance().postFrameCallback(frame)
        recheck?.cancel()
        recheck = scope.launch {
            delay(160)
            update(settled = true)
            host.onSettled()
        }
    }

    /** A turned phone keeps its button. Other sizes, colors or directions need a new one. */
    fun configure(new: Configuration) {
        if (configuration.diff(new) and REBUILD != 0) displayId = -1
        configuration = Configuration(new)
        schedule()
    }

    /** The cursor is nowhere the button can type. */
    fun unavailable() {
        measured?.cancel()
        leave()
    }

    /** No keyboard to be on, or no safe place on it. */
    fun leave() {
        lastFound = null
        menu.close()
        if (bar.visible) host.timing("hide")
        bar.hide()
    }

    fun release() {
        active = false
        Choreographer.getInstance().removeFrameCallback(frame)
        recheck?.cancel()
        measured?.cancel()
        menu.close()
        bar.release()
    }

    fun update(settled: Boolean = false) {
        if (!active) return
        host.beforeLook()
        if (!host.eligible()) return unavailable()
        // A question that Android is still answering can't be taken back. What changed meanwhile is asked after it.
        again = true
        againSettled = againSettled || settled
        if (measured?.isActive == true) return
        measured = scope.launch {
            while (again) {
                val thorough = againSettled
                again = false
                againSettled = false
                val known = lastFound.takeIf { bar.visible }
                val found = withContext(Dispatchers.IO) {
                    try {
                        look(known, thorough)
                    } catch (_: RuntimeException) {
                        null
                    }
                }
                if (host.eligible()) place(found, thorough) else leave()
            }
        }
    }

    /** The open keyboard as Android describes it. The [layout] is only there if it was asked for. */
    private class Found(val window: AccessibilityWindowInfo, val keys: Rect) {
        val identity = window.id to keys
        var layout: KeyboardLayout? = null
    }

    /**
     * Null when no keyboard is open. Never on the main thread: right after the service is switched on, Android can take five
     * seconds to answer. Unless [settled], it asks no more than it has to about the keyboard that is [known].
     */
    @WorkerThread
    private fun look(known: Pair<Int, Rect>?, settled: Boolean): Found? {
        val displays = service.windowsOnAllDisplays
        val keyboard = (0 until displays.size).asSequence().flatMap { displays.valueAt(it).asSequence() }
            .filter { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }.singleOrNull() ?: return null
        val found = Found(keyboard, keyboardIn(Region().also(keyboard::getRegionInScreen)))
        if (found.keys.isEmpty) return null
        if (found.identity == known && !settled) return found
        val root = keyboard.root ?: return found
        fun bounds(id: String) = root.findAccessibilityNodeInfosByViewId(id).firstOrNull { it.isVisibleToUser }
            ?.let { Rect().also(it::getBoundsInWindow) }?.takeUnless { it.isEmpty }
        // Android draws these for every keyboard. Their names are its own business, so any of them may be missing.
        found.layout = KeyboardLayout(
            keys = found.keys, frame = Rect().also(root::getBoundsInScreen), window = Rect().also(root::getBoundsInWindow),
            row = bounds("android:id/input_method_navigation_bar_view"),
            arrow = bounds("android:id/input_method_nav_back"),
            switcher = bounds("android:id/input_method_nav_ime_switcher"),
            handle = handleWidth(),
        )
        return found
    }

    /** The bar for gestures belongs to the system and is in no window's content. Its width differs by phone. */
    @SuppressLint("DiscouragedApi")
    private fun handleWidth(): Int {
        val widest = (KeyboardLayout.WIDEST_HANDLE * service.resources.displayMetrics.density).toInt()
        return try {
            val system = service.createPackageContext(SYSTEM_UI, 0).resources
            system.getDimensionPixelSize(system.getIdentifier("navigation_home_handle_width", "dimen", SYSTEM_UI))
        } catch (_: PackageManager.NameNotFoundException) {
            widest
        } catch (_: Resources.NotFoundException) {
            widest
        }
    }

    private fun place(found: Found?, settled: Boolean) {
        if (found == null) return leave()
        if (displayId != found.window.displayId && !moveTo(found.window.displayId)) return leave()
        if (lastFound == found.identity && !settled && bar.visible) return
        if (lastFound?.first != found.window.id) bar.hide()
        lastFound = found.identity
        val slot = found.layout?.slot(bar.strip.resources.displayMetrics.density)
        if (slot == null) {
            if (settled) leave() else if (recheck?.isActive != true) schedule()
            return
        }
        try {
            val attaching = !bar.visible
            val now = found.layout?.onScreen(slot)
            if (now != spot) menu.close()
            spot = now
            bar.show(found.window.id, slot)
            host.timing("${if (attaching) "attach" else "layout"} $slot")
            host.onSettled()
        } catch (e: RuntimeException) {
            Log.w("ModemadeVoice", "Attachment failed: ${e.javaClass.simpleName}")
            bar.release()
            displayId = -1
            leave()
        }
    }

    /** Whether there is now a bar for the display with this [id]. */
    private fun moveTo(id: Int): Boolean {
        val display = service.getSystemService(DisplayManager::class.java).getDisplay(id) ?: return false
        val context = try {
            service.createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null)
        } catch (_: RuntimeException) {
            return false
        }
        bar.release()
        bar = create(context).also { it.mode = mode }
        menu.close()
        menu = ModeMenu(context) { host.exact = it }
        host.onDisplay(context, id)
        displayId = id
        lastFound = null
        return true
    }

    private companion object {
        const val SYSTEM_UI = "com.android.systemui"
        const val REBUILD = ActivityInfo.CONFIG_DENSITY or ActivityInfo.CONFIG_LAYOUT_DIRECTION or ActivityInfo.CONFIG_UI_MODE or
            ActivityInfo.CONFIG_FONT_SCALE or ActivityInfo.CONFIG_LOCALE or
            ActivityInfo.CONFIG_ASSETS_PATHS // a new wallpaper
    }
}
