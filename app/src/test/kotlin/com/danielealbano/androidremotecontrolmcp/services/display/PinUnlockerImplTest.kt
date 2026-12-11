package com.danielealbano.androidremotecontrolmcp.services.display

import com.danielealbano.androidremotecontrolmcp.data.repository.UnlockPinStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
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
        coEvery { pinStore.readPin() } answers {
            pin = "2580".toCharArray()
            pin
        }
        coEvery { pinStore.revision() } returns "r1"
        every { power.state() } returns locked
        every { pad.findPad() } answers { PinPadFinder.find(listOf(pixelPad())) }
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
            every { power.state() } answers { if (pressed.size >= 4) unlocked else locked }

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
    fun `reports a PIN that did not unlock, then refuses to type it again`() =
        runTest {
            assertEquals(PinUnlockOutcome.STILL_LOCKED, unlocker.unlock())
            assertEquals(listOf("key2", "key5", "key8", "key0", "key_enter"), pressed)

            assertEquals(PinUnlockOutcome.BLOCKED_AFTER_FAILURE, unlocker.unlock())
            assertEquals(5, pressed.size)
        }

    @Test
    fun `types again once a PIN is stored again`() =
        runTest {
            unlocker.unlock()
            coEvery { pinStore.revision() } returns "r2"

            assertEquals(PinUnlockOutcome.STILL_LOCKED, unlocker.unlock())
            assertEquals(10, pressed.size)
        }

    @Test
    fun `types again once the device was seen unlocked`() =
        runTest {
            unlocker.unlock()
            every { power.state() } returns unlocked
            unlocker.unlock()
            every { power.state() } returns locked

            assertEquals(PinUnlockOutcome.STILL_LOCKED, unlocker.unlock())
        }

    @Test
    fun `refuses to type the device PIN into the SIM prompt`() =
        runTest {
            every { pad.findPad() } answers { PinPadFinder.find(listOf(pixelPad()))!!.copy(simPrompt = true) }

            assertEquals(PinUnlockOutcome.SIM_PROMPT, unlocker.unlock())
            assertTrue(pressed.isEmpty())
        }

    @Test
    fun `swipes up then asks for the credential prompt when the pad does not show`() =
        runTest {
            every { pad.findPad() } returns null
            every { keyguard.requestDismiss() } returns "req"

            assertEquals(PinUnlockOutcome.PAD_NOT_FOUND, unlocker.unlock())
            coVerify(exactly = 1) { pad.swipeUp() }
            coVerify(exactly = 1) { keyguard.requestDismiss() }
            coVerify(exactly = 1) { keyguard.awaitDismiss("req", any()) }
            assertTrue(pressed.isEmpty())
        }

    @Test
    fun `reports the device unlocked when the swipe alone unlocks it`() =
        runTest {
            var swiped = false
            every { pad.findPad() } returns null
            coEvery { pad.swipeUp() } answers {
                swiped = true
                true
            }
            every { power.state() } answers { if (swiped) unlocked else locked }

            assertEquals(PinUnlockOutcome.UNLOCKED, unlocker.unlock())
            coVerify(exactly = 0) { keyguard.requestDismiss() }
        }

    @Test
    fun `uses the pad that shows after the swipe`() =
        runTest {
            var swiped = false
            coEvery { pad.swipeUp() } answers {
                swiped = true
                true
            }
            every { pad.findPad() } answers { if (swiped) PinPadFinder.find(listOf(pixelPad())) else null }

            unlocker.unlock()

            assertEquals(5, pressed.size)
            coVerify(exactly = 0) { keyguard.requestDismiss() }
        }

    @Test
    fun `stops at a key that cannot be pressed, then refuses to type again`() =
        runTest {
            coEvery { pad.press(any()) } returns false

            assertEquals(PinUnlockOutcome.KEY_PRESS_FAILED, unlocker.unlock())
            assertEquals(PinUnlockOutcome.BLOCKED_AFTER_FAILURE, unlocker.unlock())
        }

    @Test
    fun `refuses a second unlock while one is typing`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            coEvery { pad.press(any()) } coAnswers {
                gate.await()
                true
            }
            val first = async { unlocker.unlock() }
            runCurrent()

            assertEquals(PinUnlockOutcome.BUSY, unlocker.unlock())
            gate.complete(Unit)
            first.await()
        }

    @Test
    fun `wipes the PIN once done`() =
        runTest {
            unlocker.unlock()

            assertTrue(pin.all { it == '\u0000' })
        }
}
