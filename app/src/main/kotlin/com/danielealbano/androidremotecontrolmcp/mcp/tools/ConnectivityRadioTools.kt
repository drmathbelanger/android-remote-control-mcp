package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.connectivity.Radio
import com.danielealbano.androidremotecontrolmcp.services.mcp.ConnectivityToolDeps
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject

/** How long a switched radio is read back before the tool says it did not change. */
internal const val RADIO_VERIFY_TIMEOUT_MS = 8_000L
private const val MILLIS_PER_SECOND = 1_000L

/**
 * A radio switched by elevated shell commands, read back through the public API.
 *
 * @property commands the commands that switch it on (`true`) or off, the first that exists on the device is run
 */
internal class RadioSwitch(
    val radio: Radio,
    val label: String,
    val commands: (Boolean) -> List<String>,
)

// Commands checked in AOSP 13 to 17: `svc wifi`, `svc data` and `svc bluetooth` are scripts that run
// `cmd wifi set-wifi-enabled`, `cmd phone data` and `cmd bluetooth_manager`; `svc nfc` exists in every version and
// `cmd nfc` in the NFC module. Every one is open to the shell user.
internal val WIFI_SWITCH =
    RadioSwitch(Radio.WIFI, "Wi-Fi") { on ->
        val state = if (on) "enabled" else "disabled"
        listOf("cmd wifi set-wifi-enabled $state", "svc wifi ${enableWord(on)}")
    }

internal val BLUETOOTH_SWITCH =
    RadioSwitch(Radio.BLUETOOTH, "Bluetooth") { on ->
        listOf("cmd bluetooth_manager ${enableWord(on)}", "svc bluetooth ${enableWord(on)}")
    }

internal val MOBILE_DATA_SWITCH =
    RadioSwitch(Radio.MOBILE_DATA, "Mobile data") { on ->
        listOf("svc data ${enableWord(on)}", "cmd phone data ${enableWord(on)}")
    }

internal val AIRPLANE_MODE_SWITCH =
    RadioSwitch(Radio.AIRPLANE_MODE, "Airplane mode") { on ->
        listOf("cmd connectivity airplane-mode ${enableWord(on)}")
    }

internal val NFC_SWITCH =
    RadioSwitch(Radio.NFC, "NFC") { on ->
        listOf("svc nfc ${enableWord(on)}", "cmd nfc ${enableWord(on)}-nfc")
    }

internal val LOCATION_SWITCH =
    RadioSwitch(Radio.LOCATION, "Location") { on ->
        listOf("cmd location set-location-enabled $on")
    }

private fun enableWord(on: Boolean): String = if (on) "enable" else "disable"

/**
 * Switches a radio: does nothing when it is already in the asked state, else runs its elevated command, checks the
 * exit code and the output, then reads the radio back until it changed.
 */
open class RadioToggleHandler internal constructor(
    toolName: String,
    private val deps: ConnectivityToolDeps,
    private val switch: RadioSwitch,
) : ConnectivityToolHandler(toolName) {
    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val enabled = ConnectivityArgs.requireBoolean(arguments, ConnectivityArgs.PARAM_ENABLED)
        requireSupported()
        val word = ConnectivityArgs.onOff(enabled)
        if (deps.state.radioState(switch.radio) == enabled) {
            return McpToolUtils.textResult("${switch.label} is already $word")
        }
        val action = "Turning ${switch.label} $word"
        val run = ConnectivityShell.runFirstAvailable(deps.elevated, switch.commands(enabled), "$action, as asked")
        ConnectivityShell.requireSucceeded(action, run)
        val state =
            ConnectivityShell.awaitState(enabled, RADIO_VERIFY_TIMEOUT_MS) { deps.state.radioState(switch.radio) }
        return when (state) {
            enabled -> McpToolUtils.textResult("${switch.label} turned $word")
            null -> McpToolUtils.textResult("'${run.command}' succeeded; ${switch.label} cannot be read back here")
            else -> throw notChanged(run, enabled)
        }
    }

    private fun requireSupported() {
        if (!deps.state.isSupported(switch.radio)) {
            throw McpToolException.ActionFailed("This device has no ${switch.label}")
        }
    }

    private fun notChanged(
        run: ElevatedRun,
        enabled: Boolean,
    ): McpToolException =
        McpToolException.ActionFailed(
            ConnectivityShell.withOutput(
                "'${run.command}' exited 0, but ${switch.label} is still ${ConnectivityArgs.onOff(!enabled)} after " +
                    "${RADIO_VERIFY_TIMEOUT_MS / MILLIS_PER_SECOND} s.",
                run.result,
            ),
        )

    override fun description(toolNamePrefix: String): String =
        "Turns ${switch.label} on or off with an elevated shell command (Shizuku or root, under the shell elevation " +
            "rules: allowlist or user approval), then reads it back. No-op when already in that state."

    override fun inputSchema(): ToolSchema =
        ConnectivitySchemas.of(
            ConnectivityArgs.PARAM_ENABLED to
                ConnectivitySchemas.boolean("true to turn ${switch.label} on, false to turn it off"),
            required = listOf(ConnectivityArgs.PARAM_ENABLED),
        )
}

class SetWifiEnabledHandler(
    deps: ConnectivityToolDeps,
) : RadioToggleHandler(TOOL_NAME, deps, WIFI_SWITCH) {
    companion object {
        const val TOOL_NAME = "set_wifi_enabled"
    }
}

class SetBluetoothEnabledHandler(
    deps: ConnectivityToolDeps,
) : RadioToggleHandler(TOOL_NAME, deps, BLUETOOTH_SWITCH) {
    companion object {
        const val TOOL_NAME = "set_bluetooth_enabled"
    }
}

class SetMobileDataEnabledHandler(
    deps: ConnectivityToolDeps,
) : RadioToggleHandler(TOOL_NAME, deps, MOBILE_DATA_SWITCH) {
    companion object {
        const val TOOL_NAME = "set_mobile_data_enabled"
    }
}

class SetAirplaneModeHandler(
    deps: ConnectivityToolDeps,
) : RadioToggleHandler(TOOL_NAME, deps, AIRPLANE_MODE_SWITCH) {
    companion object {
        const val TOOL_NAME = "set_airplane_mode"
    }
}

class SetNfcEnabledHandler(
    deps: ConnectivityToolDeps,
) : RadioToggleHandler(TOOL_NAME, deps, NFC_SWITCH) {
    companion object {
        const val TOOL_NAME = "set_nfc_enabled"
    }
}

class SetLocationEnabledHandler(
    deps: ConnectivityToolDeps,
) : RadioToggleHandler(TOOL_NAME, deps, LOCATION_SWITCH) {
    companion object {
        const val TOOL_NAME = "set_location_enabled"
    }
}
