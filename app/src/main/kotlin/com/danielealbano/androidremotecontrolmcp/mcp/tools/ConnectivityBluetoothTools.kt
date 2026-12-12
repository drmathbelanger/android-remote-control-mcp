package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.Manifest
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.connectivity.BluetoothDeviceEntry
import com.danielealbano.androidremotecontrolmcp.services.connectivity.Radio
import com.danielealbano.androidremotecontrolmcp.services.mcp.ConnectivityToolDeps
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject

private const val PARAM_ADDRESS = "address"
private const val BLUETOOTH_SETTINGS_ACTION = "android.settings.BLUETOOTH_SETTINGS"
private const val PROFILES_NOTE =
    " (on the profiles apps can see: headset, a2dp, hearing_aid, le_audio, hid_device, gatt)"

/** The paired devices, after checking the device has Bluetooth and BLUETOOTH_CONNECT is granted. */
private suspend fun pairedDevices(deps: ConnectivityToolDeps): List<BluetoothDeviceEntry> {
    if (!deps.state.isSupported(Radio.BLUETOOTH)) throw McpToolException.ActionFailed("This device has no Bluetooth")
    if (!deps.bluetooth.hasConnectPermission()) {
        throw ConnectivityPermissions.denied(listOf(Manifest.permission.BLUETOOTH_CONNECT), deps.state.packageName)
    }
    return deps.bluetooth.pairedDevices()
}

// ─────────────────────────────────────────────────────────────────────────────
// list_bluetooth_devices
// ─────────────────────────────────────────────────────────────────────────────

class ListBluetoothDevicesHandler(
    private val deps: ConnectivityToolDeps,
) : ConnectivityToolHandler(TOOL_NAME) {
    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val devices = pairedDevices(deps)
        val json = ConnectivityToolJson.bluetoothDevices(deps.state.radioState(Radio.BLUETOOTH), devices)
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    override fun description(toolNamePrefix: String): String =
        "Lists the paired Bluetooth devices: name, address, type, class, and the profiles each is connected on " +
            "(headset, a2dp, hearing_aid, le_audio, hid_device, gatt). Empty while Bluetooth is off. Battery levels " +
            "are not available to apps. Needs BLUETOOTH_CONNECT."

    override fun inputSchema(): ToolSchema = ConnectivitySchemas.of()

    companion object {
        const val TOOL_NAME = "list_bluetooth_devices"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// connect_bluetooth_device, disconnect_bluetooth_device
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Connects or disconnects a paired device when it is not already in that state. Android gives apps no way to do it:
 * the profiles' `connect()` and `disconnect()` are system APIs, and `cmd bluetooth_manager` only has `enable`,
 * `disable`, `enableBle`, `disableBle` and `wait-for-state` (AOSP 13 to 17). So when the device is not already in the
 * asked state, the tool returns an error naming the ways that exist, and changes nothing.
 */
open class BluetoothConnectionHandler internal constructor(
    toolName: String,
    private val deps: ConnectivityToolDeps,
    private val toolNamePrefix: String,
    private val connect: Boolean,
) : ConnectivityToolHandler(toolName) {
    private val state = if (connect) "connected" else "disconnected"

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val address = ConnectivityArgs.macAddress(McpToolUtils.requireString(arguments, PARAM_ADDRESS), PARAM_ADDRESS)
        val devices = pairedDevices(deps)
        requireBluetoothOn()
        val device = devices.firstOrNull { it.address.equals(address, ignoreCase = true) } ?: throw notPaired(address)
        if (device.connected == connect) return McpToolUtils.textResult("$address is already $state$PROFILES_NOTE")
        throw McpToolException.ActionFailed(
            "Android gives apps no way to ${verb()} a paired device: the profiles' connect() and disconnect() are " +
                "system APIs, and 'cmd bluetooth_manager' has no such command. ${alternatives()}",
        )
    }

    private fun requireBluetoothOn() {
        if (deps.state.radioState(Radio.BLUETOOTH) == false) {
            throw McpToolException.ActionFailed(
                "Bluetooth is off: turn it on with ${toolNamePrefix}${SetBluetoothEnabledHandler.TOOL_NAME} first",
            )
        }
    }

    private fun verb(): String = if (connect) "connect" else "disconnect"

    private fun notPaired(address: String): McpToolException =
        McpToolException.ActionFailed(
            "No paired device has the address $address; list them with " +
                "${toolNamePrefix}${ListBluetoothDevicesHandler.TOOL_NAME}",
        )

    private fun alternatives(): String =
        if (connect) {
            "To connect it, open Bluetooth settings with ${toolNamePrefix}send_intent (type activity, action " +
                "$BLUETOOTH_SETTINGS_ACTION) and tap the device, or turn the device off and on: most audio devices " +
                "reconnect on their own"
        } else {
            "To disconnect it, open Bluetooth settings with ${toolNamePrefix}send_intent (type activity, action " +
                "$BLUETOOTH_SETTINGS_ACTION), open the device and tap Disconnect, turn the device off, or turn " +
                "Bluetooth off with ${toolNamePrefix}${SetBluetoothEnabledHandler.TOOL_NAME}"
        }

    override fun description(toolNamePrefix: String): String =
        "Reports whether a paired Bluetooth device is $state. Android gives apps no way to ${verb()} one, so " +
            "when it is not already $state this returns an error with the ways to do it (Bluetooth settings). " +
            "Needs BLUETOOTH_CONNECT."

    override fun inputSchema(): ToolSchema =
        ConnectivitySchemas.of(
            PARAM_ADDRESS to ConnectivitySchemas.string("Device MAC address, as listed by list_bluetooth_devices"),
            required = listOf(PARAM_ADDRESS),
        )
}

class ConnectBluetoothDeviceHandler(
    deps: ConnectivityToolDeps,
    toolNamePrefix: String,
) : BluetoothConnectionHandler(TOOL_NAME, deps, toolNamePrefix, connect = true) {
    companion object {
        const val TOOL_NAME = "connect_bluetooth_device"
    }
}

class DisconnectBluetoothDeviceHandler(
    deps: ConnectivityToolDeps,
    toolNamePrefix: String,
) : BluetoothConnectionHandler(TOOL_NAME, deps, toolNamePrefix, connect = false) {
    companion object {
        const val TOOL_NAME = "disconnect_bluetooth_device"
    }
}
