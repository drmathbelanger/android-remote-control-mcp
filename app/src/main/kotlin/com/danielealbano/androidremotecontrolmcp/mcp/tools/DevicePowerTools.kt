package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.device.DevicePowerController
import com.danielealbano.androidremotecontrolmcp.services.device.DevicePowerControllerImpl
import com.danielealbano.androidremotecontrolmcp.services.device.PowerAction
import com.danielealbano.androidremotecontrolmcp.services.device.PowerOutcome
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.serialization.json.JsonObject

private const val SECONDS = DevicePowerControllerImpl.START_DELAY_SECONDS

private val HAPPENING =
    mapOf(
        PowerAction.REBOOT to "the phone restarts",
        PowerAction.SHUTDOWN to "the phone turns off",
    )

/**
 * Runs [action] once `confirm` is true and answers before the phone goes down: an error when the command was refused
 * or ended within the early window, else a confirmation that says what happens next.
 */
private suspend fun requestPower(
    power: DevicePowerController,
    action: PowerAction,
    arguments: JsonObject?,
): CallToolResult {
    if (!McpToolUtils.optionalBoolean(arguments, "confirm", false)) {
        throw McpToolException.InvalidParams("Parameter 'confirm': $POWER_CONFIRM_SENTENCE")
    }
    return when (val outcome = power.request(action)) {
        PowerOutcome.Pending -> {
            McpToolUtils.textResult(
                "Requested: once the elevated command '${DevicePowerControllerImpl.commandOf(action)}' is approved " +
                    "on the phone (at once when auto-allowed or allowlisted), ${HAPPENING.getValue(action)} $SECONDS " +
                    "seconds later and this server stops. If the server still answers after that, the command was " +
                    "refused, timed out or failed: the server log shows the approval, shell_list the command.",
            )
        }

        is PowerOutcome.Ended -> {
            throw McpToolException.ActionFailed(
                "'${action.command}' ended without acting (exit ${outcome.result.exitCode}): shell_list and " +
                    "shell_output show its output",
            )
        }
    }
}

/** `reboot_device`: restarts the phone through the elevated shell. */
class RebootDeviceHandler(
    private val power: DevicePowerController,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult = requestPower(power, PowerAction.REBOOT, arguments)

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Restarts the phone with '${DevicePowerControllerImpl.commandOf(PowerAction.REBOOT)}' through " +
                    "Shizuku or root, approved on the phone unless allowed. Answers BEFORE the restart (it starts " +
                    "$SECONDS s after the approval); the server then stops and comes back only if it starts at boot.",
            inputSchema = DeviceStatusToolSchemas.power,
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "reboot_device"
    }
}

/** `shutdown_device`: turns the phone off through the elevated shell. */
class ShutdownDeviceHandler(
    private val power: DevicePowerController,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult = requestPower(power, PowerAction.SHUTDOWN, arguments)

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Turns the phone off with '${DevicePowerControllerImpl.commandOf(PowerAction.SHUTDOWN)}' through " +
                    "Shizuku or root, approved on the phone unless allowed. Answers BEFORE it turns off (" +
                    "$SECONDS s after the approval); the server stays down until someone turns the phone on.",
            inputSchema = DeviceStatusToolSchemas.power,
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "shutdown_device"
    }
}
