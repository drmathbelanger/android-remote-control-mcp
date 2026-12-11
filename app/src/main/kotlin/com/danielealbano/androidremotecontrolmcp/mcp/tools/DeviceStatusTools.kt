package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.device.DeviceStatusProvider
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.serialization.json.JsonObject

/** The elevated command of `get_thermal_status` with `include_zones`. */
internal const val THERMAL_ZONES_COMMAND = "dumpsys thermalservice"

/** `get_device_info`: hardware, Android build, clocks, languages, time zone and screen. */
class GetDeviceInfoHandler(
    private val status: DeviceStatusProvider,
) {
    fun execute(): CallToolResult =
        McpToolUtils.untrustedTextResult(DeviceStatusJson.deviceInfo(status.deviceInfo()).toString())

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Returns the phone's manufacturer, model, SoC, ABIs, Android version, SDK level, build, security " +
                    "patch, time since boot (with and without deep sleep), languages, time zone and screen (physical " +
                    "pixels, density, refresh rate, rotation).",
            inputSchema = DeviceStatusToolSchemas.empty,
        ) { _ -> execute() }
    }

    companion object {
        const val TOOL_NAME = "get_device_info"
    }
}

/** `get_battery_status`: level, charging, health, temperature, voltage, current and power saving. */
class GetBatteryStatusHandler(
    private val status: DeviceStatusProvider,
) {
    fun execute(): CallToolResult =
        McpToolUtils.untrustedTextResult(DeviceStatusJson.battery(status.battery()).toString())

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Returns the battery level (%), status, plug type, health, temperature (Celsius), voltage (mV), " +
                    "current now and average (microamps, sign as the phone reports it), charge counter, cycle count " +
                    "(Android 14+), charge time remaining, and the power saver, Doze and battery optimization state. " +
                    "Values the phone does not report are null.",
            inputSchema = DeviceStatusToolSchemas.empty,
        ) { _ -> execute() }
    }

    companion object {
        const val TOOL_NAME = "get_battery_status"
    }
}

/** `get_storage_status`: every storage volume with its size and free space. */
class GetStorageStatusHandler(
    private val status: DeviceStatusProvider,
) {
    fun execute(): CallToolResult =
        McpToolUtils.untrustedTextResult(DeviceStatusJson.storage(status.storage()).toString())

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Lists the storage volumes (internal storage first, then SD cards and USB drives) with their name, " +
                    "state, path, total and free bytes (null when not mounted), and for internal storage the bytes " +
                    "apps could get once caches are cleared.",
            inputSchema = DeviceStatusToolSchemas.empty,
        ) { _ -> execute() }
    }

    companion object {
        const val TOOL_NAME = "get_storage_status"
    }
}

/** `get_memory_status`: the phone's RAM. */
class GetMemoryStatusHandler(
    private val status: DeviceStatusProvider,
) {
    fun execute(): CallToolResult =
        McpToolUtils.untrustedTextResult(DeviceStatusJson.memory(status.memory()).toString())

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Returns the RAM in bytes: total, available, the threshold under which Android considers memory " +
                    "low, whether it is low now, and the RAM the phone is sold with (Android 14+).",
            inputSchema = DeviceStatusToolSchemas.empty,
        ) { _ -> execute() }
    }

    companion object {
        const val TOOL_NAME = "get_memory_status"
    }
}

/** `get_thermal_status`: the thermal status, headroom, battery temperature and, elevated, every zone. */
class GetThermalStatusHandler(
    private val status: DeviceStatusProvider,
    private val elevated: ElevatedCommandRunner,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val includeZones = McpToolUtils.optionalBoolean(arguments, "include_zones", false)
        val thermal = status.thermal()
        val zones =
            if (includeZones) {
                elevated.run(THERMAL_ZONES_COMMAND, "Read the phone's temperatures, as the MCP client asked")
            } else {
                null
            }
        return McpToolUtils.untrustedTextResult(DeviceStatusJson.thermal(thermal, zones).toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Returns the thermal status (none, light, moderate, severe, critical, emergency, shutdown), the " +
                    "thermal headroom (1.0 = throttling starts; null when not available) and the battery " +
                    "temperature (Celsius). include_zones: true adds the output of 'dumpsys thermalservice' " +
                    "(temperature per zone), run elevated through Shizuku or root, approved on the phone unless " +
                    "allowed.",
            inputSchema = DeviceStatusToolSchemas.thermal,
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "get_thermal_status"
    }
}
