package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.tools.DeviceSettingsToolArgs.putProperty
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.TorchController
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.TorchRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import javax.inject.Inject

// ─────────────────────────────────────────────────────────────────────────────
// set_flashlight
// ─────────────────────────────────────────────────────────────────────────────

/** `set_flashlight`: turns the torch on (optionally at a strength level) or off. */
class SetFlashlightHandler
    @Inject
    constructor(
        private val torchController: TorchController,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val request =
                TorchRequest(
                    cameraId = DeviceSettingsToolArgs.optionalStringOrNull(arguments, PARAM_CAMERA_ID),
                    enabled = DeviceSettingsToolArgs.requireBoolean(arguments, PARAM_ENABLED),
                    strengthLevel = DeviceSettingsToolArgs.optionalIntOrNull(arguments, PARAM_STRENGTH_LEVEL),
                )
            val cameras =
                torchController.set(request).joinToString("; ") { state ->
                    val level = state.strengthLevel?.let { ", strength $it of ${state.maxStrengthLevel}" }.orEmpty()
                    "camera ${state.cameraId}$level"
                }
            val action = if (request.enabled) "on" else "off"
            return McpToolUtils.textResult("Flashlight turned $action ($cameras)")
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addTool(
                toolName = TOOL_NAME,
                name = "$toolNamePrefix$TOOL_NAME",
                description =
                    "Turns the flashlight (camera flash used as a torch) on or off. strength_level sets the " +
                        "brightness on phones that support it (range from get_flashlight_state). Off without " +
                        "camera_id turns off every flash. Turning on fails while an app uses the camera.",
                inputSchema =
                    ToolSchema(
                        properties =
                            buildJsonObject {
                                putProperty(PARAM_ENABLED, "boolean", "true to turn on, false to turn off")
                                putProperty(
                                    PARAM_STRENGTH_LEVEL,
                                    "integer",
                                    "Brightness, 1 to max_strength_level; only when turning on",
                                )
                                putProperty(
                                    PARAM_CAMERA_ID,
                                    "string",
                                    "Camera whose flash to use (default: the back one to turn on, all to turn off)",
                                )
                            },
                        required = listOf(PARAM_ENABLED),
                    ),
            ) { request -> execute(request.arguments) }
        }

        companion object {
            const val TOOL_NAME = "set_flashlight"
            private const val PARAM_ENABLED = "enabled"
            private const val PARAM_STRENGTH_LEVEL = "strength_level"
            private const val PARAM_CAMERA_ID = "camera_id"
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// get_flashlight_state
// ─────────────────────────────────────────────────────────────────────────────

/** `get_flashlight_state`: every flash unit, its torch mode and its brightness range. */
class GetFlashlightStateHandler
    @Inject
    constructor(
        private val torchController: TorchController,
    ) {
        suspend fun execute(): CallToolResult {
            val states = torchController.states()
            val json =
                buildJsonObject {
                    putJsonArray("torches") {
                        states.forEach { state ->
                            addJsonObject {
                                put("camera_id", state.cameraId)
                                put("lens_facing", state.lensFacing)
                                put("state", state.mode.wireName)
                                put("strength_level", state.strengthLevel)
                                put("max_strength_level", state.maxStrengthLevel)
                                put("default_strength_level", state.defaultStrengthLevel)
                            }
                        }
                    }
                }
            return McpToolUtils.untrustedTextResult(json.toString())
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addTool(
                toolName = TOOL_NAME,
                name = "$toolNamePrefix$TOOL_NAME",
                description =
                    "Lists the flash units usable as a flashlight: state on, off or unavailable (camera in use), " +
                        "and brightness (max_strength_level 1 means fixed brightness). Empty when the phone has no " +
                        "flash.",
                inputSchema =
                    ToolSchema(
                        properties = buildJsonObject {},
                        required = listOf(),
                    ),
            ) { execute() }
        }

        companion object {
            const val TOOL_NAME = "get_flashlight_state"
        }
    }
