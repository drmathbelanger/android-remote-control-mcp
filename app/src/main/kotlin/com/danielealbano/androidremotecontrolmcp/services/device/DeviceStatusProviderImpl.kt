package com.danielealbano.androidremotecontrolmcp.services.device

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.TimeZone
import javax.inject.Inject

private const val MILLIS_PER_MINUTE = 60_000
private const val DEGREES_PER_QUARTER_TURN = 90
private const val HEADROOM_FORECAST_SECONDS = 0

/**
 * [DeviceStatusProvider] over `Build`, `SystemClock`, the display, battery, storage, memory and thermal APIs, on the IO
 * dispatcher (statfs and the system services block).
 */
class DeviceStatusProviderImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : DeviceStatusProvider {
        private val batteryReader = BatteryReader(context)
        private val storageReader = StorageReader(context)

        override suspend fun deviceInfo(): DeviceInfo = withContext(ioDispatcher) { readDeviceInfo() }

        override suspend fun battery(): BatteryStatus = withContext(ioDispatcher) { batteryReader.read() }

        override suspend fun storage(): List<StorageVolumeStatus> = withContext(ioDispatcher) { storageReader.read() }

        override suspend fun memory(): MemoryStatus = withContext(ioDispatcher) { readMemory() }

        override suspend fun thermal(): ThermalStatus = withContext(ioDispatcher) { readThermal() }

        private fun readDeviceInfo(): DeviceInfo {
            val elapsed = SystemClock.elapsedRealtime()
            val now = System.currentTimeMillis()
            val zone = TimeZone.getDefault()
            val locales = context.resources.configuration.locales
            return DeviceInfo(
                manufacturer = Build.MANUFACTURER,
                brand = Build.BRAND,
                model = Build.MODEL,
                device = Build.DEVICE,
                product = Build.PRODUCT,
                hardware = Build.HARDWARE,
                socManufacturer = Build.SOC_MANUFACTURER,
                socModel = Build.SOC_MODEL,
                supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty(),
                androidVersion = Build.VERSION.RELEASE,
                sdkInt = Build.VERSION.SDK_INT,
                securityPatch = Build.VERSION.SECURITY_PATCH,
                buildId = Build.ID,
                buildDisplay = Build.DISPLAY,
                buildFingerprint = Build.FINGERPRINT,
                buildType = Build.TYPE,
                elapsedSinceBootMs = elapsed,
                awakeSinceBootMs = SystemClock.uptimeMillis(),
                bootTimeEpochMs = now - elapsed,
                locales = (0 until locales.size()).map { locales[it].toLanguageTag() },
                timeZone = zone.id,
                timeZoneOffsetMinutes = zone.getOffset(now) / MILLIS_PER_MINUTE,
                screen = screen(),
            )
        }

        private fun readMemory(): MemoryStatus {
            val info = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info)
            return MemoryStatus(
                totalBytes = info.totalMem,
                availableBytes = info.availMem,
                lowMemoryThresholdBytes = info.threshold,
                lowMemory = info.lowMemory,
                advertisedBytes =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) info.advertisedMem else null,
            )
        }

        private fun readThermal(): ThermalStatus {
            val power = context.getSystemService(PowerManager::class.java)
            return ThermalStatus(
                status = DeviceStatusCodes.thermalStatus(power?.currentThermalStatus ?: Int.MIN_VALUE),
                headroom = power?.getThermalHeadroom(HEADROOM_FORECAST_SECONDS)?.takeUnless { it.isNaN() },
                batteryTemperatureCelsius = batteryReader.temperatureCelsius(),
            )
        }

        private fun screen(): ScreenInfo? {
            val display =
                context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
            val mode = display.mode
            return ScreenInfo(
                widthPx = mode.physicalWidth,
                heightPx = mode.physicalHeight,
                densityDpi = context.resources.displayMetrics.densityDpi,
                refreshRateHz = mode.refreshRate,
                rotationDegrees = display.rotation * DEGREES_PER_QUARTER_TURN,
            )
        }
    }
