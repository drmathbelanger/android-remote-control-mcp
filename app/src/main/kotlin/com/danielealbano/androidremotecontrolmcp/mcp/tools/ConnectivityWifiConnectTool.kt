package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.connectivity.Radio
import com.danielealbano.androidremotecontrolmcp.services.mcp.ConnectivityToolDeps
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject

private const val MILLIS_PER_SECOND = 1_000L
private const val CONNECTION_POLL_MS = 1_000L

/**
 * A Wi-Fi network to connect to.
 *
 * @property password null for `open` and `owe`
 * @property waitSeconds how long to wait for the device to be on the network, 0 not to wait
 */
internal data class WifiConnectRequest(
    val ssid: String,
    val security: String,
    val password: String?,
    val bssid: String?,
    val hidden: Boolean,
    val metered: Boolean,
    val waitSeconds: Int,
)

/** The parameters of `connect_wifi` and the `cmd wifi connect-network` command line they make. */
internal object WifiConnectParams {
    const val SSID = "ssid"
    const val SECURITY = "security"
    const val PASSWORD = "password"
    const val BSSID = "bssid"
    const val HIDDEN = "hidden"
    const val METERED = "metered"
    const val WAIT_SECONDS = "wait_seconds"
    const val MAX_WAIT_SECONDS = 30
    private const val DEFAULT_WAIT_SECONDS = 15
    private val WITH_PASSWORD = setOf("wpa2", "wpa3")

    /** The security types accepted by `connect-network` in every AOSP version from 13 to 17. */
    val SECURITY_TYPES = listOf("open", "owe", "wpa2", "wpa3")

    fun request(arguments: JsonObject?): WifiConnectRequest {
        val ssid = ConnectivityArgs.ssid(McpToolUtils.requireString(arguments, SSID), SSID)
        val password = ConnectivityArgs.optionalSecret(arguments, PASSWORD)
        val hasPassword = password != null
        val defaultSecurity = if (hasPassword) "wpa2" else "open"
        val security =
            ShellArgs.keyword(
                McpToolUtils.optionalString(arguments, SECURITY, defaultSecurity),
                SECURITY_TYPES.toSet(),
                SECURITY,
            )
        val needsPassword = security in WITH_PASSWORD
        if (needsPassword != hasPassword) {
            throw McpToolException.InvalidParams("'$PASSWORD' is required for wpa2 and wpa3, refused otherwise")
        }
        val waitSeconds = McpToolUtils.optionalInt(arguments, WAIT_SECONDS, DEFAULT_WAIT_SECONDS)
        if (waitSeconds !in 0..MAX_WAIT_SECONDS) {
            throw McpToolException.InvalidParams("Parameter '$WAIT_SECONDS' must be between 0 and $MAX_WAIT_SECONDS")
        }
        val bssid = if (arguments?.get(BSSID) != null) McpToolUtils.requireString(arguments, BSSID) else null
        return WifiConnectRequest(
            ssid = ssid,
            security = security,
            password = password?.let { ConnectivityArgs.passphrase(it, PASSWORD) },
            bssid = bssid?.let { ConnectivityArgs.macAddress(it, BSSID) },
            hidden = McpToolUtils.optionalBoolean(arguments, HIDDEN, false),
            metered = McpToolUtils.optionalBoolean(arguments, METERED, false),
            waitSeconds = waitSeconds,
        )
    }

    /**
     * The command line: `connect-network <ssid> <security> [<passphrase>] [-h] [-m] [-b <bssid>]`. The passphrase is
     * read from [secretPath] by the shell, so it never appears in the command line.
     */
    fun command(
        request: WifiConnectRequest,
        secretPath: String?,
    ): String =
        buildString {
            append("cmd wifi connect-network ${ShellArgs.quote(request.ssid)} ${request.security}")
            secretPath?.let { append(" \"\$(cat ${ShellArgs.quote(it)})\"") }
            if (request.hidden) append(" -h")
            if (request.metered) append(" -m")
            request.bssid?.let { append(" -b ${ShellArgs.quote(it)}") }
        }
}

/**
 * MCP tool handler for `connect_wifi`: saves the network and connects to it with `cmd wifi connect-network`, then waits
 * for the device to be on it. Checked in AOSP: open to the shell user from Android 15, kept for root on 13 and 14.
 */
class ConnectWifiHandler(
    private val deps: ConnectivityToolDeps,
) : ConnectivityToolHandler(TOOL_NAME) {
    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val request = WifiConnectParams.request(arguments)
        val run = connect(request)
        ConnectivityShell.requireSucceeded("Connecting to '${request.ssid}'", run)
        val started = "Android started connecting to '${request.ssid}'"
        return when {
            request.waitSeconds == 0 -> McpToolUtils.textResult(started)
            !canReadNetworkName() -> McpToolUtils.textResult("$started; $UNCONFIRMED")
            awaitNetwork(request) -> McpToolUtils.textResult("Connected to '${request.ssid}'")
            else -> throw notConnected(request, started)
        }
    }

    private fun notConnected(
        request: WifiConnectRequest,
        started: String,
    ): McpToolException =
        McpToolException.ActionFailed(
            "$started, but the device was not on it after ${request.waitSeconds} s: wrong password, out of range, " +
                "or still connecting",
        )

    private suspend fun connect(request: WifiConnectRequest): ElevatedRun {
        val secret = request.password?.let { deps.secrets.write(it) }
        return try {
            val command = WifiConnectParams.command(request, secret?.absolutePath)
            val justification = "Connect to the Wi-Fi network '${request.ssid}', as asked"
            ElevatedRun(command, deps.elevated.run(command, justification))
        } finally {
            secret?.let { deps.secrets.delete(it) }
        }
    }

    // Android hides network names without ACCESS_FINE_LOCATION, and with location off
    private fun canReadNetworkName(): Boolean {
        val locationOn = deps.state.radioState(Radio.LOCATION) != false
        return locationOn && deps.state.hasFineLocation()
    }

    // A deadline on the whole wait: each read itself may wait up to a second while Wi-Fi is not connected
    private suspend fun awaitNetwork(request: WifiConnectRequest): Boolean =
        withTimeoutOrNull(request.waitSeconds * MILLIS_PER_SECOND) {
            while (deps.state.wifiConnection()?.ssid != request.ssid) delay(CONNECTION_POLL_MS)
            true
        } ?: false

    override fun description(toolNamePrefix: String): String =
        "Saves a Wi-Fi network and connects to it, then waits until the device is on it. Elevated shell command " +
            "(Android 15+: Shizuku or root; Android 13-14: root only), under the shell elevation rules. The " +
            "password never appears in the command line, the shell log or the result."

    override fun inputSchema(): ToolSchema =
        ConnectivitySchemas.of(
            WifiConnectParams.SSID to ConnectivitySchemas.string("Network name, 1-32 bytes"),
            WifiConnectParams.SECURITY to
                ConnectivitySchemas.enum("Default: wpa2 with a password, else open", WifiConnectParams.SECURITY_TYPES),
            WifiConnectParams.PASSWORD to
                ConnectivitySchemas.string("8-63 printable ASCII characters, for wpa2 and wpa3"),
            WifiConnectParams.BSSID to ConnectivitySchemas.string("Access point MAC address to stick to"),
            WifiConnectParams.HIDDEN to ConnectivitySchemas.boolean("The network does not broadcast its name"),
            WifiConnectParams.METERED to ConnectivitySchemas.boolean("Mark the network metered"),
            WifiConnectParams.WAIT_SECONDS to
                ConnectivitySchemas.integer(
                    "Seconds to wait for the connection (default 15, 0 = do not wait)",
                    0L..WifiConnectParams.MAX_WAIT_SECONDS.toLong(),
                ),
            required = listOf(WifiConnectParams.SSID),
        )

    companion object {
        const val TOOL_NAME = "connect_wifi"
        private const val UNCONFIRMED = "not confirmed: Android hides network names (location access or location off)"
    }
}
