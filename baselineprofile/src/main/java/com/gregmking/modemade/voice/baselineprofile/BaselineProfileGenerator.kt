package com.gregmking.modemade.voice.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.regex.Pattern

/**
 * Records the code Modemade Voice runs when it opens, when its service starts and on its own screens. Dictation
 * itself needs a keyboard, a voice and a key, which an emulator has none of.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    /** Opening the app at home: the startup profile, and part of the baseline profile. */
    @Test
    fun startup() = rule.collect(packageName = PACKAGE, includeInStartupProfile = true) { openHome() }

    /** Its other screens: the baseline profile only. */
    @Test
    fun journeys() = rule.collect(packageName = PACKAGE, includeInStartupProfile = false) {
        openHome()
        for (screen in listOf("Recent dictations", "Ways to start", "Dictation and privacy", "Setup check")) {
            // A row, or a button beside the page's name, depending on the skin.
            expect(tap(By.text(screen), timeout = 2_000) || tap(By.desc(screen), timeout = 2_000)) { "$screen isn't there" }
            device.waitForIdle()
            flingList()
            device.pressBack()
            expect(device.wait(Until.hasObject(By.text(HOME)), 5_000)) { "Back didn't return home" }
        }
    }

    /** With the microphone allowed and the service on, setup is the welcome, a test of the microphone and the key, which can wait. */
    private fun MacrobenchmarkScope.openHome() {
        device.executeShellCommand("pm grant $PACKAGE android.permission.RECORD_AUDIO")
        device.executeShellCommand("pm grant $PACKAGE android.permission.POST_NOTIFICATIONS")
        device.executeShellCommand("settings put secure enabled_accessibility_services $PACKAGE/$PACKAGE.DictationService")
        device.executeShellCommand("settings put secure accessibility_enabled 1")
        pressHome()
        startActivityAndWait()
        repeat(6) {
            device.wait(Until.hasObject(By.text(Pattern.compile("$HOME|$ONWARD"))), 10_000)
            if (device.hasObject(By.text(HOME))) return
            tap(By.text(Pattern.compile(ONWARD)))
            device.waitForIdle()
        }
        expect(device.hasObject(By.text(HOME))) { "Home didn't open" }
    }

    private fun MacrobenchmarkScope.expect(ok: Boolean, what: () -> String) {
        if (!ok) {
            val screen = ByteArrayOutputStream().also { device.dumpWindowHierarchy(it) }.toString()
            throw AssertionError("${what()}. On screen:\n${screen.take(20_000)}")
        }
    }

    private fun MacrobenchmarkScope.flingList() {
        for (direction in listOf(Direction.DOWN, Direction.UP)) {
            try {
                val list = device.findObject(By.scrollable(true)) ?: return
                list.setGestureMargin(device.displayWidth / 5)
                list.fling(direction)
            } catch (_: StaleObjectException) {
                // The list was redrawn while being found; carry on with the next fling.
            }
            device.waitForIdle()
        }
    }

    /**
     * Taps what [selector] finds within [timeout] ms. The screen keeps redrawing while it settles, which can replace a found element before it's tapped: find it again.
     */
    private fun MacrobenchmarkScope.tap(selector: BySelector, timeout: Long = 5_000): Boolean {
        repeat(3) {
            val found = device.wait(Until.findObject(selector), timeout) ?: return false
            try {
                found.click()
                return true
            } catch (_: StaleObjectException) {
                // Redrawn between finding and tapping: try again.
            }
        }
        return false
    }

    private companion object {
        const val PACKAGE = "com.gregmking.modemade.voice"
        /** A row that every skin's home has. */
        const val HOME = "Ways to start"
        /** What leads through setup, in either skin's words. */
        const val ONWARD = "Set up|Continue|Next|Not now"
    }
}
