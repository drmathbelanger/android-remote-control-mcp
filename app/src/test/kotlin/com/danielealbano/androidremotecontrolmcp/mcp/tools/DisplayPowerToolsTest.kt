package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Display power tools")
class DisplayPowerToolsTest {
    private val t = DisplayToolsTestDeps()

    @Nested
    @DisplayName("wake_screen")
    inner class WakeScreen {
        private val handler = WakeScreenHandler(t.deps)

        @Test
        fun `says the screen was already on without waking it`() =
            runTest {
                val text = displayTextOf(handler.execute(null))

                assertTrue(text.startsWith("The screen was already on"))
                coVerify(exactly = 0) { t.power.wakeUp() }
            }

        @Test
        fun `turns the screen on with the wake lock`() =
            runTest {
                t.givenState(interactive = false, keyguardLocked = true)
                coEvery { t.power.wakeUp() } returns true

                val text = displayTextOf(handler.execute(null))

                assertTrue(text.startsWith("Screen turned on."), text)
                assertTrue(text.contains("Lock screen showing: true"))
                coVerify(exactly = 0) { t.elevated.run(any(), any()) }
            }

        @Test
        fun `falls back to the elevated wake-up key when the wake lock is ignored`() =
            runTest {
                t.givenState(interactive = false)
                coEvery { t.power.wakeUp() } returns false
                coEvery { t.elevated.run(WAKE_UP_COMMAND, any()) } returns DisplayToolsTestDeps.OK

                val text = displayTextOf(handler.execute(null))

                assertTrue(text.contains("elevated wake-up key"))
                coVerify(exactly = 1) { t.elevated.run(WAKE_UP_COMMAND, any()) }
            }

        @Test
        fun `fails with the output when the elevated wake-up key exits non-zero`() =
            runTest {
                t.givenState(interactive = false)
                coEvery { t.power.wakeUp() } returns false
                coEvery { t.elevated.run(any(), any()) } returns ElevatedCommandResult(1, "boom", false)

                val error = assertThrows<McpToolException.ActionFailed> { handler.execute(null) }

                assertTrue(error.message!!.contains("exit 1"))
                assertTrue(error.message!!.contains("boom"))
            }

        @Test
        fun `lets a refused elevation through`() =
            runTest {
                t.givenState(interactive = false)
                coEvery { t.power.wakeUp() } returns false
                coEvery { t.elevated.run(any(), any()) } throws McpToolException.PermissionDenied("Elevation disabled")

                assertThrows<McpToolException.PermissionDenied> { handler.execute(null) }
            }
    }

    @Nested
    @DisplayName("sleep_screen")
    inner class SleepScreen {
        private val handler = SleepScreenHandler(t.deps)

        @Test
        fun `says the screen was already off`() =
            runTest {
                t.givenState(interactive = false)

                assertEquals("The screen was already off", displayTextOf(handler.execute(null)))
                coVerify(exactly = 0) { t.elevated.run(any(), any()) }
            }

        @Test
        fun `turns the screen off with the elevated sleep key`() =
            runTest {
                coEvery { t.elevated.run(SLEEP_COMMAND, any()) } returns DisplayToolsTestDeps.OK

                assertEquals("Screen turned off", displayTextOf(handler.execute(null)))
                verify(exactly = 0) { t.keyguard.lockScreen() }
            }

        @Test
        fun `locks through accessibility when there is no elevated shell`() =
            runTest {
                coEvery { t.elevated.run(any(), any()) } throws McpToolException.PermissionDenied("no backend")
                every { t.keyguard.lockScreen() } returns Result.success(Unit)

                val text = displayTextOf(handler.execute(null))

                assertTrue(text.contains("locked through accessibility"))
                assertTrue(text.contains("no backend"))
                verify(exactly = 1) { t.keyguard.lockScreen() }
            }

        @Test
        fun `does not lock when the fallback is turned off`() =
            runTest {
                coEvery { t.elevated.run(any(), any()) } throws McpToolException.PermissionDenied("no backend")
                val args = buildJsonObject { put("lock_if_no_elevation", false) }

                assertThrows<McpToolException.PermissionDenied> { handler.execute(args) }
                verify(exactly = 0) { t.keyguard.lockScreen() }
            }

        @Test
        fun `fails when the lock fallback has no accessibility service`() =
            runTest {
                coEvery { t.elevated.run(any(), any()) } throws McpToolException.PermissionDenied("no backend")
                every { t.keyguard.lockScreen() } returns
                    Result.failure(IllegalStateException("Accessibility service is not available"))

                assertThrows<McpToolException.PermissionDenied> { handler.execute(null) }
            }

        @Test
        fun `rejects a non-boolean fallback`() =
            runTest {
                val args = buildJsonObject { put("lock_if_no_elevation", "yes") }

                assertThrows<McpToolException.InvalidParams> { handler.execute(args) }
            }
    }

    @Nested
    @DisplayName("get_screen_power_state")
    inner class GetScreenPowerState {
        private val handler = GetScreenPowerStateHandler(t.deps)

        @Test
        fun `reports the screen, lock and PIN state`() =
            runTest {
                t.givenState(interactive = true, keyguardLocked = true, secure = true)
                coEvery { t.pinStore.isConfigured() } returns true
                every { t.power.screenOnHoldRemainingMs() } returns 5_000L

                val json = Json.parseToJsonElement(displayTextOf(handler.execute(null))).jsonObject

                assertEquals(JsonPrimitive(true), json["screen_on"])
                assertEquals(JsonPrimitive(true), json["lock_screen_showing"])
                assertEquals(JsonPrimitive(true), json["device_locked"])
                assertEquals(JsonPrimitive(true), json["lock_screen_secure"])
                assertEquals(JsonPrimitive(true), json["unlock_pin_configured"])
                assertEquals(JsonPrimitive(5_000L), json["keep_screen_on_remaining_ms"])
            }

        @Test
        fun `leaves out the hold when none is active`() =
            runTest {
                every { t.power.screenOnHoldRemainingMs() } returns null

                val json = Json.parseToJsonElement(displayTextOf(handler.execute(null))).jsonObject

                assertFalse(json.containsKey("keep_screen_on_remaining_ms"))
            }
    }

    @Nested
    @DisplayName("registerDisplayTools")
    inner class Registration {
        private val registrar = mockk<LoggedToolRegistrar>(relaxed = true)

        @Test
        fun `registers the seventeen tools under the prefix`() {
            registerDisplayTools(registrar, t.deps, "android_", ToolPermissionsConfig())

            verify(exactly = DISPLAY_TOOL_COUNT) { registrar.addTool(any(), any(), any(), any(), any()) }
            verify { registrar.addTool("unlock_with_pin", "android_unlock_with_pin", any(), any(), any()) }
            verify { registrar.addTool("save_screenshot", "android_save_screenshot", any(), any(), any()) }
        }

        @Test
        fun `skips a tool disabled in the settings`() {
            val perms = ToolPermissionsConfig(disabledTools = setOf("wake_screen"))

            registerDisplayTools(registrar, t.deps, "android_", perms)

            verify(exactly = DISPLAY_TOOL_COUNT - 1) { registrar.addTool(any(), any(), any(), any(), any()) }
            verify(exactly = 0) { registrar.addTool("wake_screen", any(), any(), any(), any()) }
        }
    }

    private companion object {
        const val DISPLAY_TOOL_COUNT = 17
    }
}
