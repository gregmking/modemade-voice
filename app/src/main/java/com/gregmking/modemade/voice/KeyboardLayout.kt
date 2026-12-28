package com.gregmking.modemade.voice

import android.graphics.Rect
import android.graphics.Region
import android.graphics.RegionIterator

/**
 * What Android tells about an open keyboard. [keys] and [frame], the window, are on the screen. The rest is relative to the window:
 * its own bounds, the [row] of navigation controls below the keys, and in it the [arrow] that hides the keyboard and the [switcher].
 * Nothing tells where the bar for gestures is, but it is always in the middle, and [handle] wide.
 */
internal class KeyboardLayout(
    private val keys: Rect, private val frame: Rect, private val window: Rect,
    private val row: Rect?, private val arrow: Rect?, private val switcher: Rect?, private val handle: Int,
) {
    /**
     * Where the button goes, relative to the window. Android's row has two ends alike, one for the arrow and one for the switcher.
     * The button takes the second while there is no switcher, or else what is free beside the arrow. Null when neither will do, or
     * without an arrow to go by: a guess could cover something, and nobody could move the button.
     */
    fun slot(density: Float): Rect? {
        val line = line(density) ?: return null
        val arrow = arrow?.takeIf { Rect.intersects(line, it) } ?: return null
        val middle = window.centerX() - handle / 2 to window.centerX() + (handle + 1) / 2
        // From here on as if the arrow were at the left.
        val mirrored = arrow.centerX() > line.centerX()
        fun flip(x: Int) = line.left + line.right - x
        val inner = if (mirrored) flip(arrow.left) else arrow.right
        val center = if (mirrored) arrow.centerX() else flip(arrow.centerX())
        val (from, to) = if (mirrored) flip(middle.second) to flip(middle.first) else middle
        val full = (KeyboardBar.WIDTH * density).toInt()
        val least = (LEAST_WIDTH * density).toInt()

        val left: Int
        val width: Int
        if (switcher == null || !Rect.intersects(line, switcher)) {
            width = minOf(full, 2 * (center - to), 2 * (line.right - center))
            left = center - width / 2
        } else {
            val space = from - inner
            width = minOf(full, space)
            left = inner + minOf((GAP * density).toInt(), (space - width) / 2)
        }
        if (width < least) return null
        val start = if (mirrored) flip(left + width) else left
        return Rect(start, line.top, start + width, line.bottom)
    }

    /** Where something in the window is on the screen. */
    fun onScreen(area: Rect) = Rect(area).apply { offset(frame.left - window.left, frame.top - window.top) }

    /** The part of the navigation row that is level with its controls. */
    private fun line(density: Float): Rect? {
        if (keys.isEmpty || window.isEmpty || frame.isEmpty || keys.width() < LEAST_ROW * density) return null
        val local = Rect(keys).apply { offset(window.left - frame.left, window.top - frame.top) }
        val floating = keys.width() < window.width() * 0.9f
        val area = when {
            // Beside a keyboard that floats, the row can be elsewhere on the screen.
            row != null && (!floating || Rect.intersects(row, local)) -> Rect(row)
            arrow != null && !floating -> Rect(local.left, arrow.top, local.right, arrow.bottom)
            else -> return null
        }
        if (!area.intersect(window) || area.width() < LEAST_ROW * density || area.height() < LEAST_HEIGHT * density) return null
        val center = (arrow?.takeIf { Rect.intersects(area, it) } ?: area).centerY()
        val height = minOf((HEIGHT * density).toInt(), area.height())
        area.top = (center - height / 2).coerceIn(area.top, area.bottom - height)
        area.bottom = area.top + height
        return area
    }

    companion object {
        /** As wide as the bar for gestures is on any phone known so far, in dp. */
        const val WIDEST_HANDLE = 132
        private const val LEAST_ROW = 180
        private const val HEIGHT = 48
        private const val LEAST_HEIGHT = 32
        /** To be hit at all. */
        private const val LEAST_WIDTH = 44
        private const val GAP = 8
    }
}

/**
 * Where the keyboard is, among all that its window takes taps for. Beside a keyboard that floats, that can be a strip along
 * the bottom of the screen, or something that pops up from a key.
 */
fun keyboardIn(taps: Region): Rect {
    val bands = ArrayList<Rect>()
    val each = RegionIterator(taps)
    val band = Rect()
    while (each.next(band)) bands += Rect(band)
    val main = bands.maxByOrNull { it.width().toLong() * it.height() } ?: return Rect()
    // A region comes in bands from top to bottom. Those of the keyboard touch, and are at least as wide as the largest.
    val found = Rect(main)
    fun belongs(it: Rect) = it.left <= main.left && it.right >= main.right
    for (it in bands.sortedByDescending { it.bottom }) if (it.bottom == found.top && belongs(it)) found.top = it.top
    for (it in bands.sortedBy { it.top }) if (it.top == found.bottom && belongs(it)) found.bottom = it.bottom
    return found
}
