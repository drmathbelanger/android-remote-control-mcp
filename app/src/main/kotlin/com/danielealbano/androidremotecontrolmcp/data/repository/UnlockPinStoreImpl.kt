package com.danielealbano.androidremotecontrolmcp.data.repository

import android.security.keystore.KeyPermanentlyInvalidatedException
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
import java.security.ProviderException
import java.util.Base64
import javax.crypto.AEADBadTagException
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
            } catch (e: ProviderException) {
                Log.e(TAG, "The keystore refused to encrypt the unlock PIN", e)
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
            val decrypted = decrypt(sealed)
            if (decrypted.lost) clearPin()
            return decrypted.bytes?.let { bytes ->
                val pin = CharArray(bytes.size) { bytes[it].toInt().toChar() }
                bytes.fill(0)
                pin
            }
        }

        override suspend fun revision(): String? {
            val sealed = dataStore.data.first()[UNLOCK_PIN_SEALED_KEY]
            return sealed?.hashCode()?.toString()
        }

        /** The decrypted bytes, or null; [Decrypted.lost] when the stored value can never be decrypted again. */
        private fun decrypt(sealed: String): Decrypted =
            try {
                Decrypted(cipher.decrypt(Base64.getDecoder().decode(sealed)), lost = false)
            } catch (e: AEADBadTagException) {
                Log.w(TAG, "The stored unlock PIN no longer matches the keystore key; removing it", e)
                Decrypted(null, lost = true)
            } catch (e: KeyPermanentlyInvalidatedException) {
                Log.w(TAG, "The keystore key of the unlock PIN was invalidated; removing the PIN", e)
                Decrypted(null, lost = true)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "The stored unlock PIN is not valid Base64; removing it", e)
                Decrypted(null, lost = true)
            } catch (e: GeneralSecurityException) {
                Log.w(TAG, "The unlock PIN could not be decrypted this time; keeping it", e)
                Decrypted(null, lost = false)
            }

        private class Decrypted(
            val bytes: ByteArray?,
            val lost: Boolean,
        )

        private companion object {
            const val TAG = "MCP:UnlockPinStore"
        }
    }
