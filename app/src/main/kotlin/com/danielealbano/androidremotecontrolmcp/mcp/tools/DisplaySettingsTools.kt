package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.app.UiModeManager
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.display.DisplaySettingsController
import com.danielealbano.androidremotecontrolmcp.services.mcp.DisplayToolDeps
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Degrees per `user_rotation` step. */
private const val DEGREES_PER_ROTATION = 90

/** The largest `screen_brightness` value. */
private const val MAX_BRIGHTNESS = 255

/** The largest brightness percentage. */
private const val MAX_PERCENT = 100

/** The display settings tools, in registration order. */
internal fun displaySettingsHandlers(deps: DisplayToolDeps): List<DisplayToolHandler> =
    listOf(
        GetDisplaySettingsHandler(deps),
        SetScreenTimeoutHandler(deps),
        SetAutoRotateHandler(deps),
        SetRotationHandler(deps),
        SetBrightnessHandler(deps),
    ) + displayModeHandlers(deps)

/** Fails with the adb command that grants WRITE_SETTINGS when this app may not write `Settings.System`. */
internal fun requireSystemSettingsWrite(settings: DisplaySettingsController) {
    if (!settings.canWriteSystemSettings()) {
        throw McpToolException.PermissionDenied(
            "This app may not modify system settings (WRITE_SETTINGS). Grant it once: adb shell appops set " +
                "${settings.packageName()} WRITE_SETTINGS allow (or Android Settings > Apps > Special app access > " +
                "Modify system settings).",
        )
    }
}

/** Fails when Android refused to change [what]. */
internal fun requireApplied(
    applied: Boolean,
    what: String,
) {
    if (!applied) throw McpToolException.ActionFailed("Android refused to change $what")
}

/** The name of a [UiModeManager] night mode. */
internal fun nightModeName(mode: Int): String =
    when (mode) {
        UiModeManager.MODE_NIGHT_YES -> "dark"
        UiModeManager.MODE_NIGHT_NO -> "light"
        UiModeManager.MODE_NIGHT_AUTO -> "auto"
        else -> "custom"
    }

// ─────────────────────────────────────────────────────────────────────────────
// get_display_settings
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `get_display_settings`: timeout, rotation, brightness, dark mode, stay-on settings. */
class GetDisplaySettingsHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    @Suppress("UnusedParameter")
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val s = deps.settings.snapshot()
        val json =
            buildJsonObject {
                put("screen_off_timeout_ms", s.screenOffTimeoutMs)
                put("auto_rotate", s.autoRotate)
                put("rotation_degrees", s.userRotation?.let { it * DEGREES_PER_ROTATION })
                put("brightness", s.brightness)
                put("brightness_percent", s.brightness?.let { it * MAX_PERCENT / MAX_BRIGHTNESS })
                put("auto_brightness", s.autoBrightness)
                put("dark_mode", nightModeName(s.nightMode))
                put("dark_active", s.darkActive)
                put("stay_on_while_plugged_in", s.stayOnWhilePluggedIn?.let { it != 0 })
                put("keep_screen_on_remaining_ms", deps.power.screenOnHoldRemainingMs())
                put("can_write_settings", s.canWriteSettings)
                put("can_write_secure_settings", s.canWriteSecureSettings)
            }
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Returns the screen timeout, auto-rotate and rotation, brightness, dark mode, stay-on settings, " +
                "and whether this app may change them.",
            noParamsSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "get_display_settings"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// set_screen_timeout
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `set_screen_timeout`: the delay before the screen turns off. */
class SetScreenTimeoutHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val seconds = McpToolUtils.requireInt(arguments, PARAM_SECONDS)
        if (seconds !in MIN_SECONDS..MAX_SECONDS) {
            throw McpToolException.InvalidParams(
                "Parameter '$PARAM_SECONDS' must be between $MIN_SECONDS and $MAX_SECONDS, got: $seconds",
            )
        }
        requireSystemSettingsWrite(deps.settings)
        requireApplied(deps.settings.setScreenOffTimeout(seconds * MILLIS_PER_SECOND), "the screen timeout")
        return McpToolUtils.textResult("Screen timeout set to $seconds s")
    }

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Sets the delay before the screen turns off. Needs WRITE_SETTINGS (granted once over adb).",
            ToolSchema(
                properties =
                    buildJsonObject {
                        integerProperty(PARAM_SECONDS, "Seconds ($MIN_SECONDS-$MAX_SECONDS).")
                    },
                required = listOf(PARAM_SECONDS),
            ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "set_screen_timeout"
        private const val PARAM_SECONDS = "timeout_seconds"
        private const val MIN_SECONDS = 5
        private const val MAX_SECONDS = 86_400
        private const val MILLIS_PER_SECOND = 1_000
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// set_auto_rotate
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `set_auto_rotate`: turns auto-rotate on or off. */
class SetAutoRotateHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val enabled = requireBoolean(arguments, PARAM_ENABLED)
        requireSystemSettingsWrite(deps.settings)
        requireApplied(deps.settings.setAutoRotate(enabled), "auto-rotate")
        return McpToolUtils.textResult("Auto-rotate turned ${if (enabled) "on" else "off"}")
    }

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Turns auto-rotate on or off. Needs WRITE_SETTINGS (granted once over adb).",
            ToolSchema(
                properties = buildJsonObject { booleanProperty(PARAM_ENABLED, "true: on, false: off.") },
                required = listOf(PARAM_ENABLED),
            ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "set_auto_rotate"
        private const val PARAM_ENABLED = "enabled"
    }
}

/** The required boolean [name] of [arguments]. */
internal fun requireBoolean(
    arguments: JsonObject?,
    name: String,
): Boolean {
    if (arguments?.get(name) == null) throw McpToolException.InvalidParams("Missing required parameter: '$name'")
    return McpToolUtils.optionalBoolean(arguments, name, false)
}

// ─────────────────────────────────────────────────────────────────────────────
// set_rotation
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `set_rotation`: turns auto-rotate off and forces an orientation. */
class SetRotationHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val degrees = McpToolUtils.requireInt(arguments, PARAM_DEGREES)
        if (degrees !in ROTATIONS) {
            throw McpToolException.InvalidParams("Parameter '$PARAM_DEGREES' must be 0, 90, 180 or 270, got: $degrees")
        }
        requireSystemSettingsWrite(deps.settings)
        requireApplied(deps.settings.setAutoRotate(false), "auto-rotate")
        requireApplied(deps.settings.setUserRotation(degrees / DEGREES_PER_ROTATION), "the rotation")
        return McpToolUtils.textResult(
            "Rotation set to $degrees degrees (auto-rotate turned off; an app may still lock its own orientation)",
        )
    }

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Forces the screen rotation and turns auto-rotate off. Needs WRITE_SETTINGS (granted once over adb).",
            ToolSchema(
                properties =
                    buildJsonObject {
                        integerProperty(PARAM_DEGREES, "Clockwise degrees from natural: 0, 90, 180 or 270.")
                    },
                required = listOf(PARAM_DEGREES),
            ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "set_rotation"
        private const val PARAM_DEGREES = "rotation"
        private val ROTATIONS = setOf(0, 90, 180, 270)
    }
}
