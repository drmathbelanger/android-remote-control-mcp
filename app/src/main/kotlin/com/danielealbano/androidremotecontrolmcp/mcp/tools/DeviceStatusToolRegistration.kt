package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.services.mcp.DeviceStatusToolDeps

/** Registers every enabled device status and diagnostics tool. */
fun registerDeviceStatusTools(
    registrar: LoggedToolRegistrar,
    deps: DeviceStatusToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    registerStatusTools(registrar, deps, toolNamePrefix, perms)
    registerSensorTools(registrar, deps, toolNamePrefix, perms)
    registerDiagnosticsTools(registrar, deps, toolNamePrefix, perms)
}

private fun registerStatusTools(
    registrar: LoggedToolRegistrar,
    deps: DeviceStatusToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    if (perms.isToolEnabled(GetDeviceInfoHandler.TOOL_NAME)) {
        GetDeviceInfoHandler(deps.status).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(GetBatteryStatusHandler.TOOL_NAME)) {
        GetBatteryStatusHandler(deps.status).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(GetStorageStatusHandler.TOOL_NAME)) {
        GetStorageStatusHandler(deps.status).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(GetMemoryStatusHandler.TOOL_NAME)) {
        GetMemoryStatusHandler(deps.status).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(GetThermalStatusHandler.TOOL_NAME)) {
        GetThermalStatusHandler(deps.status, deps.elevated).register(registrar, toolNamePrefix)
    }
}

private fun registerSensorTools(
    registrar: LoggedToolRegistrar,
    deps: DeviceStatusToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    if (perms.isToolEnabled(ListSensorsHandler.TOOL_NAME)) {
        ListSensorsHandler(deps.sensors).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ReadSensorHandler.TOOL_NAME)) {
        ReadSensorHandler(deps.sensors).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(GetStepCountHandler.TOOL_NAME)) {
        GetStepCountHandler(deps.sensors).register(registrar, toolNamePrefix)
    }
}

private fun registerDiagnosticsTools(
    registrar: LoggedToolRegistrar,
    deps: DeviceStatusToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    if (perms.isToolEnabled(RebootDeviceHandler.TOOL_NAME)) {
        RebootDeviceHandler(deps.power).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ShutdownDeviceHandler.TOOL_NAME)) {
        ShutdownDeviceHandler(deps.power).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ReadLogcatHandler.TOOL_NAME)) {
        ReadLogcatHandler(deps.logcat, deps.elevated, deps.settings).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(DumpsysHandler.TOOL_NAME)) {
        DumpsysHandler(deps.elevated).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ListDumpsysServicesHandler.TOOL_NAME)) {
        ListDumpsysServicesHandler(deps.elevated).register(registrar, toolNamePrefix)
    }
}
