package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private const val STARTED_OUTPUT = "onStateChanged with state: 13\n SAP is enabled successfully\n"

@DisplayName("set_hotspot_enabled")
class ConnectivityHotspotToolTest {
    private val fixture = ConnectivityToolFixture()
    private val handler = SetHotspotEnabledHandler(fixture.deps)
    private val command = slot<String>()

    private fun start(
        security: String? = null,
        password: String? = "hotspot pass",
        band: String? = null,
    ): JsonObject =
        buildJsonObject {
            put("enabled", true)
            put("ssid", "Pixel Hotspot")
            security?.let { put("security", it) }
            password?.let { put("password", it) }
            band?.let { put("band", it) }
        }

    @Test
    fun `starts the hotspot with the password read from the secret file`() =
        runTest {
            coEvery { fixture.elevated.run(capture(command), any()) } returns fixture.result(STARTED_OUTPUT)

            val text = fixture.textOf(handler.execute(start(band = "5")))

            assertEquals("Hotspot 'Pixel Hotspot' started (without internet sharing)", text)
            assertEquals(
                "cmd wifi start-softap 'Pixel Hotspot' wpa2 \"\$(cat '${ConnectivityToolFixture.SECRET_PATH}')\" -b 5",
                command.captured,
            )
            assertFalse(command.captured.contains("hotspot pass"))
            verify { fixture.secrets.delete(fixture.secretFile) }
        }

    @Test
    fun `starts an open hotspot without a password`() =
        runTest {
            coEvery { fixture.elevated.run(capture(command), any()) } returns fixture.result(STARTED_OUTPUT)

            handler.execute(start(security = "open", password = null))

            assertEquals("cmd wifi start-softap 'Pixel Hotspot' open", command.captured)
            verify(exactly = 0) { fixture.secrets.write(any()) }
        }

    @Test
    fun `fails without the success line, and still deletes the secret file`() =
        runTest {
            coEvery { fixture.elevated.run(any(), any()) } returns fixture.result(" SAP failed to start")

            assertThrows<McpToolException.ActionFailed> { handler.execute(start()) }

            verify { fixture.secrets.delete(fixture.secretFile) }
        }

    @Test
    fun `fails when a hotspot was already on, though the callback printed the success line`() =
        runTest {
            coEvery { fixture.elevated.run(any(), any()) } returns
                fixture.result(STARTED_OUTPUT + "Soft AP failed to start. Please check config parameters\n")

            assertThrows<McpToolException.ActionFailed> { handler.execute(start()) }
        }

    @Test
    fun `turns the refusal of Android 15 and later into PermissionDenied naming root`() =
        runTest {
            coEvery { fixture.elevated.run(any(), any()) } returns
                fixture.result("Security exception: Uid 2000 does not have access to start-softap wifi command", 255)

            val e = assertThrows<McpToolException.PermissionDenied> { handler.execute(start()) }

            assertTrue(e.message!!.contains("needs root"), e.message)
        }

    @Test
    fun `stops the hotspot`() =
        runTest {
            coEvery { fixture.elevated.run("cmd wifi stop-softap", any()) } returns
                fixture.result("Soft AP stopped successfully")

            val text = fixture.textOf(handler.execute(buildJsonObject { put("enabled", false) }))

            assertEquals("Hotspot stopped", text)
        }

    @Test
    fun `fails when Android did not stop the hotspot`() =
        runTest {
            coEvery { fixture.elevated.run(any(), any()) } returns fixture.result("Soft AP failed to stop")

            assertThrows<McpToolException.ActionFailed> { handler.execute(buildJsonObject { put("enabled", false) }) }
        }

    @Test
    fun `refuses invalid arguments before running anything`() =
        runTest {
            listOf(
                start(password = null),
                start(password = "short"),
                start(security = "wep"),
                start(band = "60"),
                start(security = "open"),
                buildJsonObject {
                    put("enabled", true)
                    put("ssid", "Pixel Hotspot")
                    put("password", 12345678)
                },
                buildJsonObject { put("enabled", true) },
            ).forEach { arguments ->
                val e = assertThrows<McpToolException.InvalidParams> { handler.execute(arguments) }
                assertFalse(e.message!!.contains("12345678"), "the password must not be repeated: ${e.message}")
            }
            coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
        }
}
