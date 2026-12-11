package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.mcp.ConnectivityToolDeps
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject

/**
 * The hotspot to start.
 *
 * @property password null for an open hotspot
 * @property band the preferred band, empty for Android's default
 */
internal class HotspotConfig(
    val ssid: String,
    val security: String,
    val password: String?,
    val band: String,
)

/** The parameters of `set_hotspot_enabled`, validated before they reach a command line. */
internal object HotspotParams {
    const val SSID = "ssid"
    const val SECURITY = "security"
    const val PASSWORD = "password"
    const val BAND = "band"
    private const val OPEN = "open"
    private const val DEFAULT_SECURITY = "wpa2"
    val SECURITY_TYPES = listOf(DEFAULT_SECURITY, "wpa3", "wpa3_transition", OPEN)
    val BANDS = listOf("2", "5", "6", "any")

    fun config(arguments: JsonObject?): HotspotConfig {
        val ssid = ConnectivityArgs.ssid(McpToolUtils.requireString(arguments, SSID), SSID)
        val security = keyword(arguments, SECURITY, SECURITY_TYPES, DEFAULT_SECURITY)
        val password = ConnectivityArgs.optionalSecret(arguments, PASSWORD)
        val isOpen = security == OPEN
        if (isOpen == (password != null)) {
            throw McpToolException.InvalidParams("'$PASSWORD' is required, unless security is open, which refuses it")
        }
        val passphrase = password?.let { ConnectivityArgs.passphrase(it, PASSWORD) }
        return HotspotConfig(ssid, security, passphrase, keyword(arguments, BAND, BANDS, ""))
    }

    private fun keyword(
        arguments: JsonObject?,
        name: String,
        allowed: List<String>,
        default: String,
    ): String {
        val value = McpToolUtils.optionalString(arguments, name, default)
        return if (value == default) value else ShellArgs.keyword(value, allowed.toSet(), name)
    }
}

/**
 * MCP tool handler for `set_hotspot_enabled`: starts a Wi-Fi hotspot with `cmd wifi start-softap` or stops it with
 * `cmd wifi stop-softap`. Checked in AOSP: both are open to the shell user on Android 13 and 14 and kept for root
 * from Android 15; `start-softap` "doesn't activate internet tethering" (its own help text). The password reaches the
 * command through a secret file, never through the command line.
 */
class SetHotspotEnabledHandler(
    private val deps: ConnectivityToolDeps,
) : ConnectivityToolHandler(TOOL_NAME) {
    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val enabled = ConnectivityArgs.requireBoolean(arguments, ConnectivityArgs.PARAM_ENABLED)
        return if (enabled) start(HotspotParams.config(arguments)) else stop()
    }

    private suspend fun stop(): CallToolResult {
        val action = "Stopping the hotspot"
        val run = ElevatedRun(STOP_COMMAND, deps.elevated.run(STOP_COMMAND, "$action, as asked"))
        if (!run.result.output.contains(STOPPED_MARKER)) throw ConnectivityShell.failure(action, run)
        return McpToolUtils.textResult("Hotspot stopped")
    }

    private suspend fun start(config: HotspotConfig): CallToolResult {
        val secret = config.password?.let { deps.secrets.write(it) }
        try {
            val passwordPart = secret?.let { " \"\$(cat ${ShellArgs.quote(it.absolutePath)})\"" }.orEmpty()
            val bandPart = if (config.band.isEmpty()) "" else " -b ${config.band}"
            val command =
                "cmd wifi start-softap ${ShellArgs.quote(config.ssid)} ${config.security}$passwordPart$bandPart"
            val action = "Starting the hotspot"
            val run = ElevatedRun(command, deps.elevated.run(command, "$action '${config.ssid}', as asked"))
            // A hotspot already on makes the callback print the success line, then the start fails: failure first
            val started = !ConnectivityShell.reportsFailure(run.result) && run.result.output.contains(STARTED_MARKER)
            if (!started) throw ConnectivityShell.failure(action, run)
        } finally {
            secret?.let { deps.secrets.delete(it) }
        }
        return McpToolUtils.textResult("Hotspot '${config.ssid}' started (without internet sharing)")
    }

    override fun description(toolNamePrefix: String): String =
        "Starts or stops a Wi-Fi hotspot with an elevated shell command (Android 13-14: Shizuku or root; " +
            "Android 15+: root only). The hotspot gets the given name and password; Android's command does not " +
            "share the mobile internet through it. Stopping also stops a hotspot started in Settings."

    override fun inputSchema(): ToolSchema =
        ConnectivitySchemas.of(
            ConnectivityArgs.PARAM_ENABLED to ConnectivitySchemas.boolean("true to start the hotspot, false to stop"),
            HotspotParams.SSID to ConnectivitySchemas.string("Hotspot name, 1-32 bytes. Required to start"),
            HotspotParams.SECURITY to ConnectivitySchemas.enum("Security, default wpa2", HotspotParams.SECURITY_TYPES),
            HotspotParams.PASSWORD to
                ConnectivitySchemas.string("8-63 printable ASCII characters, unless security is open"),
            HotspotParams.BAND to
                ConnectivitySchemas.enum("Preferred band in GHz; default: Android's (2.4 GHz)", HotspotParams.BANDS),
            required = listOf(ConnectivityArgs.PARAM_ENABLED),
        )

    companion object {
        const val TOOL_NAME = "set_hotspot_enabled"
        private const val STOP_COMMAND = "cmd wifi stop-softap"
        private const val STARTED_MARKER = "SAP is enabled successfully"
        private const val STOPPED_MARKER = "Soft AP stopped successfully"
    }
}
