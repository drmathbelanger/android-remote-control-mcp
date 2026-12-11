package com.danielealbano.androidremotecontrolmcp.data.repository

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject

/** Encrypts and decrypts the unlock PIN. */
interface UnlockPinCipher {
    /** [plain] encrypted, the IV first. */
    fun encrypt(plain: ByteArray): ByteArray

    /** The plain bytes of [sealed] (as [encrypt] returns them). @throws GeneralSecurityException when it cannot. */
    fun decrypt(sealed: ByteArray): ByteArray
}

/**
 * [UnlockPinCipher] with AES-256-GCM under a key generated in, and never leaving, the Android keystore. The key is
 * created on first use.
 */
class KeystoreUnlockPinCipher
    @Inject
    constructor() : UnlockPinCipher {
        override fun encrypt(plain: ByteArray): ByteArray {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            return cipher.iv + cipher.doFinal(plain)
        }

        override fun decrypt(sealed: ByteArray): ByteArray {
            if (sealed.size <= IV_BYTES) throw GeneralSecurityException("The stored PIN is truncated")
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
            return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
        }

        private fun key(): SecretKey =
            synchronized(KEY_LOCK) {
                val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
                (keyStore.getKey(KEY_ALIAS, null) as? SecretKey) ?: generateKey()
            }

        private fun generateKey(): SecretKey {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            generator.init(
                KeyGenParameterSpec
                    .Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(KEY_BITS)
                    .build(),
            )
            return generator.generateKey()
        }

        private companion object {
            /** Two first uses at once must not each create a key, which would orphan the first ciphertext. */
            val KEY_LOCK = Any()
            const val KEYSTORE = "AndroidKeyStore"
            const val KEY_ALIAS = "arc_unlock_pin_key"
            const val TRANSFORMATION = "AES/GCM/NoPadding"
            const val IV_BYTES = 12
            const val TAG_BITS = 128
            const val KEY_BITS = 256
        }
    }
