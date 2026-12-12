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
    private val pickerScreen = WindowSnapshot(2, "com.danielealbano.androidremotecontrolmcp.gms.debug")
    private val oldSystemDialog = WindowSnapshot(3, "android")
    private val picker = WindowSnapshot(4, "android")
    private val noRoot = WindowSnapshot(5, null)

    @Test
    @DisplayName("keeps only the system server's windows")
    fun systemWindowIds() {
        assertEquals(setOf(3, 4), PickerWindows.systemWindowIds(listOf(launcher, oldSystemDialog, picker, noRoot)))
    }

    @Test
    @DisplayName("a system window already on the screen, or an app window, is not the picker")
    fun onlyNewSystemWindows() {
        val baseline = setOf(oldSystemDialog.id)

        assertFalse(PickerWindows.hasNewSystemWindow(baseline, listOf(launcher, pickerScreen, oldSystemDialog)))
        assertTrue(PickerWindows.hasNewSystemWindow(baseline, listOf(launcher, oldSystemDialog, picker)))
    }

    @Test
    @DisplayName("waits until the picker window appears")
    fun waitsForPicker() =
        runTest {
            var reads = 0
            val read: () -> List<WindowSnapshot> = {
                reads++
                if (reads < 4) listOf(launcher, pickerScreen) else listOf(pickerScreen, picker)
            }

            val seen = PickerWindows.awaitNewSystemWindow(emptySet(), TIMEOUT_MS, read) { false }

            assertTrue(seen)
            assertEquals(4, reads)
            assertEquals(3 * PickerWindows.POLL_MS, currentTime)
        }

    @Test
    @DisplayName("gives up at the timeout when no picker window appears")
    fun timesOut() =
        runTest {
            val seen = PickerWindows.awaitNewSystemWindow(emptySet(), TIMEOUT_MS, { listOf(pickerScreen) }) { false }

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

            val seen = PickerWindows.awaitNewSystemWindow(emptySet(), TIMEOUT_MS, read) { closed }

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
                if (reads == 1) listOf(launcher) else listOf(picker)
            }

            val seen = PickerWindows.awaitNewSystemWindow(emptySet(), TIMEOUT_MS, read) { reads >= 1 }

            assertTrue(seen)
        }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
