package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.connectivity.Radio
import com.danielealbano.androidremotecontrolmcp.services.mcp.ConnectivityToolDeps
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject

private const val SCAN_TIMEOUT_MS = 10_000L
private const val DEFAULT_SCAN_LIMIT = 50
private const val MAX_SCAN_LIMIT = 200L
private const val LIST_NETWORKS_COMMAND = "cmd wifi list-networks"

/**
 * The security type names `WifiConfiguration.getSecurityTypeName` prints, some with spaces, each optionally followed by
 * `^` (added by auto-upgrade) and joined by `/` (AOSP 13 to 17).
 */
private const val SECURITY_NAME =
    "(?:wpa3 enterprise 192-bit|wpa3 enterprise|passpoint r1/r2|passpoint r3|wpa2-enterprise|wpa2-psk|wpa3-sae|" +
        "wapi-psk|wapi-cert|open|wep|owe|dpp|unknown)\\^?"

/** One row of `cmd wifi list-networks`: `%-12d %-32s %-4s` (id, SSID, security types) in AOSP 13 to 17. */
private val SAVED_NETWORK_ROW = Regex("""^\s*(\d+) (.*?) +($SECURITY_NAME(?:/$SECURITY_NAME)*)\s*$""")

/** The same row with a security name this code does not know: the last word is taken as the security. */
private val SAVED_NETWORK_ROW_FALLBACK = Regex("""^\s*(\d+)\s+(.*)\s+(\S+)\s*$""")

/** Reads the saved Wi-Fi networks with `cmd wifi list-networks`, open to the shell user in AOSP 13 to 17. */
internal object SavedWifiNetworks {
    suspend fun list(
        runner: ElevatedCommandRunner,
        justification: String,
    ): List<SavedWifiNetwork> {
        val run = ElevatedRun(LIST_NETWORKS_COMMAND, runner.run(LIST_NETWORKS_COMMAND, justification))
        // The exit code only: the output holds network names, which may contain any word
        if (run.result.exitCode != 0) throw ConnectivityShell.failure("Listing the saved Wi-Fi networks", run)
        return parse(run.result.output)
    }

    /** The rows of [output]; the header, "No networks" and any other line are skipped. */
    fun parse(output: String): List<SavedWifiNetwork> =
        output.lines().mapNotNull { line ->
            (SAVED_NETWORK_ROW.matchEntire(line) ?: SAVED_NETWORK_ROW_FALLBACK.matchEntire(line))?.let { match ->
                val (id, ssid, security) = match.destructured
                id.toIntOrNull()?.let { SavedWifiNetwork(it, ssid.trim(), security) }
            }
        }
}

// ─────────────────────────────────────────────────────────────────────────────
// scan_wifi_networks
// ─────────────────────────────────────────────────────────────────────────────

class ScanWifiNetworksHandler(
    private val deps: ConnectivityToolDeps,
) : ConnectivityToolHandler(TOOL_NAME) {
    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val fresh = McpToolUtils.optionalBoolean(arguments, PARAM_FRESH, true)
        val limit = McpToolUtils.optionalInt(arguments, PARAM_LIMIT, DEFAULT_SCAN_LIMIT)
        McpToolUtils.validatePositiveRange(limit.toLong(), PARAM_LIMIT, MAX_SCAN_LIMIT)
        val missing = deps.wifiScanner.missingPermissions()
        if (missing.isNotEmpty()) throw ConnectivityPermissions.denied(missing, deps.state.packageName)
        val outcome =
            try {
                deps.wifiScanner.scan(fresh, SCAN_TIMEOUT_MS)
            } catch (e: SecurityException) {
                throw McpToolException.PermissionDenied("Android refused the scan results: ${e.message}", e)
            }
        val json = ConnectivityToolJson.scan(outcome, limit, deps.state.radioState(Radio.LOCATION))
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    override fun description(toolNamePrefix: String): String =
        "Lists the Wi-Fi networks around (name, BSSID, signal, frequency, security), strongest first. Android " +
            "throttles scans (about 4 per 2 minutes): when it refuses one, the latest results are returned with " +
            "fresh=false. Needs NEARBY_WIFI_DEVICES and ACCESS_FINE_LOCATION, and location on for results."

    override fun inputSchema(): ToolSchema =
        ConnectivitySchemas.of(
            PARAM_FRESH to ConnectivitySchemas.boolean("Ask Android for a new scan first (default true, up to 10 s)"),
            PARAM_LIMIT to ConnectivitySchemas.integer("Maximum networks returned (default 50)", 1L..MAX_SCAN_LIMIT),
        )

    companion object {
        const val TOOL_NAME = "scan_wifi_networks"
        private const val PARAM_FRESH = "fresh"
        private const val PARAM_LIMIT = "limit"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// list_saved_wifi_networks
// ─────────────────────────────────────────────────────────────────────────────

class ListSavedWifiNetworksHandler(
    private val deps: ConnectivityToolDeps,
) : ConnectivityToolHandler(TOOL_NAME) {
    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val networks = SavedWifiNetworks.list(deps.elevated, "List the saved Wi-Fi networks, as asked")
        return McpToolUtils.untrustedTextResult(ConnectivityToolJson.savedNetworks(networks).toString())
    }

    override fun description(toolNamePrefix: String): String =
        "Lists the saved Wi-Fi networks (network_id, name, security) with an elevated shell command (Shizuku or " +
            "root, under the shell elevation rules). Passwords are never returned."

    override fun inputSchema(): ToolSchema = ConnectivitySchemas.of()

    companion object {
        const val TOOL_NAME = "list_saved_wifi_networks"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// disconnect_wifi
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `disconnect_wifi`. Android has no way for this app to drop the Wi-Fi connection while keeping
 * the network: `WifiManager.disconnect()` always fails for apps targeting Android 10 or later (its documentation), and
 * `cmd wifi` has no disconnect command in AOSP 13 to 17. The tool says so, and names the two ways that exist.
 */
class DisconnectWifiHandler(
    private val deps: ConnectivityToolDeps,
    private val toolNamePrefix: String,
) : ConnectivityToolHandler(TOOL_NAME) {
    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        if (deps.state.wifiConnection() == null) return McpToolUtils.textResult("Wi-Fi is not connected")
        throw McpToolException.ActionFailed(
            "Android offers no way to disconnect from Wi-Fi while keeping the network: WifiManager.disconnect() " +
                "always fails for apps targeting Android 10+, and 'cmd wifi' has no disconnect command (AOSP 13 to " +
                "17). Use ${toolNamePrefix}${ForgetWifiNetworkHandler.TOOL_NAME} to remove the network, or " +
                "${toolNamePrefix}${SetWifiEnabledHandler.TOOL_NAME} with enabled=false to turn Wi-Fi off",
        )
    }

    override fun description(toolNamePrefix: String): String =
        "Disconnects from Wi-Fi when possible. Android gives apps no way to disconnect while keeping the network, so " +
            "when connected this returns an error naming ${toolNamePrefix}${ForgetWifiNetworkHandler.TOOL_NAME} and " +
            "${toolNamePrefix}${SetWifiEnabledHandler.TOOL_NAME}. Succeeds when Wi-Fi is not connected."

    override fun inputSchema(): ToolSchema = ConnectivitySchemas.of()

    companion object {
        const val TOOL_NAME = "disconnect_wifi"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// forget_wifi_network
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `forget_wifi_network`: forgets the saved networks with the given id or name, then lists the
 * saved networks in the same elevated command to check they are gone (`forget-network` waits only 500 ms for its
 * answer, and prints "Forget failed" with exit code 0).
 */
class ForgetWifiNetworkHandler(
    private val deps: ConnectivityToolDeps,
) : ConnectivityToolHandler(TOOL_NAME) {
    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val ids = targetIds(arguments)
        if (ids.isEmpty()) return McpToolUtils.textResult("No saved network has that name; nothing to forget")
        val command = ids.joinToString("; ") { "cmd wifi forget-network $it" } + "; $LIST_NETWORKS_COMMAND"
        val action = "Forgetting Wi-Fi network ${ids.joinToString()}"
        val run = ElevatedRun(command, deps.elevated.run(command, "$action, as asked"))
        if (ConnectivityShell.isRootOnly(run.result)) throw ConnectivityShell.failure(action, run)
        val remaining = SavedWifiNetworks.parse(run.result.output).map { it.networkId }.filter { it in ids }
        if (remaining.isNotEmpty()) {
            throw ConnectivityShell.failure("$action (still saved: ${remaining.joinToString()})", run)
        }
        val forgotten = run.result.output.contains(FORGOTTEN_MARKER)
        val idText = ids.joinToString()
        return McpToolUtils.textResult(
            if (forgotten) "Forgot Wi-Fi network $idText" else "No saved network has id $idText; nothing to forget",
        )
    }

    // The ids to forget: network_id as given, or every saved network named ssid (empty when none is)
    private suspend fun targetIds(arguments: JsonObject?): List<Int> {
        val hasId = arguments?.get(PARAM_NETWORK_ID) != null
        val hasSsid = arguments?.get(PARAM_SSID) != null
        if (hasId == hasSsid) {
            throw McpToolException.InvalidParams("Give exactly one of '$PARAM_NETWORK_ID' and '$PARAM_SSID'")
        }
        return if (hasId) {
            val id = McpToolUtils.requireInt(arguments, PARAM_NETWORK_ID)
            if (id < 0) throw McpToolException.InvalidParams("Parameter '$PARAM_NETWORK_ID' must be >= 0, got: $id")
            listOf(id)
        } else {
            val ssid = ConnectivityArgs.ssid(McpToolUtils.requireString(arguments, PARAM_SSID), PARAM_SSID)
            SavedWifiNetworks
                .list(deps.elevated, "Find the saved Wi-Fi network '$ssid' to forget, as asked")
                .filter { it.ssid == ssid }
                .map { it.networkId }
        }
    }

    override fun description(toolNamePrefix: String): String =
        "Forgets a saved Wi-Fi network (Android disconnects from it if connected), by network_id (from " +
            "${toolNamePrefix}${ListSavedWifiNetworksHandler.TOOL_NAME}) or by name (every saved network with that " +
            "name). Elevated shell command (Shizuku or root, under the shell elevation rules)."

    override fun inputSchema(): ToolSchema =
        ConnectivitySchemas.of(
            PARAM_NETWORK_ID to ConnectivitySchemas.integer("Saved network id", 0L..Int.MAX_VALUE.toLong()),
            PARAM_SSID to ConnectivitySchemas.string("Network name; used when network_id is not given"),
        )

    companion object {
        const val TOOL_NAME = "forget_wifi_network"
        private const val PARAM_NETWORK_ID = "network_id"
        private const val PARAM_SSID = "ssid"
        private const val FORGOTTEN_MARKER = "Forget successful"
    }
}
