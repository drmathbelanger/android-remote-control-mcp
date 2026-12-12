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
private const val VERIFY_SECONDS = RADIO_VERIFY_TIMEOUT_MS / MILLIS_PER_SECOND

/**
 * A radio switched by elevated shell commands, read back through the public API.
 *
 * @property note what the tool description adds for this radio, given the tool name prefix
 * @property commands the commands that switch it on (`true`) or off, tried in turn until the radio changed
 */
internal class RadioSwitch(
    val radio: Radio,
    val label: String,
    val note: (String) -> String = { "" },
    val commands: (Boolean) -> List<String>,
)

// Commands checked in AOSP 13 to 17: `svc wifi`, `svc data` and `svc bluetooth` are scripts that run
// `cmd wifi set-wifi-enabled`, `cmd phone data` and `cmd bluetooth_manager`. Every one is open to the shell user.
internal val WIFI_SWITCH =
    RadioSwitch(Radio.WIFI, "Wi-Fi") { on ->
        val state = if (on) "enabled" else "disabled"
        listOf("cmd wifi set-wifi-enabled $state", "svc wifi ${enableWord(on)}")
    }

internal val BLUETOOTH_SWITCH =
    RadioSwitch(Radio.BLUETOOTH, "Bluetooth") { on ->
        listOf("cmd bluetooth_manager ${enableWord(on)}", "svc bluetooth ${enableWord(on)}")
    }

// Android reads the data switch per SIM (`mobile_data<subId>` when a SIM has its own): the global `mobile_data`
// setting may not move, so the state is read back with TelephonyManager.isDataEnabled, as get_network_state does
internal val MOBILE_DATA_SWITCH =
    RadioSwitch(
        Radio.MOBILE_DATA,
        "Mobile data",
        note = { prefix ->
            " Read the state with ${prefix}${GetNetworkStateHandler.TOOL_NAME} (mobile_data_enabled): the global " +
                "'mobile_data' setting does not change when the SIM has its own."
        },
    ) { on -> listOf("svc data ${enableWord(on)}", "cmd phone data ${enableWord(on)}") }

internal val AIRPLANE_MODE_SWITCH =
    RadioSwitch(Radio.AIRPLANE_MODE, "Airplane mode") { on ->
        listOf("cmd connectivity airplane-mode ${enableWord(on)}")
    }

// `cmd nfc enable-nfc|disable-nfc` is the NFC service's own command, open to the shell user: in packages/apps/Nfc
// on Android 15, in the NFC module from Android 16. Android 13 and 14 have no NFC shell command (`cmd nfc` prints "No
// shell command implementation."), so `svc nfc` follows; on Android 17 a Pixel kills `svc nfc disable` (exit 137).
// `[persist]`, brackets included, is the argument the code compares to keep NFC off after a reboot, as `svc nfc` does.
internal val NFC_SWITCH =
    RadioSwitch(Radio.NFC, "NFC") { on ->
        val nfcCommand = if (on) "enable-nfc" else "disable-nfc '[persist]'"
        listOf("cmd nfc $nfcCommand", "svc nfc ${enableWord(on)}")
    }

internal val LOCATION_SWITCH =
    RadioSwitch(Radio.LOCATION, "Location") { on ->
        listOf("cmd location set-location-enabled $on")
    }

private fun enableWord(on: Boolean): String = if (on) "enable" else "disable"

/**
 * Switches a radio: does nothing when it is already in the asked state, else runs its elevated commands in turn,
 * moving to the next one when a command does not exist, fails (exit code or output), or leaves the radio unchanged,
 * until the radio reads back in the asked state. When every command failed, the error says what Android did with each.
 */
open class RadioToggleHandler internal constructor(
    toolName: String,
    private val deps: ConnectivityToolDeps,
    private val switch: RadioSwitch,
) : ConnectivityToolHandler(toolName) {
    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val enabled = ConnectivityArgs.requireBoolean(arguments, ConnectivityArgs.PARAM_ENABLED)
        requireSupported()
        if (deps.state.radioState(switch.radio) == enabled) {
            return McpToolUtils.textResult("${switch.label} is already ${ConnectivityArgs.onOff(enabled)}")
        }
        val attempts = mutableListOf<ElevatedRun>()
        val done = switch.commands(enabled).firstNotNullOfOrNull { command -> attempt(command, enabled, attempts) }
        return McpToolUtils.textResult(done ?: throw failed(attempts, enabled))
    }

    private fun requireSupported() {
        if (!deps.state.isSupported(switch.radio)) {
            throw McpToolException.ActionFailed("This device has no ${switch.label}")
        }
    }

    // Runs [command] and records it in [attempts]. Returns the success text once the radio reads back in the asked
    // state, or cannot be read back; null when the command does not exist, failed, or left the radio unchanged.
    private suspend fun attempt(
        command: String,
        enabled: Boolean,
        attempts: MutableList<ElevatedRun>,
    ): String? {
        val word = ConnectivityArgs.onOff(enabled)
        val run = ElevatedRun(command, deps.elevated.run(command, "Turning ${switch.label} $word, as asked"))
        attempts += run
        if (ConnectivityShell.isMissing(run.result) || ConnectivityShell.reportsFailure(run.result)) return null
        val state =
            ConnectivityShell.awaitState(enabled, RADIO_VERIFY_TIMEOUT_MS) { deps.state.radioState(switch.radio) }
        return when (state) {
            enabled -> "${switch.label} turned $word"
            null -> "'$command' succeeded; ${switch.label} cannot be read back here"
            else -> null
        }
    }

    // The error once every command was tried: PermissionDenied when Android kept them for root, else what each did
    private fun failed(
        attempts: List<ElevatedRun>,
        enabled: Boolean,
    ): McpToolException {
        val action = "Turning ${switch.label} ${ConnectivityArgs.onOff(enabled)}"
        val ran = attempts.filterNot { ConnectivityShell.isMissing(it.result) }
        if (ran.isNotEmpty() && ran.all { ConnectivityShell.isRootOnly(it.result) }) {
            return ConnectivityShell.failure(action, ran.first())
        }
        val what = attempts.joinToString("; ") { describe(it, enabled) }
        return McpToolException.ActionFailed(ConnectivityShell.withOutput("$action failed: $what.", attempts))
    }

    private fun describe(
        run: ElevatedRun,
        enabled: Boolean,
    ): String {
        val outcome =
            when {
                ConnectivityShell.isMissing(run.result) -> "does not exist on this Android version"
                ConnectivityShell.reportsFailure(run.result) -> ConnectivityShell.exitText(run.result)
                else -> "exited 0, but ${switch.label} stayed ${ConnectivityArgs.onOff(!enabled)} for $VERIFY_SECONDS s"
            }
        return "'${run.command}' $outcome"
    }

    override fun description(toolNamePrefix: String): String =
        "Turns ${switch.label} on or off with an elevated shell command (Shizuku or root, under the shell elevation " +
            "rules: allowlist or user approval), then reads it back. No-op when already in that state." +
            switch.note(toolNamePrefix)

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
