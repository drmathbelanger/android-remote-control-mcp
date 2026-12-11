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
     * focused window).
     *
     * @return true when the picker appeared.
     */
    suspend fun showPicker(): Boolean
}
