package com.danielealbano.androidremotecontrolmcp.services.display

/**
 * What the screen and the lock screen are doing now, as [android.os.PowerManager] and
 * [android.app.KeyguardManager] report it.
 *
 * @property interactive the screen is on and the device takes input.
 * @property keyguardLocked the lock screen is showing (or would show when the screen turns on).
 * @property deviceLocked the lock screen asks for a credential before the device can be used.
 * @property keyguardSecure a PIN, pattern or password protects the lock screen, or the SIM is locked.
 * @property deviceSecure a PIN, pattern or password protects the device.
 */
data class ScreenPowerState(
    val interactive: Boolean,
    val keyguardLocked: Boolean,
    val deviceLocked: Boolean,
    val keyguardSecure: Boolean,
    val deviceSecure: Boolean,
)

/** Turns the screen on, reads its state and holds it on, without elevation. */
interface ScreenPowerController {
    /** The screen and lock screen state now. */
    fun state(): ScreenPowerState

    /**
     * Turns the screen on with a short wake lock that causes a wake-up, then waits briefly for the screen to report
     * itself on.
     *
     * @return true when the screen is on, false when Android did not turn it on (for example when the app may not
     *   wake the screen): the caller then needs another way.
     */
    suspend fun wakeUp(): Boolean

    /** Keeps the screen on (when it is on) for [durationMs], replacing any hold already in place. */
    fun holdScreenOn(durationMs: Long)

    /** Releases the hold placed by [holdScreenOn]; returns whether one was in place. */
    fun releaseScreenOn(): Boolean

    /** The milliseconds left of the hold placed by [holdScreenOn], or null when none is in place. */
    fun screenOnHoldRemainingMs(): Long?
}
