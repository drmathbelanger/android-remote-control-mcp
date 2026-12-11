package com.danielealbano.androidremotecontrolmcp.data.repository

import kotlinx.coroutines.flow.Flow

/**
 * The device PIN `unlock_with_pin` types on the lock screen, kept encrypted with a key of the Android keystore. It
 * is set from the app's settings screen or by the ADB configuration broadcast, never by an MCP tool, and is never
 * logged nor returned.
 */
interface UnlockPinStore {
    /** Whether a PIN is configured. */
    val configured: Flow<Boolean>

    /** Whether a PIN is configured now. */
    suspend fun isConfigured(): Boolean

    /**
     * Stores [pin] encrypted, replacing any PIN already stored. The caller wipes [pin] afterwards.
     *
     * @return a failure with an [IllegalArgumentException] when [pin] is not 4 to 16 digits, or the encryption error.
     */
    suspend fun setPin(pin: CharArray): Result<Unit>

    /** Removes the stored PIN. */
    suspend fun clearPin()

    /**
     * The stored PIN, decrypted, or null when none is stored or it can no longer be decrypted (the keystore key was
     * lost, for example after a restore on another device: the stored value is then removed). The caller wipes the
     * returned array as soon as it is done with it.
     */
    suspend fun readPin(): CharArray?

    /** An opaque value that changes each time a PIN is stored, even the same PIN again; null when none is stored. */
    suspend fun revision(): String?

    companion object {
        /** The fewest digits a PIN has. */
        const val MIN_PIN_LENGTH = 4

        /** The most digits a PIN has. */
        const val MAX_PIN_LENGTH = 16

        /** Whether [pin] is 4 to 16 ASCII digits. */
        fun isValidPin(pin: CharArray): Boolean {
            val digitsOnly = pin.all { it in '0'..'9' }
            return digitsOnly && pin.size in MIN_PIN_LENGTH..MAX_PIN_LENGTH
        }
    }
}
