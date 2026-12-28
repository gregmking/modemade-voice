package com.gregmking.modemade.voice

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Rect
import android.graphics.Region
import android.view.SurfaceControl
import android.view.SurfaceControlViewHost
import android.view.View
import android.window.InputTransferToken

/** One surface for drawing and input. All coordinates are relative to the IME window. */
internal class KeyboardSurface(private val service: AccessibilityService, context: Context, private val view: View) {
    private val host = SurfaceControlViewHost(context, context.display, null as InputTransferToken?)
    private var content: SurfaceControlViewHost.SurfacePackage? = null
    private var parent: Int? = null
    private var bounds = Rect()

    fun show(id: Int, rect: Rect) {
        if (parent == id && bounds == rect) return
        val layout = SurfaceControlViewHost.LayoutParams(rect.width(), rect.height(), false).apply { title = "Modemade Voice" }
        if (content == null) {
            host.setView(view, layout)
            content = checkNotNull(host.surfacePackage)
        } else if (rect.width() != bounds.width() || rect.height() != bounds.height()) {
            host.relayout(layout)
        }
        val surface = checkNotNull(content).surfaceControl
        if (parent != id) {
            hide()
            service.attachAccessibilityOverlayToWindow(id, surface)
        }
        SurfaceControl.Transaction().use {
            it.setPosition(surface, rect.left.toFloat(), rect.top.toFloat()).setLayer(surface, 1).setVisibility(surface, true).apply()
        }
        bounds = Rect(rect)
        parent = id
    }

    fun hide() {
        parent = null
        view.rootSurfaceControl?.setTouchableRegion(Region())
        content?.surfaceControl?.let { surface ->
            SurfaceControl.Transaction().use { it.setVisibility(surface, false).apply() }
        }
    }

    fun release() {
        try {
            content?.surfaceControl?.let { surface ->
                SurfaceControl.Transaction().use { it.setVisibility(surface, false).reparent(surface, null).apply() }
            }
        } finally {
            content?.release()
            host.release()
        }
    }
}
