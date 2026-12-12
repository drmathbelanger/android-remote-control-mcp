package com.danielealbano.androidremotecontrolmcp.services.device

import android.os.BatteryManager
import android.os.PowerManager

private const val UNKNOWN = "unknown"
private const val TENTHS_PER_DEGREE = 10.0

private val BATTERY_STATUSES =
    mapOf(
        BatteryManager.BATTERY_STATUS_CHARGING to "charging",
        BatteryManager.BATTERY_STATUS_DISCHARGING to "discharging",
        BatteryManager.BATTERY_STATUS_NOT_CHARGING to "not_charging",
        BatteryManager.BATTERY_STATUS_FULL to "full",
    )

private val BATTERY_HEALTHS =
    mapOf(
        BatteryManager.BATTERY_HEALTH_GOOD to "good",
        BatteryManager.BATTERY_HEALTH_OVERHEAT to "overheat",
        BatteryManager.BATTERY_HEALTH_DEAD to "dead",
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE to "over_voltage",
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE to "failure",
        BatteryManager.BATTERY_HEALTH_COLD to "cold",
    )

private val PLUG_TYPES =
    listOf(
        BatteryManager.BATTERY_PLUGGED_AC to "ac",
        BatteryManager.BATTERY_PLUGGED_USB to "usb",
        BatteryManager.BATTERY_PLUGGED_WIRELESS to "wireless",
        BatteryManager.BATTERY_PLUGGED_DOCK to "dock",
    )

private val THERMAL_STATUSES =
    mapOf(
        PowerManager.THERMAL_STATUS_NONE to "none",
        PowerManager.THERMAL_STATUS_LIGHT to "light",
        PowerManager.THERMAL_STATUS_MODERATE to "moderate",
        PowerManager.THERMAL_STATUS_SEVERE to "severe",
        PowerManager.THERMAL_STATUS_CRITICAL to "critical",
        PowerManager.THERMAL_STATUS_EMERGENCY to "emergency",
        PowerManager.THERMAL_STATUS_SHUTDOWN to "shutdown",
    )

/** The wire names of the battery and thermal codes Android reports. */
internal object DeviceStatusCodes {
    fun batteryStatus(code: Int): String = BATTERY_STATUSES[code] ?: UNKNOWN

    fun batteryHealth(code: Int): String = BATTERY_HEALTHS[code] ?: UNKNOWN

    /** The plug types set in [mask], joined with `+`, or `unplugged`. */
    fun plugged(mask: Int): String =
        PLUG_TYPES
            .filter { (bit, _) -> mask and bit != 0 }
            .joinToString("+") { it.second }
            .ifEmpty { "unplugged" }

    fun thermalStatus(code: Int): String = THERMAL_STATUSES[code] ?: UNKNOWN

    /** A battery temperature in tenths of a degree as degrees Celsius; null for Android's "not reported" value. */
    fun celsiusFromTenths(tenths: Int): Double? = tenths.takeIf { it != Int.MIN_VALUE }?.div(TENTHS_PER_DEGREE)

    /** A [BatteryManager] integer property, or null when this phone does not report it. */
    fun intProperty(value: Int): Int? = value.takeUnless { it == Int.MIN_VALUE }

    /** A [BatteryManager] long property, or null when this phone does not report it. */
    fun longProperty(value: Long): Long? = value.takeUnless { it == Long.MIN_VALUE }
}
