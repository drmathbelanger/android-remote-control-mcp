package com.danielealbano.androidremotecontrolmcp.services.display

import android.content.Intent
import com.danielealbano.androidremotecontrolmcp.data.repository.UnlockPinStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("UnlockPinAdbConfigApplier")
class UnlockPinAdbConfigApplierTest {
    private val store = mockk<UnlockPinStore>(relaxed = true)
    private val applier = UnlockPinAdbConfigApplier(store)

    private fun intent(
        pin: String? = null,
        clear: Boolean = false,
    ): Intent =
        mockk {
            every { getStringExtra(UnlockPinAdbConfigApplier.EXTRA_UNLOCK_PIN) } returns pin
            every { getBooleanExtra(UnlockPinAdbConfigApplier.EXTRA_UNLOCK_PIN_CLEAR, false) } returns clear
        }

    @Test
    fun `stores the PIN and wipes the array it handed over`() =
        runTest {
            val handed = slot<CharArray>()
            var seen = ""
            coEvery { store.setPin(capture(handed)) } answers {
                seen = String(handed.captured)
                Result.success(Unit)
            }

            applier.apply(intent(pin = "4321"))

            assertEquals("4321", seen)
            assertTrue(handed.captured.all { it == '\u0000' })
        }

    @Test
    fun `clears the PIN, which wins over a PIN given with it`() =
        runTest {
            applier.apply(intent(pin = "4321", clear = true))

            coVerify(exactly = 1) { store.clearPin() }
            coVerify(exactly = 0) { store.setPin(any()) }
        }

    @Test
    fun `does nothing without the extras`() =
        runTest {
            applier.apply(intent())

            coVerify(exactly = 0) { store.setPin(any()) }
            coVerify(exactly = 0) { store.clearPin() }
        }

    @Test
    fun `ignores a PIN the store refuses`() =
        runTest {
            coEvery { store.setPin(any()) } returns Result.failure(IllegalArgumentException("bad"))

            applier.apply(intent(pin = "12"))

            coVerify(exactly = 1) { store.setPin(any()) }
        }
}
