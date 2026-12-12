package com.danielealbano.androidremotecontrolmcp.services.device

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

private const val PERCENT = 100

/** Reads the battery from the sticky `ACTION_BATTERY_CHANGED` broadcast, [BatteryManager] and [PowerManager]. */
internal class BatteryReader(
    private val context: Context,
) {
    fun read(): BatteryStatus {
        val intent = batteryIntent()
        val manager = context.getSystemService(BatteryManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        return BatteryStatus(
            levelPercent = intent?.let { levelPercent(it) },
            status = DeviceStatusCodes.batteryStatus(intent.intExtra(BatteryManager.EXTRA_STATUS)),
            plugged = DeviceStatusCodes.plugged(intent.intExtra(BatteryManager.EXTRA_PLUGGED).coerceAtLeast(0)),
            health = DeviceStatusCodes.batteryHealth(intent.intExtra(BatteryManager.EXTRA_HEALTH)),
            temperatureCelsius = temperatureOf(intent),
            voltageMillivolts = intent.intExtra(BatteryManager.EXTRA_VOLTAGE).takeIf { it > 0 },
            technology = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY),
            batteryLow = intent?.takeIf { it.hasExtra(BatteryManager.EXTRA_BATTERY_LOW) }?.let { lowOf(it) },
            cycleCount = cycleCount(intent),
            currentNowMicroamps = manager?.intProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW),
            currentAverageMicroamps = manager?.intProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE),
            chargeCounterMicroampHours = manager?.intProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER),
            energyCounterNanowattHours =
                manager?.let {
                    DeviceStatusCodes.longProperty(it.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER))
                },
            chargeTimeRemainingMs = manager?.computeChargeTimeRemaining()?.takeIf { it >= 0 },
            powerSaveMode = power?.isPowerSaveMode == true,
            deviceIdleMode = power?.isDeviceIdleMode == true,
            ignoringBatteryOptimizations = power?.isIgnoringBatteryOptimizations(context.packageName) == true,
        )
    }

    /** The battery temperature in degrees Celsius, or null when Android does not report it. */
    fun temperatureCelsius(): Double? = temperatureOf(batteryIntent())

    // ACTION_BATTERY_CHANGED is sticky: registering no receiver returns its last value
    private fun batteryIntent(): Intent? =
        context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            Context.RECEIVER_NOT_EXPORTED,
        )

    private fun temperatureOf(intent: Intent?): Double? =
        DeviceStatusCodes.celsiusFromTenths(intent.intExtra(BatteryManager.EXTRA_TEMPERATURE))

    private fun levelPercent(intent: Intent): Int? {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        return if (level >= 0 && scale > 0) level * PERCENT / scale else null
    }

    private fun lowOf(intent: Intent): Boolean = intent.getBooleanExtra(BatteryManager.EXTRA_BATTERY_LOW, false)

    private fun cycleCount(intent: Intent?): Int? =
        if (intent != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            intent.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1).takeIf { it >= 0 }
        } else {
            null
        }

    private fun Intent?.intExtra(name: String): Int = this?.getIntExtra(name, Int.MIN_VALUE) ?: Int.MIN_VALUE

    private fun BatteryManager.intProperty(id: Int): Int? = DeviceStatusCodes.intProperty(getIntProperty(id))
}
