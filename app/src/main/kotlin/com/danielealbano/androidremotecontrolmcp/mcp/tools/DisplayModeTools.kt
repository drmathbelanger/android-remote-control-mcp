package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.mcp.DisplayToolDeps
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject

/** The largest `screen_brightness` value. */
private const val BRIGHTNESS_MAX = 255

/** The largest brightness percentage. */
private const val PERCENT_MAX = 100

/** The `stay_on_while_plugged_in` mask for AC, USB and wireless charging. */
private const val STAY_ON_ALL_CHARGERS = 7

/** The dark mode and keep-screen-on tools, in registration order. */
internal fun displayModeHandlers(deps: DisplayToolDeps): List<DisplayToolHandler> =
    listOf(SetDarkModeHandler(deps), SetKeepScreenOnHandler(deps))

/** The integer [name] of [arguments], or null when it is absent. */
internal fun optionalIntOrNull(
    arguments: JsonObject?,
    name: String,
): Int? = if (arguments?.get(name) == null) null else McpToolUtils.requireInt(arguments, name)

/** The brightness `set_brightness` was asked for: a level and/or the adaptive mode. */
internal data class BrightnessRequest(
    val level: Int?,
    val auto: Boolean?,
)

// ─────────────────────────────────────────────────────────────────────────────
// set_brightness
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `set_brightness`: the brightness level (raw 0-255, or a percentage) and adaptive brightness. A
 * level given without `auto` also turns adaptive brightness off, so the level takes effect.
 */
class SetBrightnessHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val request = parse(arguments)
        requireSystemSettingsWrite(deps.settings)
        val auto = request.auto ?: false
        requireApplied(deps.settings.setAutoBrightness(auto), "adaptive brightness")
        request.level?.let { requireApplied(deps.settings.setBrightness(it), "the brightness") }
        val level = request.level?.let { "brightness $it/$BRIGHTNESS_MAX, " }.orEmpty()
        return McpToolUtils.textResult("Set ${level}adaptive brightness ${if (auto) "on" else "off"}")
    }

    internal fun parse(arguments: JsonObject?): BrightnessRequest {
        val level = optionalIntOrNull(arguments, PARAM_LEVEL)
        val percent = optionalIntOrNull(arguments, PARAM_PERCENT)
        val auto = if (arguments?.get(PARAM_AUTO) == null) null else requireBoolean(arguments, PARAM_AUTO)
        brightnessError(level, percent, auto)?.let { throw McpToolException.InvalidParams(it) }
        val resolvedLevel = level ?: percent?.let { it * BRIGHTNESS_MAX / PERCENT_MAX }
        return BrightnessRequest(resolvedLevel, auto ?: resolvedLevel?.let { false })
    }

    private fun brightnessError(
        level: Int?,
        percent: Int?,
        auto: Boolean?,
    ): String? =
        when {
            level == null && percent == null && auto == null -> "Give '$PARAM_LEVEL', '$PARAM_PERCENT' or '$PARAM_AUTO'"
            level != null && percent != null -> "Give '$PARAM_LEVEL' or '$PARAM_PERCENT', not both"
            level != null && level !in 0..BRIGHTNESS_MAX -> "'$PARAM_LEVEL' must be 0-$BRIGHTNESS_MAX, got: $level"
            percent != null && percent !in 0..PERCENT_MAX -> "'$PARAM_PERCENT' must be 0-$PERCENT_MAX, got: $percent"
            else -> null
        }

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Sets the brightness (level or percent) and/or adaptive brightness. A level without auto turns " +
                "adaptive off. Needs WRITE_SETTINGS (granted once over adb).",
            ToolSchema(
                properties =
                    buildJsonObject {
                        integerProperty(PARAM_LEVEL, "Raw brightness 0-$BRIGHTNESS_MAX.")
                        integerProperty(PARAM_PERCENT, "Brightness 0-$PERCENT_MAX % (instead of level).")
                        booleanProperty(PARAM_AUTO, "Adaptive brightness on or off.")
                    },
                required = listOf(),
            ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "set_brightness"
        private const val PARAM_LEVEL = "level"
        private const val PARAM_PERCENT = "percent"
        private const val PARAM_AUTO = "auto"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// set_dark_mode
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `set_dark_mode`: dark, light or automatic theme, through the elevated shell. */
class SetDarkModeHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val mode = McpToolUtils.requireString(arguments, PARAM_MODE)
        val nightArgument =
            MODES[mode]
                ?: throw McpToolException.InvalidParams(
                    "Parameter '$PARAM_MODE' must be one of ${MODES.keys.joinToString()}, got: '$mode'",
                )
        runElevatedOrFail(deps.elevated, "cmd uimode night $nightArgument", "Set the $mode theme as the agent asked")
        return McpToolUtils.textResult("Dark mode set to $mode")
    }

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Sets the system theme: dark, light or auto. Needs the elevated shell (Shizuku or root).",
            ToolSchema(
                properties = buildJsonObject { stringProperty(PARAM_MODE, "Theme.", MODES.keys.toList()) },
                required = listOf(PARAM_MODE),
            ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "set_dark_mode"
        private const val PARAM_MODE = "mode"
        private val MODES = linkedMapOf("dark" to "yes", "light" to "no", "auto" to "auto")
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// set_keep_screen_on
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `set_keep_screen_on`: (a) a wake lock held by the app for a limited time, which keeps the
 * screen on while it is on, and/or (b) Android's "stay awake while charging" developer setting.
 */
class SetKeepScreenOnHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val holdSeconds = optionalIntOrNull(arguments, PARAM_HOLD)
        val whilePlugged =
            if (arguments?.get(PARAM_PLUGGED) == null) null else requireBoolean(arguments, PARAM_PLUGGED)
        validate(holdSeconds, whilePlugged)
        val parts = mutableListOf<String>()
        holdSeconds?.let { parts += applyHold(it) }
        whilePlugged?.let { parts += applyWhilePlugged(it) }
        return McpToolUtils.textResult(parts.joinToString("; "))
    }

    private fun validate(
        hold: Int?,
        whilePlugged: Boolean?,
    ) {
        val error =
            when {
                hold == null && whilePlugged == null -> "Give '$PARAM_HOLD' and/or '$PARAM_PLUGGED'"
                hold != null && hold !in 0..MAX_HOLD_SECONDS -> "'$PARAM_HOLD' must be 0-$MAX_HOLD_SECONDS, got: $hold"
                else -> null
            }
        if (error != null) throw McpToolException.InvalidParams(error)
    }

    private fun applyHold(seconds: Int): String =
        if (seconds == 0) {
            if (deps.power.releaseScreenOn()) "Keep-screen-on hold released" else "No keep-screen-on hold was active"
        } else {
            try {
                deps.power.holdScreenOn(seconds * MILLIS_PER_SECOND)
            } catch (e: SecurityException) {
                throw McpToolException.PermissionDenied("This build lacks the WAKE_LOCK permission: ${e.message}", e)
            }
            "Screen kept on for $seconds s while it is on (does not turn it on)"
        }

    private fun applyWhilePlugged(enabled: Boolean): String {
        if (!deps.settings.canWriteSecureSettings()) {
            throw McpToolException.PermissionDenied(
                "This app may not change global settings (WRITE_SECURE_SETTINGS). Grant it once: adb shell pm grant " +
                    "${deps.settings.packageName()} android.permission.WRITE_SECURE_SETTINGS",
            )
        }
        requireApplied(deps.settings.setStayOnWhilePluggedIn(if (enabled) STAY_ON_ALL_CHARGERS else 0), "stay awake")
        return "Stay awake while charging turned ${if (enabled) "on" else "off"}"
    }

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Keeps the screen on: an app-held hold for N seconds (0 releases), and/or Android's stay awake while " +
                "charging (needs WRITE_SECURE_SETTINGS, granted once over adb).",
            ToolSchema(
                properties =
                    buildJsonObject {
                        integerProperty(PARAM_HOLD, "Seconds to keep the screen on (0-$MAX_HOLD_SECONDS, 0 releases).")
                        booleanProperty(PARAM_PLUGGED, "Stay awake while charging (AC, USB, wireless).")
                    },
                required = listOf(),
            ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "set_keep_screen_on"
        private const val PARAM_HOLD = "hold_seconds"
        private const val PARAM_PLUGGED = "while_plugged_in"
        private const val MAX_HOLD_SECONDS = 86_400
        private const val MILLIS_PER_SECOND = 1_000L
    }
}
