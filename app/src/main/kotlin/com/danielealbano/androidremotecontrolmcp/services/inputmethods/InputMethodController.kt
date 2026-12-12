package com.danielealbano.androidremotecontrolmcp.services.inputmethods

/**
 * One installed input method (keyboard).
 *
 * @property id its id (`package/class`), the one `ime` and Android's settings use.
 * @property packageName the package that provides it.
 * @property label its name as the app gives it (text from that app).
 * @property enabled whether the user (or `ime enable`) enabled it.
 * @property current whether it is the keyboard in use.
 * @property system whether it comes with the system image.
 */
data class InputMethodEntry(
    val id: String,
    val packageName: String,
    val label: String,
    val enabled: Boolean,
    val current: Boolean,
    val system: Boolean,
)

/** What came of a request for Android's keyboard picker. */
enum class PickerOutcome {
    /** The accessibility service saw the picker's window appear. */
    SHOWN,

    /** The accessibility service is not connected: the app can neither open its picker screen nor see the picker. */
    NO_ACCESSIBILITY,

    /** Android did not start the app's picker screen. */
    NOT_STARTED,

    /** The app's picker screen never got the window focus (screen off or locked, or another window kept it). */
    NO_FOCUS,

    /** The picker screen asked for the picker but no picker window appeared in time: Android ignored the request. */
    IGNORED,
}

/** Reads and switches the input methods, without elevation. */
interface InputMethodController {
    /** The installed input methods, with which are enabled and which is current. */
    fun list(): List<InputMethodEntry>

    /** The id of the input method in use, or null when Android reports none. */
    fun currentId(): String?

    /**
     * Switches to the enabled input method [id] through the accessibility service's soft keyboard controller.
     *
     * @return false when the accessibility service is not connected or Android refused the switch.
     */
    fun switchWithAccessibility(id: String): Boolean

    /**
     * Opens Android's keyboard picker from a transparent activity of this app (Android shows the picker only to the
     * focused window), and reports [PickerOutcome.SHOWN] only once the accessibility service sees the picker's window
     * appear (a new window of package `android` up to Android 16, of System UI on Android 17: see [PickerWindows]).
     */
    suspend fun showPicker(): PickerOutcome
}
