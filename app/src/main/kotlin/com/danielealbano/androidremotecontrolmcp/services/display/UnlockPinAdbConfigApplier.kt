package com.danielealbano.androidremotecontrolmcp.services.display

import android.content.Intent
import android.util.Log
import com.danielealbano.androidremotecontrolmcp.data.repository.UnlockPinStore

/**
 * Applies the unlock PIN extras of the ADB configuration broadcast: `unlock_pin` (4 to 16 digits) stores the PIN,
 * `unlock_pin_clear` (true) removes it. Clearing wins when both are given. The PIN is never logged, only whether it
 * was stored.
 */
class UnlockPinAdbConfigApplier(
    private val store: UnlockPinStore,
) {
    suspend fun apply(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_UNLOCK_PIN_CLEAR, false)) {
            store.clearPin()
            Log.i(TAG, "Unlock PIN cleared")
            return
        }
        val pin = intent.getStringExtra(EXTRA_UNLOCK_PIN)?.toCharArray() ?: return
        try {
            store.setPin(pin).fold(
                onSuccess = { Log.i(TAG, "Unlock PIN updated") },
                onFailure = { Log.w(TAG, "Ignoring invalid unlock_pin: ${it.javaClass.simpleName}") },
            )
        } finally {
            pin.fill('\u0000')
        }
    }

    companion object {
        private const val TAG = "MCP:UnlockPinAdbConfig"

        /** The PIN to store, 4 to 16 digits. */
        const val EXTRA_UNLOCK_PIN = "unlock_pin"

        /** true removes the stored PIN. */
        const val EXTRA_UNLOCK_PIN_CLEAR = "unlock_pin_clear"
    }
}
