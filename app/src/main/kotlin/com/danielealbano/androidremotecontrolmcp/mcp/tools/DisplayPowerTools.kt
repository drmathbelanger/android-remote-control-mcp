package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.mcp.DisplayToolDeps
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The screen power tools, in registration order. */
internal fun displayPowerHandlers(deps: DisplayToolDeps): List<DisplayToolHandler> =
    listOf(
        WakeScreenHandler(deps),
        SleepScreenHandler(deps),
        GetScreenPowerStateHandler(deps),
    ) + displayLockHandlers(deps)

// ─────────────────────────────────────────────────────────────────────────────
// wake_screen
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `wake_screen`: turns the screen on with a wake lock, or with the elevated wake-up key when
 * Android ignores the wake lock. Does not unlock.
 */
class WakeScreenHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    @Suppress("UnusedParameter")
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val how = turnScreenOn(deps)
        val locked = deps.power.state().keyguardLocked
        return McpToolUtils.textResult("$how. Lock screen showing: $locked")
    }

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Turns the screen on (does not unlock). Falls back to the elevated shell if Android ignores " +
                "the wake lock.",
            noParamsSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "wake_screen"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// sleep_screen
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `sleep_screen`: turns the screen off with the elevated sleep key. When the elevated shell
 * refuses (no backend, elevation off, blocklisted, or the approval denied: the runner does not tell them apart) it
 * locks the screen through accessibility instead (which also turns it off on most devices) and says why, unless
 * `lock_if_no_elevation` is false.
 */
class SleepScreenHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val lockFallback = McpToolUtils.optionalBoolean(arguments, PARAM_LOCK_FALLBACK, true)
        if (!deps.power.state().interactive) return McpToolUtils.textResult("The screen was already off")
        val text =
            try {
                runElevatedOrFail(deps.elevated, SLEEP_COMMAND, "Turn the screen off as the agent asked")
                "Screen turned off"
            } catch (e: McpToolException.PermissionDenied) {
                if (!lockFallback) throw e
                McpToolUtils.handleActionResult(deps.lock.keyguard.lockScreen(), "")
                "No elevated shell (${e.message}); the screen was locked through accessibility instead, " +
                    "which turns it off on most devices"
            }
        return McpToolUtils.textResult(text)
    }

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Turns the screen off (elevated shell). If elevation is unavailable or refused, locks the screen " +
                "instead unless $PARAM_LOCK_FALLBACK is false.",
            ToolSchema(
                properties =
                    buildJsonObject {
                        booleanProperty(
                            PARAM_LOCK_FALLBACK,
                            "Lock through accessibility if no elevated shell. Default: true.",
                        )
                    },
                required = listOf(),
            ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "sleep_screen"
        private const val PARAM_LOCK_FALLBACK = "lock_if_no_elevation"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// get_screen_power_state
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `get_screen_power_state`: screen on, locked, secured, unlock PIN configured. */
class GetScreenPowerStateHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    @Suppress("UnusedParameter")
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val state = deps.power.state()
        val pinConfigured = deps.lock.unlockPinStore.isConfigured()
        val json =
            buildJsonObject {
                put("screen_on", state.interactive)
                put("lock_screen_showing", state.keyguardLocked)
                put("device_locked", state.deviceLocked)
                put("lock_screen_secure", state.keyguardSecure)
                put("device_secure", state.deviceSecure)
                put("unlock_pin_configured", pinConfigured)
                deps.power.screenOnHoldRemainingMs()?.let { put("keep_screen_on_remaining_ms", it) }
            }
        return McpToolUtils.textResult(json.toString())
    }

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Returns whether the screen is on, the lock screen showing, the device locked and secured, " +
                "and whether an unlock PIN is configured in the app.",
            noParamsSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "get_screen_power_state"
    }
}
