package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.device.DevicePowerController
import com.danielealbano.androidremotecontrolmcp.services.device.PowerAction
import com.danielealbano.androidremotecontrolmcp.services.device.PowerOutcome
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Device power tools")
class DevicePowerToolsTest {
    private val power = mockk<DevicePowerController>()
    private val confirmed = buildJsonObject { put("confirm", true) }

    @Test
    fun `reboot answers before the phone goes down`() =
        runTest {
            coEvery { power.request(PowerAction.REBOOT) } returns PowerOutcome.Pending

            val result = RebootDeviceHandler(power).execute(confirmed)

            val text = (result.content.single() as TextContent).text
            assertTrue(text.contains("sleep 2; svc power reboot"))
            assertTrue(text.contains("the phone restarts"))
            assertFalse(text.startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
        }

    @Test
    fun `shutdown runs the shutdown action`() =
        runTest {
            coEvery { power.request(PowerAction.SHUTDOWN) } returns PowerOutcome.Pending

            val text = (ShutdownDeviceHandler(power).execute(confirmed).content.single() as TextContent).text

            assertTrue(text.contains("sleep 2; svc power shutdown"))
            coVerify(exactly = 1) { power.request(PowerAction.SHUTDOWN) }
        }

    @Test
    fun `refuses without confirm true and does nothing`() =
        runTest {
            val withoutConfirm = listOf(null, JsonObject(emptyMap()), buildJsonObject { put("confirm", false) })

            withoutConfirm.forEach { arguments ->
                assertThrows<McpToolException.InvalidParams> { RebootDeviceHandler(power).execute(arguments) }
                assertThrows<McpToolException.InvalidParams> { ShutdownDeviceHandler(power).execute(arguments) }
            }
            assertThrows<McpToolException.InvalidParams> {
                RebootDeviceHandler(power).execute(buildJsonObject { put("confirm", "true") })
            }
            coVerify(exactly = 0) { power.request(any()) }
        }

    @Test
    fun `a command that ended at once is an error`() =
        runTest {
            coEvery { power.request(any()) } returns PowerOutcome.Ended(ElevatedCommandResult(1, "denied", false))

            val error = assertThrows<McpToolException.ActionFailed> { RebootDeviceHandler(power).execute(confirmed) }

            assertTrue(error.message!!.contains("exit 1"))
        }

    @Test
    fun `an elevation refusal reaches the client`() =
        runTest {
            coEvery { power.request(any()) } throws McpToolException.PermissionDenied("Refused: elevation is off.")

            assertThrows<McpToolException.PermissionDenied> { ShutdownDeviceHandler(power).execute(confirmed) }
        }
}
