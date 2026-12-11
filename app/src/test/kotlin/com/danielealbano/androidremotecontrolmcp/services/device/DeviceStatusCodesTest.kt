package com.danielealbano.androidremotecontrolmcp.services.device

import android.Manifest
import android.hardware.Sensor
import android.os.BatteryManager
import android.os.PowerManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("DeviceStatusCodes and DevicePermissions")
class DeviceStatusCodesTest {
    @Test
    fun `names the battery status and health, unknown otherwise`() {
        assertEquals("charging", DeviceStatusCodes.batteryStatus(BatteryManager.BATTERY_STATUS_CHARGING))
        assertEquals("full", DeviceStatusCodes.batteryStatus(BatteryManager.BATTERY_STATUS_FULL))
        assertEquals("unknown", DeviceStatusCodes.batteryStatus(BatteryManager.BATTERY_STATUS_UNKNOWN))
        assertEquals("overheat", DeviceStatusCodes.batteryHealth(BatteryManager.BATTERY_HEALTH_OVERHEAT))
        assertEquals("unknown", DeviceStatusCodes.batteryHealth(Int.MIN_VALUE))
    }

    @Test
    fun `joins the plug types and says unplugged without one`() {
        assertEquals("unplugged", DeviceStatusCodes.plugged(0))
        assertEquals("usb", DeviceStatusCodes.plugged(BatteryManager.BATTERY_PLUGGED_USB))
        assertEquals(
            "ac+wireless",
            DeviceStatusCodes.plugged(BatteryManager.BATTERY_PLUGGED_AC or BatteryManager.BATTERY_PLUGGED_WIRELESS),
        )
    }

    @Test
    fun `names the thermal status`() {
        assertEquals("none", DeviceStatusCodes.thermalStatus(PowerManager.THERMAL_STATUS_NONE))
        assertEquals("shutdown", DeviceStatusCodes.thermalStatus(PowerManager.THERMAL_STATUS_SHUTDOWN))
        assertEquals("unknown", DeviceStatusCodes.thermalStatus(Int.MIN_VALUE))
    }

    @Test
    fun `turns unreported values into null`() {
        assertEquals(31.5, DeviceStatusCodes.celsiusFromTenths(315))
        assertNull(DeviceStatusCodes.celsiusFromTenths(Int.MIN_VALUE))
        assertEquals(-250_000, DeviceStatusCodes.intProperty(-250_000))
        assertNull(DeviceStatusCodes.intProperty(Int.MIN_VALUE))
        assertNull(DeviceStatusCodes.longProperty(Long.MIN_VALUE))
    }

    @Test
    fun `names the permission each restricted sensor needs`() {
        val activity = Manifest.permission.ACTIVITY_RECOGNITION
        assertEquals(activity, DevicePermissions.forSensorType(Sensor.TYPE_STEP_COUNTER))
        assertEquals(activity, DevicePermissions.forSensorType(Sensor.TYPE_STEP_DETECTOR))
        assertEquals(Manifest.permission.BODY_SENSORS, DevicePermissions.forSensorType(Sensor.TYPE_HEART_RATE))
        assertNull(DevicePermissions.forSensorType(Sensor.TYPE_ACCELEROMETER))
    }

    @Test
    fun `a missing permission names the adb grant`() {
        val error = DevicePermissions.denied(Manifest.permission.READ_LOGS, "com.example.app")

        assertTrue(error.message!!.contains("adb shell pm grant com.example.app android.permission.READ_LOGS"))
    }
}
