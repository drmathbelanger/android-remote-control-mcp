package com.danielealbano.androidremotecontrolmcp.services.display

/** How [PinUnlocker.unlock] ended. */
enum class PinUnlockOutcome {
    /** The device was locked and is now unlocked, as [android.app.KeyguardManager] reports it. */
    UNLOCKED,

    /** The device was not locked: nothing was typed. */
    ALREADY_UNLOCKED,

    /** No PIN is configured in the app. */
    NO_PIN,

    /** The PIN pad did not appear (or not all ten digit keys could be read): nothing was typed. */
    PAD_NOT_FOUND,

    /** A key could not be pressed: the PIN was typed only in part. */
    KEY_PRESS_FAILED,

    /** The whole PIN was typed but the device is still locked: the PIN is probably wrong. */
    STILL_LOCKED,
}

/** Unlocks the device by typing the configured PIN on the lock screen. */
interface PinUnlocker {
    /**
     * Brings up the PIN pad when needed, types the configured PIN key by key, confirms it, then checks the device is
     * really unlocked. The screen must already be on. Never retries a PIN that did not unlock (Android counts failed
     * attempts and locks the device out after several). The PIN never leaves this call.
     */
    suspend fun unlock(): PinUnlockOutcome
}
