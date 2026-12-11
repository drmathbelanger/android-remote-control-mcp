package com.danielealbano.androidremotecontrolmcp.services.display

import com.danielealbano.androidremotecontrolmcp.data.repository.UnlockPinStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("PinUnlockerImpl")
class PinUnlockerImplTest {
    private val pinStore = mockk<UnlockPinStore>()
    private val power = mockk<ScreenPowerController>()
    private val keyguard = mockk<KeyguardController>(relaxed = true)
    private val pad = mockk<LockScreenPad>()
    private val unlocker = PinUnlockerImpl(pinStore, power, keyguard, pad)
    private val pressed = mutableListOf<String>()
    private lateinit var pin: CharArray

    private val locked = ScreenPowerState(true, true, true, true, true)
    private val unlocked = ScreenPowerState(true, false, false, true, true)

    @BeforeEach
    fun setUp() {
        pin = "2580".toCharArray()
        coEvery { pinStore.readPin() } answers { pin }
        every { power.state() } returns locked
        every { pad.readRoots() } returns listOf(pixelPad())
        coEvery { pad.press(any()) } answers {
            pressed += keyName(firstArg())
            true
        }
        coEvery { pad.swipeUp() } returns true
        coEvery { keyguard.awaitDismiss(any(), any()) } returns KeyguardDismissOutcome.CANCELLED
    }

    private fun keyName(node: PadNode): String = node.viewId.orEmpty().substringAfter(":id/")

    @Test
    fun `reports a missing PIN`() =
        runTest {
            coEvery { pinStore.readPin() } returns null

            assertEquals(PinUnlockOutcome.NO_PIN, unlocker.unlock())
        }

    @Test
    fun `types nothing when the device is unlocked`() =
        runTest {
            every { power.state() } returns unlocked

            assertEquals(PinUnlockOutcome.ALREADY_UNLOCKED, unlocker.unlock())
            assertTrue(pressed.isEmpty())
        }

    @Test
    fun `types the PIN key by key and reports the device unlocked by auto-confirm`() =
        runTest {
            var digitsTyped = 0
            coEvery { pad.press(any()) } answers {
                pressed += keyName(firstArg())
                digitsTyped++
                true
            }
            every { power.state() } answers { if (digitsTyped >= 4) unlocked else locked }

            assertEquals(PinUnlockOutcome.UNLOCKED, unlocker.unlock())
            assertEquals(listOf("key2", "key5", "key8", "key0"), pressed)
        }

    @Test
    fun `presses the enter key when the PIN is not confirmed by itself`() =
        runTest {
            every { power.state() } answers { if ("key_enter" in pressed) unlocked else locked }

            assertEquals(PinUnlockOutcome.UNLOCKED, unlocker.unlock())
            assertEquals("key_enter", pressed.last())
        }

    @Test
    fun `reports a PIN that did not unlock, typed only once`() =
        runTest {
            assertEquals(PinUnlockOutcome.STILL_LOCKED, unlocker.unlock())
            assertEquals(listOf("key2", "key5", "key8", "key0", "key_enter"), pressed)
        }

    @Test
    fun `swipes up then asks for the credential prompt when the pad does not show`() =
        runTest {
            every { pad.readRoots() } returns emptyList()
            every { keyguard.requestDismiss() } returns "req"

            assertEquals(PinUnlockOutcome.PAD_NOT_FOUND, unlocker.unlock())
            coVerify(exactly = 1) { pad.swipeUp() }
            coVerify(exactly = 1) { keyguard.requestDismiss() }
            coVerify(exactly = 1) { keyguard.awaitDismiss("req", any()) }
            assertTrue(pressed.isEmpty())
        }

    @Test
    fun `uses the pad that shows after the swipe`() =
        runTest {
            var swiped = false
            coEvery { pad.swipeUp() } answers {
                swiped = true
                true
            }
            every { pad.readRoots() } answers { if (swiped) listOf(pixelPad()) else emptyList() }

            unlocker.unlock()

            assertEquals(5, pressed.size)
            coVerify(exactly = 0) { keyguard.requestDismiss() }
        }

    @Test
    fun `stops at a key that cannot be pressed`() =
        runTest {
            coEvery { pad.press(any()) } returns false

            assertEquals(PinUnlockOutcome.KEY_PRESS_FAILED, unlocker.unlock())
        }

    @Test
    fun `wipes the PIN once done`() =
        runTest {
            unlocker.unlock()

            assertTrue(pin.all { it == '\u0000' })
        }
}
