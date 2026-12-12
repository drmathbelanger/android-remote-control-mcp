package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.TorchController
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.TorchMode
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.TorchRequest
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.TorchState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Flashlight tools")
class DeviceSettingsFlashlightToolsTest {
    private lateinit var torch: TorchController

    @BeforeEach
    fun setUp() {
        torch = mockk()
    }

    private fun state(
        mode: TorchMode,
        level: Int?,
    ): TorchState = TorchState("0", "back", mode, level, maxStrengthLevel = 5, defaultStrengthLevel = 3)

    @Test
    fun `set_flashlight turns the torch on at a strength level`() =
        runTest {
            coEvery { torch.set(TorchRequest(null, true, 4)) } returns listOf(state(TorchMode.ON, 4))
            val arguments =
                buildJsonObject {
                    put("enabled", true)
                    put("strength_level", 4)
                }

            val result = SetFlashlightHandler(torch).execute(arguments)

            assertEquals("Flashlight turned on (camera 0, strength 4 of 5)", (result.content[0] as TextContent).text)
        }

    @Test
    fun `set_flashlight turns the torch off on a chosen camera`() =
        runTest {
            val off = state(TorchMode.OFF, null).copy(cameraId = "1")
            coEvery { torch.set(TorchRequest("1", false, null)) } returns listOf(off)
            val arguments =
                buildJsonObject {
                    put("enabled", false)
                    put("camera_id", "1")
                }

            val result = SetFlashlightHandler(torch).execute(arguments)

            assertEquals("Flashlight turned off (camera 1)", (result.content[0] as TextContent).text)
        }

    @Test
    fun `set_flashlight off names every camera turned off`() =
        runTest {
            val front = state(TorchMode.OFF, null).copy(cameraId = "1", lensFacing = "front")
            coEvery { torch.set(TorchRequest(null, false, null)) } returns listOf(state(TorchMode.OFF, null), front)

            val result = SetFlashlightHandler(torch).execute(buildJsonObject { put("enabled", false) })

            assertEquals("Flashlight turned off (camera 0; camera 1)", (result.content[0] as TextContent).text)
        }

    @Test
    fun `set_flashlight rejects a missing or non-boolean enabled and a non-integer level`() =
        runTest {
            val handler = SetFlashlightHandler(torch)
            assertThrows<McpToolException.InvalidParams> { handler.execute(null) }
            assertThrows<McpToolException.InvalidParams> { handler.execute(buildJsonObject { put("enabled", "on") }) }
            assertThrows<McpToolException.InvalidParams> {
                handler.execute(
                    buildJsonObject {
                        put("enabled", true)
                        put("strength_level", 1.5)
                    },
                )
            }
            coVerify(exactly = 0) { torch.set(any()) }
        }

    @Test
    fun `set_flashlight passes a refusal through`() =
        runTest {
            coEvery { torch.set(any()) } throws McpToolException.ActionFailed("camera in use")

            assertThrows<McpToolException.ActionFailed> {
                SetFlashlightHandler(torch).execute(buildJsonObject { put("enabled", true) })
            }
        }

    @Test
    fun `get_flashlight_state lists each torch as untrusted content`() =
        runTest {
            coEvery { torch.states() } returns listOf(state(TorchMode.UNAVAILABLE, 3))

            val json = deviceSettingsJson(GetFlashlightStateHandler(torch).execute())

            val first = json["torches"]!!.jsonArray.single().jsonObject
            assertEquals("unavailable", first["state"]!!.jsonPrimitive.content)
            assertEquals(5, first["max_strength_level"]!!.jsonPrimitive.int)
            assertEquals("back", first["lens_facing"]!!.jsonPrimitive.content)
        }

    @Test
    fun `get_flashlight_state is empty without a flash`() =
        runTest {
            coEvery { torch.states() } returns emptyList()

            val json = deviceSettingsJson(GetFlashlightStateHandler(torch).execute())

            assertEquals(0, json["torches"]!!.jsonArray.size)
        }

    @Test
    fun `get_flashlight_state passes a camera failure through`() =
        runTest {
            coEvery { torch.states() } throws McpToolException.ActionFailed("cameras")

            assertThrows<McpToolException.ActionFailed> { GetFlashlightStateHandler(torch).execute() }
        }
}
