package com.danielealbano.androidremotecontrolmcp.services.inputmethods

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One window on the screen as the accessibility service reports it.
 *
 * @property id its accessibility window id.
 * @property packageName the package of its root node, null when it has none.
 * @property focused whether it has the input focus.
 * @property title its window title, null when the accessibility service gives none.
 */
internal data class WindowSnapshot(
    val id: Int,
    val packageName: String?,
    val focused: Boolean = false,
    val title: String? = null,
)

/**
 * Finds Android's keyboard picker among the windows that were not on the screen before the request. Up to Android 16
 * the picker is a dialog of the system server (package `android`; the accessibility service reports its window type
 * `TYPE_INPUT_METHOD_DIALOG` as an application window). On Android 17 it is a window of System UI
 * (`com.android.systemui`, window title `IME Switcher Menu`) that takes the focus. So a new window is the picker
 * when it belongs to `android`, when its title is `IME Switcher Menu`, or when it belongs to System UI and has the
 * focus (a System UI window that does not take the focus, such as a heads-up notification, is not).
 */
internal object PickerWindows {
    /** The package of the system server's own windows (the picker up to Android 16). */
    const val SYSTEM_PACKAGE = "android"

    /** The package of System UI (the picker on Android 17). */
    const val SYSTEM_UI_PACKAGE = "com.android.systemui"

    /** The window title of System UI's keyboard picker. */
    const val SWITCHER_TITLE = "IME Switcher Menu"

    /** How often the windows are read while waiting. */
    const val POLL_MS = 100L

    /** The ids of [windows]. */
    fun windowIds(windows: List<WindowSnapshot>): Set<Int> = windows.map { it.id }.toSet()

    /** Whether [window] looks like the keyboard picker (see the class description). */
    fun isPickerWindow(window: WindowSnapshot): Boolean =
        window.packageName == SYSTEM_PACKAGE ||
            window.title == SWITCHER_TITLE ||
            (window.packageName == SYSTEM_UI_PACKAGE && window.focused)

    /** Whether [windows] hold a picker window whose id is not in [baseline]. */
    fun hasNewPickerWindow(
        baseline: Set<Int>,
        windows: List<WindowSnapshot>,
    ): Boolean = windows.any { it.id !in baseline && isPickerWindow(it) }

    /**
     * Reads the windows with [read] every [POLL_MS] until a new picker window appears (true), [timeoutMs] runs out, or
     * [gaveUp] says the picker screen closed (false, after one last read).
     */
    suspend fun awaitNewPickerWindow(
        baseline: Set<Int>,
        timeoutMs: Long,
        read: () -> List<WindowSnapshot>,
        gaveUp: () -> Boolean,
    ): Boolean =
        withTimeoutOrNull(timeoutMs) {
            var closed = gaveUp()
            var appeared = hasNewPickerWindow(baseline, read())
            while (!appeared && !closed) {
                delay(POLL_MS)
                closed = gaveUp()
                appeared = hasNewPickerWindow(baseline, read())
            }
            appeared
        } == true
}
