package com.danielealbano.androidremotecontrolmcp.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.security.GeneralSecurityException

/** A reversible cipher for the tests: XOR with a fixed byte, prefixed by a marker byte. */
private class XorCipher : UnlockPinCipher {
    var broken = false

    override fun encrypt(plain: ByteArray): ByteArray = byteArrayOf(MARK) + plain.map { (it.toInt() xor KEY).toByte() }

    override fun decrypt(sealed: ByteArray): ByteArray {
        if (broken || sealed.firstOrNull() != MARK) throw GeneralSecurityException("cannot decrypt")
        return sealed.drop(1).map { (it.toInt() xor KEY).toByte() }.toByteArray()
    }

    private companion object {
        const val MARK: Byte = 7
        const val KEY = 0x5A
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@DisplayName("UnlockPinStoreImpl")
class UnlockPinStoreImplTest {
    @TempDir
    lateinit var tempDir: File

    private val testScope = TestScope(UnconfinedTestDispatcher())
    private val cipher = XorCipher()
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var store: UnlockPinStoreImpl

    @BeforeEach
    fun setUp() {
        dataStore =
            PreferenceDataStoreFactory.create(
                scope = testScope.backgroundScope,
                produceFile = { File(tempDir, "unlock_pin.preferences_pb") },
            )
        store = UnlockPinStoreImpl(dataStore, cipher)
    }

    @Test
    fun `keeps its DataStore key name`() {
        assertEquals("unlock_pin_sealed", UNLOCK_PIN_SEALED_KEY.name)
    }

    @Test
    fun `stores the PIN encrypted and reads it back`() =
        testScope.runTest {
            assertTrue(store.setPin("123456".toCharArray()).isSuccess)

            val sealed = dataStore.data.first()[UNLOCK_PIN_SEALED_KEY]!!
            assertFalse(sealed.contains("123456"))
            assertTrue(store.isConfigured())
            assertArrayEquals("123456".toCharArray(), store.readPin())
        }

    @Test
    fun `refuses a PIN that is not 4 to 16 digits`() =
        testScope.runTest {
            assertTrue(store.setPin("123".toCharArray()).isFailure)
            assertTrue(store.setPin("12345678901234567".toCharArray()).isFailure)
            assertTrue(store.setPin("12a4".toCharArray()).isFailure)
            assertFalse(store.isConfigured())
        }

    @Test
    fun `clears the PIN`() =
        testScope.runTest {
            store.setPin("1234".toCharArray())

            store.clearPin()

            assertFalse(store.isConfigured())
            assertNull(store.readPin())
        }

    @Test
    fun `removes a PIN that can no longer be decrypted`() =
        testScope.runTest {
            store.setPin("1234".toCharArray())
            cipher.broken = true

            assertNull(store.readPin())
            assertFalse(store.isConfigured())
        }

    @Test
    fun `reports whether a PIN is configured as a flow`() =
        testScope.runTest {
            assertFalse(store.configured.first())

            store.setPin("1234".toCharArray())

            assertTrue(store.configured.first())
        }
}
