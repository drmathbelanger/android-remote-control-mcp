package com.danielealbano.androidremotecontrolmcp.services.display

/**
 * The display settings read from `Settings.System`, `Settings.Global` and [android.app.UiModeManager]. A null value
 * was not set on this device.
 *
 * @property screenOffTimeoutMs the delay before the screen turns off (`screen_off_timeout`).
 * @property autoRotate whether the screen follows the device orientation (`accelerometer_rotation`).
 * @property userRotation the rotation used when auto-rotate is off (`user_rotation`): 0, 1, 2 or 3 quarter turns.
 * @property brightness the brightness setting (`screen_brightness`), 0 to 255.
 * @property autoBrightness whether adaptive brightness is on (`screen_brightness_mode`).
 * @property nightMode the night mode as [android.app.UiModeManager.getNightMode] reports it.
 * @property darkActive whether the dark theme applies right now.
 * @property stayOnWhilePluggedIn the power sources that keep the screen on (`stay_on_while_plugged_in` bit mask).
 * @property canWriteSettings whether this app may write `Settings.System` (WRITE_SETTINGS app op).
 * @property canWriteSecureSettings whether this app holds WRITE_SECURE_SETTINGS.
 */
data class DisplaySettingsSnapshot(
    val screenOffTimeoutMs: Int?,
    val autoRotate: Boolean?,
    val userRotation: Int?,
    val brightness: Int?,
    val autoBrightness: Boolean?,
    val nightMode: Int,
    val darkActive: Boolean,
    val stayOnWhilePluggedIn: Int?,
    val canWriteSettings: Boolean,
    val canWriteSecureSettings: Boolean,
)

/**
 * Reads and writes the display settings. Each setter returns false when Android refused the write (missing access):
 * the caller checks [canWriteSystemSettings] / [canWriteSecureSettings] first to say which access is missing.
 */
interface DisplaySettingsController {
    /** The display settings now. */
    fun snapshot(): DisplaySettingsSnapshot

    /** This app's package name, for the adb commands that grant it access. */
    fun packageName(): String

    /** Whether `Settings.System` may be written (WRITE_SETTINGS app op). */
    fun canWriteSystemSettings(): Boolean

    /** Whether `Settings.Global` may be written (WRITE_SECURE_SETTINGS). */
    fun canWriteSecureSettings(): Boolean

    /** Sets `screen_off_timeout` in milliseconds. */
    fun setScreenOffTimeout(timeoutMs: Int): Boolean

    /** Turns auto-rotate on or off (`accelerometer_rotation`). */
    fun setAutoRotate(enabled: Boolean): Boolean

    /** Sets `user_rotation` (0 to 3 quarter turns), the rotation used while auto-rotate is off. */
    fun setUserRotation(rotation: Int): Boolean

    /** Sets `screen_brightness` (0 to 255). */
    fun setBrightness(level: Int): Boolean

    /** Turns adaptive brightness on or off (`screen_brightness_mode`). */
    fun setAutoBrightness(enabled: Boolean): Boolean

    /** Sets the `stay_on_while_plugged_in` bit mask (0 turns it off). */
    fun setStayOnWhilePluggedIn(mask: Int): Boolean
}
