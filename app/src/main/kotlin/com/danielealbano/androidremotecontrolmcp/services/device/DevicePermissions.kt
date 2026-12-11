package com.danielealbano.androidremotecontrolmcp.services.device

import android.Manifest
import android.hardware.Sensor
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException

/** The runtime permissions the device tools need, and how a missing one is reported. */
internal object DevicePermissions {
    /** The permission Android requires to read a sensor of [type], or null when it requires none. */
    fun forSensorType(type: Int): String? =
        when (type) {
            Sensor.TYPE_STEP_COUNTER, Sensor.TYPE_STEP_DETECTOR -> Manifest.permission.ACTIVITY_RECOGNITION
            Sensor.TYPE_HEART_RATE -> Manifest.permission.BODY_SENSORS
            else -> null
        }

    /** The error for [permission] not granted to [packageName], with the adb command that grants it. */
    fun denied(
        permission: String,
        packageName: String,
    ): McpToolException.PermissionDenied =
        McpToolException.PermissionDenied(
            "The app does not hold $permission. Grant it once with: adb shell pm grant $packageName $permission",
        )
}
