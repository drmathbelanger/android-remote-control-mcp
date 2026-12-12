package com.danielealbano.androidremotecontrolmcp.services.inputmethods

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One window on the screen as the accessibility service reports it.
 *
 * @property id its accessibility window id.
 * @property packageName the package of its root node, null when it has none.
 */
internal data class WindowSnapshot(
    val id: Int,
    val packageName: String?,
)

/**
 * Finds Android's keyboard picker among the windows. The picker is a dialog of the system server (package `android`;
 * the accessibility service reports its window type `TYPE_INPUT_METHOD_DIALOG` as an application window), so it is a
 * window of package `android` that was not on the screen before the request.
 */
internal object PickerWindows {
    /** The package of the system server's own windows. */
    const val SYSTEM_PACKAGE = "android"

    /** How often the windows are read while waiting. */
    const val POLL_MS = 100L

    /** The ids of the system server's windows among [windows]. */
    fun systemWindowIds(windows: List<WindowSnapshot>): Set<Int> =
        windows.filter { it.packageName == SYSTEM_PACKAGE }.map { it.id }.toSet()

    /** Whether [windows] hold a system server window that is not in [baseline]. */
    fun hasNewSystemWindow(
        baseline: Set<Int>,
        windows: List<WindowSnapshot>,
    ): Boolean = (systemWindowIds(windows) - baseline).isNotEmpty()

    /**
     * Reads the windows with [read] every [POLL_MS] until a new system server window appears (true), [timeoutMs] runs
     * out, or [gaveUp] says the picker screen closed (false, after one last read).
     */
    suspend fun awaitNewSystemWindow(
        baseline: Set<Int>,
        timeoutMs: Long,
        read: () -> List<WindowSnapshot>,
        gaveUp: () -> Boolean,
    ): Boolean =
        withTimeoutOrNull(timeoutMs) {
            var closed = gaveUp()
            var appeared = hasNewSystemWindow(baseline, read())
            while (!appeared && !closed) {
                delay(POLL_MS)
                closed = gaveUp()
                appeared = hasNewSystemWindow(baseline, read())
            }
            appeared
        } == true
}
