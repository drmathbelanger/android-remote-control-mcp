package com.danielealbano.androidremotecontrolmcp.data.repository

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.danielealbano.androidremotecontrolmcp.di.UnlockPinDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.GeneralSecurityException
import java.util.Base64
import javax.inject.Inject

internal val UNLOCK_PIN_SEALED_KEY = stringPreferencesKey("unlock_pin_sealed")

/**
 * [UnlockPinStore] keeping only the PIN encrypted by [UnlockPinCipher] (Base64), in its own Preferences DataStore
 * file. The PIN goes through a byte array wiped after use; it is never logged.
 */
class UnlockPinStoreImpl
    @Inject
    constructor(
        @param:UnlockPinDataStore private val dataStore: DataStore<Preferences>,
        private val cipher: UnlockPinCipher,
    ) : UnlockPinStore {
        override val configured: Flow<Boolean> =
            dataStore.data.map { it[UNLOCK_PIN_SEALED_KEY] != null }.distinctUntilChanged()

        override suspend fun isConfigured(): Boolean = configured.first()

        override suspend fun setPin(pin: CharArray): Result<Unit> {
            if (!UnlockPinStore.isValidPin(pin)) {
                return Result.failure(
                    IllegalArgumentException(
                        "The PIN must be ${UnlockPinStore.MIN_PIN_LENGTH} to ${UnlockPinStore.MAX_PIN_LENGTH} digits",
                    ),
                )
            }
            val plain = ByteArray(pin.size) { pin[it].code.toByte() }
            return try {
                val sealed = Base64.getEncoder().encodeToString(cipher.encrypt(plain))
                dataStore.edit { it[UNLOCK_PIN_SEALED_KEY] = sealed }
                Result.success(Unit)
            } catch (e: GeneralSecurityException) {
                Log.e(TAG, "Encrypting the unlock PIN failed", e)
                Result.failure(e)
            } finally {
                plain.fill(0)
            }
        }

        override suspend fun clearPin() {
            dataStore.edit { it.remove(UNLOCK_PIN_SEALED_KEY) }
        }

        override suspend fun readPin(): CharArray? {
            val sealed = dataStore.data.first()[UNLOCK_PIN_SEALED_KEY] ?: return null
            val plain = decryptOrNull(sealed)
            if (plain == null) clearPin()
            return plain?.let { bytes ->
                val pin = CharArray(bytes.size) { bytes[it].toInt().toChar() }
                bytes.fill(0)
                pin
            }
        }

        private fun decryptOrNull(sealed: String): ByteArray? =
            try {
                cipher.decrypt(Base64.getDecoder().decode(sealed))
            } catch (e: GeneralSecurityException) {
                Log.w(TAG, "The stored unlock PIN can no longer be decrypted; removing it", e)
                null
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "The stored unlock PIN is not valid Base64; removing it", e)
                null
            }

        private companion object {
            const val TAG = "MCP:UnlockPinStore"
        }
    }
