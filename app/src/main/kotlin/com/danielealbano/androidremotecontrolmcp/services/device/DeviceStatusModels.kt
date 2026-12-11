package com.danielealbano.androidremotecontrolmcp.services.device

/** What the phone says about itself: hardware, Android build, clocks, language, time zone and screen. */
data class DeviceInfo(
    val manufacturer: String?,
    val brand: String?,
    val model: String?,
    val device: String?,
    val product: String?,
    val hardware: String?,
    val socManufacturer: String?,
    val socModel: String?,
    val supportedAbis: List<String>,
    val androidVersion: String?,
    val sdkInt: Int,
    val securityPatch: String?,
    val buildId: String?,
    val buildDisplay: String?,
    val buildFingerprint: String?,
    val buildType: String?,
    val elapsedSinceBootMs: Long,
    val awakeSinceBootMs: Long,
    val bootTimeEpochMs: Long,
    val locales: List<String>,
    val timeZone: String,
    val timeZoneOffsetMinutes: Int,
    val screen: ScreenInfo?,
)

/** The default display: its physical size in pixels, density, refresh rate and rotation in degrees. */
data class ScreenInfo(
    val widthPx: Int,
    val heightPx: Int,
    val densityDpi: Int,
    val refreshRateHz: Float,
    val rotationDegrees: Int,
)

/**
 * The battery as `ACTION_BATTERY_CHANGED` and [android.os.BatteryManager] report it. Every value Android does not
 * give on this phone is null.
 */
data class BatteryStatus(
    val levelPercent: Int?,
    val status: String,
    val plugged: String,
    val health: String,
    val temperatureCelsius: Double?,
    val voltageMillivolts: Int?,
    val technology: String?,
    val batteryLow: Boolean?,
    val cycleCount: Int?,
    val currentNowMicroamps: Int?,
    val currentAverageMicroamps: Int?,
    val chargeCounterMicroampHours: Int?,
    val energyCounterNanowattHours: Long?,
    val chargeTimeRemainingMs: Long?,
    val powerSaveMode: Boolean,
    val deviceIdleMode: Boolean,
    val ignoringBatteryOptimizations: Boolean,
)

/** One storage volume: what Android calls it and, when it can be measured, its size and free space in bytes. */
data class StorageVolumeStatus(
    val description: String?,
    val uuid: String?,
    val path: String?,
    val state: String,
    val primary: Boolean,
    val removable: Boolean,
    val emulated: Boolean,
    val totalBytes: Long?,
    val freeBytes: Long?,
    val allocatableBytes: Long?,
)

/** The phone's memory as [android.app.ActivityManager.MemoryInfo] reports it, in bytes. */
data class MemoryStatus(
    val totalBytes: Long,
    val availableBytes: Long,
    val lowMemoryThresholdBytes: Long,
    val lowMemory: Boolean,
    val advertisedBytes: Long?,
)

/** The thermal state of the phone and its battery temperature; [headroom] is null where Android has no forecast. */
data class ThermalStatus(
    val status: String,
    val headroom: Float?,
    val batteryTemperatureCelsius: Double?,
)
