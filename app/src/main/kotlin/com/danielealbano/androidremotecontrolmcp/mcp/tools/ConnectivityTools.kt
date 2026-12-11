package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.connectivity.SpeedTestLimits
import com.danielealbano.androidremotecontrolmcp.services.mcp.ConnectivityToolDeps
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject

private const val BYTES_PER_MEGABYTE = 1_048_576L
private const val MILLIS_PER_SECOND = 1_000L
private const val FIRST_SUCCESS_STATUS = 200
private const val LAST_SUCCESS_STATUS = 299
private const val FIRST_REDIRECT_STATUS = 300
private const val LAST_REDIRECT_STATUS = 399

// ─────────────────────────────────────────────────────────────────────────────
// get_network_state
// ─────────────────────────────────────────────────────────────────────────────

class GetNetworkStateHandler(
    private val deps: ConnectivityToolDeps,
) : ConnectivityToolHandler(TOOL_NAME) {
    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val json = ConnectivityToolJson.networkState(deps.state.snapshot(), deps.state.hasFineLocation())
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    override fun description(toolNamePrefix: String): String =
        "Network state: the default network (transports, validated, metered, VPN, IP addresses, DNS, estimated " +
            "bandwidth), Wi-Fi (SSID, BSSID, signal, frequency, link speed; the SSID needs ACCESS_FINE_LOCATION), " +
            "cellular (operator, network type, roaming, SIM state), and airplane mode, mobile data, Wi-Fi, " +
            "Bluetooth, NFC and location switches. hotspot_enabled is always null: Android does not tell apps."

    override fun inputSchema(): ToolSchema = ConnectivitySchemas.of()

    companion object {
        const val TOOL_NAME = "get_network_state"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// test_network_speed
// ─────────────────────────────────────────────────────────────────────────────

class TestNetworkSpeedHandler(
    private val deps: ConnectivityToolDeps,
) : ConnectivityToolHandler(TOOL_NAME) {
    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val url = McpToolUtils.requireString(arguments, PARAM_URL)
        val megabytes = McpToolUtils.optionalLong(arguments, PARAM_MAX_MEGABYTES, DEFAULT_MEGABYTES)
        McpToolUtils.validatePositiveRange(megabytes, PARAM_MAX_MEGABYTES, MAX_MEGABYTES)
        val seconds = McpToolUtils.optionalLong(arguments, PARAM_MAX_SECONDS, DEFAULT_SECONDS)
        McpToolUtils.validatePositiveRange(seconds, PARAM_MAX_SECONDS, MAX_SECONDS)
        val limits = SpeedTestLimits(megabytes * BYTES_PER_MEGABYTE, seconds * MILLIS_PER_SECOND)
        val result = deps.speedTester.measure(url, limits)
        requireSuccessStatus(result.httpStatus)
        val json = ConnectivityToolJson.speedTest(url, result, deps.state.snapshot().active)
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    private fun requireSuccessStatus(status: Int) {
        if (status in FIRST_SUCCESS_STATUS..LAST_SUCCESS_STATUS) return
        val isRedirect = status in FIRST_REDIRECT_STATUS..LAST_REDIRECT_STATUS
        val redirect = if (isRedirect) " (a redirect, not followed: give the final URL)" else ""
        throw McpToolException.ActionFailed("The server answered HTTP $status$redirect")
    }

    override fun description(toolNamePrefix: String): String =
        "Measures the download speed by downloading the given http(s) URL (never following redirects) until it " +
            "ends, max_megabytes arrived or max_seconds passed; the body is dropped. Returns Mbps, time to first " +
            "byte, and Android's bandwidth estimate for the link. The app's download settings apply (HTTP allowed, " +
            "local network block)."

    override fun inputSchema(): ToolSchema =
        ConnectivitySchemas.of(
            PARAM_URL to ConnectivitySchemas.string("http(s) URL of a large file"),
            PARAM_MAX_MEGABYTES to
                ConnectivitySchemas.integer("Stop after this many MiB (default 10)", 1L..MAX_MEGABYTES),
            PARAM_MAX_SECONDS to
                ConnectivitySchemas.integer("Stop after this many seconds (default 10)", 1L..MAX_SECONDS),
            required = listOf(PARAM_URL),
        )

    companion object {
        const val TOOL_NAME = "test_network_speed"
        private const val PARAM_URL = "url"
        private const val PARAM_MAX_MEGABYTES = "max_megabytes"
        private const val PARAM_MAX_SECONDS = "max_seconds"
        private const val DEFAULT_MEGABYTES = 10L
        private const val MAX_MEGABYTES = 100L
        private const val DEFAULT_SECONDS = 10L
        private const val MAX_SECONDS = 30L
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Registration function
// ─────────────────────────────────────────────────────────────────────────────

/** Every connectivity tool, in the order they are registered. */
internal fun connectivityToolHandlers(
    deps: ConnectivityToolDeps,
    toolNamePrefix: String,
): List<ConnectivityToolHandler> =
    listOf(
        GetNetworkStateHandler(deps),
        TestNetworkSpeedHandler(deps),
        SetWifiEnabledHandler(deps),
        ScanWifiNetworksHandler(deps),
        ListSavedWifiNetworksHandler(deps),
        ConnectWifiHandler(deps),
        DisconnectWifiHandler(deps, toolNamePrefix),
        ForgetWifiNetworkHandler(deps),
        SetBluetoothEnabledHandler(deps),
        ListBluetoothDevicesHandler(deps),
        ConnectBluetoothDeviceHandler(deps, toolNamePrefix),
        DisconnectBluetoothDeviceHandler(deps, toolNamePrefix),
        SetMobileDataEnabledHandler(deps),
        SetAirplaneModeHandler(deps),
        SetHotspotEnabledHandler(deps),
        SetNfcEnabledHandler(deps),
        SetLocationEnabledHandler(deps),
    )

/**
 * Registers every enabled connectivity tool.
 *
 * Called from `McpServerService.startServer` during server startup.
 */
fun registerConnectivityTools(
    registrar: LoggedToolRegistrar,
    deps: ConnectivityToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    connectivityToolHandlers(deps, toolNamePrefix)
        .filter { perms.isToolEnabled(it.toolName) }
        .forEach { it.register(registrar, toolNamePrefix) }
}
