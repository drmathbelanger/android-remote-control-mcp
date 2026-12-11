package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.display.KeyguardDismissOutcome
import com.danielealbano.androidremotecontrolmcp.services.display.PinUnlockOutcome
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenPowerState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Display lock tools")
class DisplayLockToolsTest {
    private val t = DisplayToolsTestDeps()

    @Nested
    @DisplayName("lock_screen")
    inner class LockScreen {
        private val handler = LockScreenHandler(t.deps)

        @Test
        fun `locks the screen`() =
            runTest {
                every { t.keyguard.lockScreen() } returns Result.success(Unit)

                assertEquals("Screen locked", displayTextOf(handler.execute(null)))
            }

        @Test
        fun `asks for the accessibility service when it is not connected`() =
            runTest {
                every { t.keyguard.lockScreen() } returns
                    Result.failure(IllegalStateException("Accessibility service is not available"))

                assertThrows<McpToolException.PermissionDenied> { handler.execute(null) }
            }

        @Test
        fun `fails when Android refuses the action`() =
            runTest {
                every { t.keyguard.lockScreen() } returns Result.failure(RuntimeException("refused"))

                assertThrows<McpToolException.ActionFailed> { handler.execute(null) }
            }
    }

    @Nested
    @DisplayName("dismiss_keyguard")
    inner class DismissKeyguard {
        private val handler = DismissKeyguardHandler(t.deps)

        @Test
        fun `does nothing when no lock screen shows`() =
            runTest {
                assertEquals("No lock screen is showing", displayTextOf(handler.execute(null)))
                verify(exactly = 0) { t.keyguard.requestDismiss() }
            }

        @Test
        fun `dismisses the lock screen`() =
            runTest {
                every { t.power.state() } returnsMany listOf(lockedState(), unlockedState())
                every { t.keyguard.requestDismiss() } returns "id"
                coEvery { t.keyguard.awaitDismiss("id", 3_000L) } returns KeyguardDismissOutcome.SUCCEEDED

                assertEquals("Lock screen dismissed", displayTextOf(handler.execute(null)))
            }

        @Test
        fun `says to use unlock_with_pin when the credential prompt waits`() =
            runTest {
                t.givenState(keyguardLocked = true)
                every { t.keyguard.requestDismiss() } returns "id"
                coEvery { t.keyguard.awaitDismiss("id", any()) } returns KeyguardDismissOutcome.TIMED_OUT

                val error = assertThrows<McpToolException.ActionFailed> { handler.execute(null) }

                assertTrue(error.message!!.contains("unlock_with_pin"))
            }

        @Test
        fun `fails when the dismiss activity cannot start`() =
            runTest {
                t.givenState(keyguardLocked = true)
                every { t.keyguard.requestDismiss() } returns null

                assertThrows<McpToolException.ActionFailed> { handler.execute(null) }
            }

        @Test
        fun `fails when the dismissal is cancelled`() =
            runTest {
                t.givenState(keyguardLocked = true)
                every { t.keyguard.requestDismiss() } returns "id"
                coEvery { t.keyguard.awaitDismiss("id", any()) } returns KeyguardDismissOutcome.CANCELLED

                val error = assertThrows<McpToolException.ActionFailed> { handler.execute(null) }

                assertTrue(error.message!!.contains("cancelled"))
            }

        @Test
        fun `passes the wait to the request`() =
            runTest {
                t.givenState(keyguardLocked = true)
                every { t.keyguard.requestDismiss() } returns "id"
                coEvery { t.keyguard.awaitDismiss("id", 1_000L) } returns KeyguardDismissOutcome.SUCCEEDED
                every { t.power.state() } returnsMany listOf(lockedState(), unlockedState())

                handler.execute(buildJsonObject { put("wait_ms", 1_000) })

                coVerify { t.keyguard.awaitDismiss("id", 1_000L) }
            }

        @Test
        fun `rejects a wait out of range`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(buildJsonObject { put("wait_ms", 100) })
                }
            }
    }

    @Nested
    @DisplayName("unlock_with_pin")
    inner class UnlockWithPin {
        private val handler = UnlockWithPinHandler(t.deps)

        @BeforeEach
        fun setUp() {
            coEvery { t.pinStore.isConfigured() } returns true
            every { t.accessibility.isReady() } returns true
        }

        @Test
        fun `says how to configure the PIN when none is`() =
            runTest {
                coEvery { t.pinStore.isConfigured() } returns false

                val error = assertThrows<McpToolException.PermissionDenied> { handler.execute(null) }

                assertTrue(error.message!!.contains("unlock_pin"))
                coVerify(exactly = 0) { t.unlocker.unlock() }
            }

        @Test
        fun `asks for the accessibility service`() =
            runTest {
                every { t.accessibility.isReady() } returns false

                assertThrows<McpToolException.PermissionDenied> { handler.execute(null) }
            }

        @Test
        fun `types nothing when the device is already unlocked`() =
            runTest {
                val text = displayTextOf(handler.execute(null))

                assertTrue(text.contains("already unlocked"))
                coVerify(exactly = 0) { t.unlocker.unlock() }
            }

        @Test
        fun `wakes the screen and unlocks`() =
            runTest {
                every { t.power.state() } returnsMany listOf(lockedState(interactive = false), lockedState())
                coEvery { t.power.wakeUp() } returns true
                coEvery { t.unlocker.unlock() } returns PinUnlockOutcome.UNLOCKED

                val text = displayTextOf(handler.execute(null))

                assertTrue(text.startsWith("Device unlocked"))
                coVerify(exactly = 1) { t.power.wakeUp() }
            }

        @Test
        fun `reports a PIN pad that did not appear`() =
            runTest {
                t.givenState(keyguardLocked = true)
                coEvery { t.unlocker.unlock() } returns PinUnlockOutcome.PAD_NOT_FOUND

                val error = assertThrows<McpToolException.ActionFailed> { handler.execute(null) }

                assertTrue(error.message!!.contains("nothing was typed"))
            }

        @Test
        fun `reports a key that could not be pressed`() =
            runTest {
                t.givenState(keyguardLocked = true)
                coEvery { t.unlocker.unlock() } returns PinUnlockOutcome.KEY_PRESS_FAILED

                val error = assertThrows<McpToolException.ActionFailed> { handler.execute(null) }

                assertTrue(error.message!!.contains("typed only in part"))
            }

        @Test
        fun `reports a PIN that did not unlock, without retrying`() =
            runTest {
                t.givenState(keyguardLocked = true)
                coEvery { t.unlocker.unlock() } returns PinUnlockOutcome.STILL_LOCKED

                val error = assertThrows<McpToolException.ActionFailed> { handler.execute(null) }

                assertTrue(error.message!!.contains("still locked"))
                coVerify(exactly = 1) { t.unlocker.unlock() }
            }

        @Test
        fun `reports a PIN removed in the meantime`() =
            runTest {
                t.givenState(keyguardLocked = true)
                coEvery { t.unlocker.unlock() } returns PinUnlockOutcome.NO_PIN

                assertThrows<McpToolException.PermissionDenied> { handler.execute(null) }
            }
    }

    private fun lockedState(interactive: Boolean = true) = ScreenPowerState(interactive, true, true, true, true)

    private fun unlockedState() = ScreenPowerState(true, false, false, true, true)
}
