package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.device.BatteryStatus
import com.danielealbano.androidremotecontrolmcp.services.device.DeviceInfo
import com.danielealbano.androidremotecontrolmcp.services.device.MemoryStatus
import com.danielealbano.androidremotecontrolmcp.services.device.ScreenInfo
import com.danielealbano.androidremotecontrolmcp.services.device.StorageVolumeStatus
import com.danielealbano.androidremotecontrolmcp.services.device.ThermalStatus
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** The JSON results of the device status tools. */
internal object DeviceStatusJson {
    fun deviceInfo(info: DeviceInfo): JsonObject =
        buildJsonObject {
            put("manufacturer", info.manufacturer)
            put("brand", info.brand)
            put("model", info.model)
            put("device", info.device)
            put("product", info.product)
            put("hardware", info.hardware)
            put("soc_manufacturer", info.socManufacturer)
            put("soc_model", info.socModel)
            putJsonArray("supported_abis") { info.supportedAbis.forEach { add(it) } }
            put("android_version", info.androidVersion)
            put("sdk_int", info.sdkInt)
            put("security_patch", info.securityPatch)
            put("build_id", info.buildId)
            put("build_display", info.buildDisplay)
            put("build_fingerprint", info.buildFingerprint)
            put("build_type", info.buildType)
            put("elapsed_since_boot_ms", info.elapsedSinceBootMs)
            put("awake_since_boot_ms", info.awakeSinceBootMs)
            put("boot_time_epoch_ms", info.bootTimeEpochMs)
            putJsonArray("locales") { info.locales.forEach { add(it) } }
            put("time_zone", info.timeZone)
            put("time_zone_offset_minutes", info.timeZoneOffsetMinutes)
            val screen = info.screen
            if (screen == null) put("screen", JsonNull) else putJsonObject("screen") { putScreen(screen) }
        }

    fun battery(battery: BatteryStatus): JsonObject =
        buildJsonObject {
            put("level_percent", battery.levelPercent)
            put("status", battery.status)
            put("plugged", battery.plugged)
            put("health", battery.health)
            put("temperature_celsius", battery.temperatureCelsius)
            put("voltage_mv", battery.voltageMillivolts)
            put("technology", battery.technology)
            put("battery_low", battery.batteryLow)
            put("cycle_count", battery.cycleCount)
            put("current_now_ua", battery.currentNowMicroamps)
            put("current_average_ua", battery.currentAverageMicroamps)
            put("charge_counter_uah", battery.chargeCounterMicroampHours)
            put("energy_counter_nwh", battery.energyCounterNanowattHours)
            put("charge_time_remaining_ms", battery.chargeTimeRemainingMs)
            put("power_save_mode", battery.powerSaveMode)
            put("device_idle_mode", battery.deviceIdleMode)
            put("ignoring_battery_optimizations", battery.ignoringBatteryOptimizations)
        }

    fun storage(volumes: List<StorageVolumeStatus>): JsonObject =
        buildJsonObject {
            putJsonArray("volumes") {
                volumes.forEach { volume -> add(buildJsonObject { putVolume(volume) }) }
            }
        }

    fun memory(memory: MemoryStatus): JsonObject =
        buildJsonObject {
            put("total_bytes", memory.totalBytes)
            put("available_bytes", memory.availableBytes)
            put("low_memory_threshold_bytes", memory.lowMemoryThresholdBytes)
            put("low_memory", memory.lowMemory)
            put("advertised_bytes", memory.advertisedBytes)
        }

    fun thermal(
        thermal: ThermalStatus,
        zones: ElevatedCommandResult?,
    ): JsonObject =
        buildJsonObject {
            put("status", thermal.status)
            put("headroom", thermal.headroom)
            put("battery_temperature_celsius", thermal.batteryTemperatureCelsius)
            if (zones != null) {
                putJsonObject("zones") {
                    put("exit_code", zones.exitCode)
                    put("truncated", zones.truncated)
                    put("output", zones.output)
                }
            }
        }

    private fun JsonObjectBuilder.putScreen(screen: ScreenInfo) {
        put("width_px", screen.widthPx)
        put("height_px", screen.heightPx)
        put("density_dpi", screen.densityDpi)
        put("refresh_rate_hz", screen.refreshRateHz)
        put("rotation_degrees", screen.rotationDegrees)
    }

    private fun JsonObjectBuilder.putVolume(volume: StorageVolumeStatus) {
        put("description", volume.description)
        put("uuid", volume.uuid)
        put("path", volume.path)
        put("state", volume.state)
        put("primary", volume.primary)
        put("removable", volume.removable)
        put("emulated", volume.emulated)
        put("total_bytes", volume.totalBytes)
        put("free_bytes", volume.freeBytes)
        put("allocatable_bytes", volume.allocatableBytes)
    }
}
