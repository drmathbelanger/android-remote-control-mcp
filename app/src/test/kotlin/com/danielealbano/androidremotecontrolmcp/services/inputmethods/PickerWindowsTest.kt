package com.danielealbano.androidremotecontrolmcp.services.inputmethods

import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("PickerWindows")
class PickerWindowsTest {
    private val launcher = WindowSnapshot(1, "com.google.android.apps.nexuslauncher")
    private val pickerScreen = WindowSnapshot(2, "com.danielealbano.androidremotecontrolmcp.gms.debug", focused = true)
    private val oldSystemDialog = WindowSnapshot(3, "android")
    private val systemPicker = WindowSnapshot(4, "android")
    private val statusBar = WindowSnapshot(5, "com.android.systemui")
    private val systemUiPicker = WindowSnapshot(6, "com.android.systemui", focused = true)
    private val headsUp = WindowSnapshot(7, "com.android.systemui", focused = false)
    private val titledPicker = WindowSnapshot(8, null, title = "IME Switcher Menu")
    private val noRoot = WindowSnapshot(9, null)

    @Test
    @DisplayName("recognizes the picker of Android 13 to 16 and of Android 17")
    fun recognizesPickers() {
        assertTrue(PickerWindows.isPickerWindow(systemPicker))
        assertTrue(PickerWindows.isPickerWindow(systemUiPicker))
        assertTrue(PickerWindows.isPickerWindow(titledPicker))
    }

    @Test
    @DisplayName("an app window, an unfocused System UI window or a window without root is not the picker")
    fun rejectsOtherWindows() {
        assertFalse(PickerWindows.isPickerWindow(launcher))
        assertFalse(PickerWindows.isPickerWindow(pickerScreen))
        assertFalse(PickerWindows.isPickerWindow(headsUp))
        assertFalse(PickerWindows.isPickerWindow(noRoot))
    }

    @Test
    @DisplayName("only a window that was not on the screen before the request counts")
    fun onlyNewWindows() {
        val before = listOf(launcher, oldSystemDialog, statusBar.copy(focused = true))
        val baseline = PickerWindows.windowIds(before)

        assertEquals(setOf(1, 3, 5), baseline)
        assertFalse(PickerWindows.hasNewPickerWindow(baseline, before + pickerScreen + headsUp))
        assertTrue(PickerWindows.hasNewPickerWindow(baseline, before + pickerScreen + systemUiPicker))
        assertTrue(PickerWindows.hasNewPickerWindow(baseline, before + systemPicker))
    }

    @Test
    @DisplayName("waits until the picker window appears")
    fun waitsForPicker() =
        runTest {
            var reads = 0
            val read: () -> List<WindowSnapshot> = {
                reads++
                if (reads < 4) listOf(launcher, pickerScreen) else listOf(launcher, systemUiPicker)
            }

            val seen = PickerWindows.awaitNewPickerWindow(setOf(launcher.id), TIMEOUT_MS, read) { false }

            assertTrue(seen)
            assertEquals(4, reads)
            assertEquals(3 * PickerWindows.POLL_MS, currentTime)
        }

    @Test
    @DisplayName("gives up at the timeout when no picker window appears")
    fun timesOut() =
        runTest {
            val read: () -> List<WindowSnapshot> = { listOf(pickerScreen, headsUp) }

            val seen = PickerWindows.awaitNewPickerWindow(emptySet(), TIMEOUT_MS, read) { false }

            assertFalse(seen)
            assertEquals(TIMEOUT_MS, currentTime)
        }

    @Test
    @DisplayName("stops after one last read when the picker screen closed")
    fun stopsWhenScreenClosed() =
        runTest {
            var closed = false
            var reads = 0
            val read: () -> List<WindowSnapshot> = {
                reads++
                closed = reads >= 2
                listOf(launcher)
            }

            val seen = PickerWindows.awaitNewPickerWindow(emptySet(), TIMEOUT_MS, read) { closed }

            assertFalse(seen)
            assertEquals(3, reads)
        }

    @Test
    @DisplayName("a picker seen on the last read still counts")
    fun lastReadCounts() =
        runTest {
            var reads = 0
            val read: () -> List<WindowSnapshot> = {
                reads++
                if (reads == 1) listOf(launcher) else listOf(titledPicker)
            }

            val seen = PickerWindows.awaitNewPickerWindow(emptySet(), TIMEOUT_MS, read) { reads >= 1 }

            assertTrue(seen)
        }

    private companion object {
        const val TIMEOUT_MS = 6_000L
    }
}
