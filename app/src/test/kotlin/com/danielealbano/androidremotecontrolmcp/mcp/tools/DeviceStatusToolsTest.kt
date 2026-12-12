package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.mcp.InFlightToolCalls
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.device.BatteryStatus
import com.danielealbano.androidremotecontrolmcp.services.device.DeviceInfo
import com.danielealbano.androidremotecontrolmcp.services.device.DevicePowerController
import com.danielealbano.androidremotecontrolmcp.services.device.DeviceStatusProvider
import com.danielealbano.androidremotecontrolmcp.services.device.LogcatReader
import com.danielealbano.androidremotecontrolmcp.services.device.MemoryStatus
import com.danielealbano.androidremotecontrolmcp.services.device.ScreenInfo
import com.danielealbano.androidremotecontrolmcp.services.device.SensorReader
import com.danielealbano.androidremotecontrolmcp.services.device.StorageVolumeStatus
import com.danielealbano.androidremotecontrolmcp.services.device.ThermalStatus
import com.danielealbano.androidremotecontrolmcp.services.mcp.DeviceStatusToolDeps
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import com.danielealbano.androidremotecontrolmcp.testutil.RecordingServerLogRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** The JSON object after the untrusted-content warning, asserting the warning comes first. */
internal fun untrustedJson(result: CallToolResult): JsonObject {
    val text = (result.content.single() as TextContent).text
    assertTrue(text.startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING), "missing untrusted-content warning")
    return Json.parseToJsonElement(stripUntrustedWarning(text)).jsonObject
}

@DisplayName("Device status tools")
class DeviceStatusToolsTest {
    private val status = mockk<DeviceStatusProvider>()
    private val elevated = mockk<ElevatedCommandRunner>()

    private val deviceInfo =
        DeviceInfo(
            manufacturer = "Google",
            brand = "google",
            model = "Pixel 10",
            device = "frankel",
            product = "frankel",
            hardware = "frankel",
            socManufacturer = "Google",
            socModel = "Tensor G5",
            supportedAbis = listOf("arm64-v8a"),
            androidVersion = "17",
            sdkInt = 37,
            securityPatch = "2026-12-05",
            buildId = "CP1A.261205.001",
            buildDisplay = "CP1A.261205.001",
            buildFingerprint = "google/frankel/frankel:17/CP1A/1:user/release-keys",
            buildType = "user",
            elapsedSinceBootMs = 3_600_000L,
            awakeSinceBootMs = 1_200_000L,
            bootTimeEpochMs = 1_765_000_000_000L,
            locales = listOf("fr-CA", "en-CA"),
            timeZone = "America/Toronto",
            timeZoneOffsetMinutes = -300,
            screen = ScreenInfo(1080, 2424, 420, 120f, 90),
        )

    @Nested
    @DisplayName("get_device_info")
    inner class DeviceInfoTests {
        @Test
        fun `returns the device info with the untrusted warning`() =
            runTest {
                coEvery { status.deviceInfo() } returns deviceInfo

                val json = untrustedJson(GetDeviceInfoHandler(status).execute())

                assertEquals("Pixel 10", json["model"]?.jsonPrimitive?.content)
                assertEquals(37, json["sdk_int"]?.jsonPrimitive?.int)
                val screen = json["screen"]!!.jsonObject
                val locales = json["locales"]!!.jsonArray
                assertEquals("fr-CA", locales.first().jsonPrimitive.content)
                assertEquals(90, screen["rotation_degrees"]?.jsonPrimitive?.int)
                assertEquals(-300, json["time_zone_offset_minutes"]?.jsonPrimitive?.int)
            }

        @Test
        fun `a missing screen is null`() =
            runTest {
                coEvery { status.deviceInfo() } returns deviceInfo.copy(screen = null)

                val json = untrustedJson(GetDeviceInfoHandler(status).execute())

                assertEquals(JsonNull, json["screen"])
            }
    }

    @Nested
    @DisplayName("get_battery_status")
    inner class BatteryTests {
        @Test
        fun `returns the battery with unreported values as null`() =
            runTest {
                coEvery { status.battery() } returns
                    BatteryStatus(
                        levelPercent = 81,
                        status = "charging",
                        plugged = "usb",
                        health = "good",
                        temperatureCelsius = 31.5,
                        voltageMillivolts = 4210,
                        technology = "Li-ion",
                        batteryLow = false,
                        cycleCount = null,
                        currentNowMicroamps = -350_000,
                        currentAverageMicroamps = null,
                        chargeCounterMicroampHours = 3_900_000,
                        energyCounterNanowattHours = null,
                        chargeTimeRemainingMs = 1_800_000L,
                        powerSaveMode = false,
                        deviceIdleMode = false,
                        ignoringBatteryOptimizations = true,
                    )

                val json = untrustedJson(GetBatteryStatusHandler(status).execute())

                assertEquals(81, json["level_percent"]?.jsonPrimitive?.int)
                assertEquals("charging", json["status"]?.jsonPrimitive?.content)
                assertEquals("31.5", json["temperature_celsius"]?.jsonPrimitive?.content)
                assertEquals(JsonNull, json["cycle_count"])
                assertEquals(JsonNull, json["energy_counter_nwh"])
                assertEquals("true", json["ignoring_battery_optimizations"]?.jsonPrimitive?.content)
            }
    }

    @Nested
    @DisplayName("get_storage_status")
    inner class StorageTests {
        @Test
        fun `lists every volume`() =
            runTest {
                coEvery { status.storage() } returns
                    listOf(
                        StorageVolumeStatus(
                            "Internal shared storage",
                            null,
                            "/storage/emulated/0",
                            "mounted",
                            true,
                            false,
                            true,
                            256_000_000_000L,
                            100_000_000_000L,
                            110_000_000_000L,
                        ),
                        StorageVolumeStatus("SD", "1234-ABCD", null, "unmounted", false, true, false, null, null, null),
                    )

                val volumes = untrustedJson(GetStorageStatusHandler(status).execute())["volumes"]!!.jsonArray

                assertEquals(2, volumes.size)
                assertEquals("256000000000", volumes[0].jsonObject["total_bytes"]?.jsonPrimitive?.content)
                assertEquals(JsonNull, volumes[1].jsonObject["free_bytes"])
                assertEquals("unmounted", volumes[1].jsonObject["state"]?.jsonPrimitive?.content)
            }
    }

    @Nested
    @DisplayName("get_memory_status")
    inner class MemoryTests {
        @Test
        fun `returns the memory`() =
            runTest {
                coEvery { status.memory() } returns MemoryStatus(12_000L, 5_000L, 1_000L, false, 12_884L)

                val json = untrustedJson(GetMemoryStatusHandler(status).execute())

                assertEquals("12000", json["total_bytes"]?.jsonPrimitive?.content)
                assertEquals("false", json["low_memory"]?.jsonPrimitive?.content)
                assertEquals("12884", json["advertised_bytes"]?.jsonPrimitive?.content)
            }
    }

    @Nested
    @DisplayName("get_thermal_status")
    inner class ThermalTests {
        private val handler = GetThermalStatusHandler(status, elevated)

        @Test
        fun `without zones runs no elevated command`() =
            runTest {
                coEvery { status.thermal() } returns ThermalStatus("light", 0.42f, 33.0)

                val json = untrustedJson(handler.execute(null))

                assertEquals("light", json["status"]?.jsonPrimitive?.content)
                assertFalse(json.containsKey("zones"))
                coVerify(exactly = 0) { elevated.run(any(), any()) }
            }

        @Test
        fun `with zones adds the elevated dumpsys output`() =
            runTest {
                coEvery { status.thermal() } returns ThermalStatus("none", null, 30.0)
                coEvery { elevated.run(THERMAL_ZONES_COMMAND, any()) } returns
                    ElevatedCommandResult(0, "Temperature{mValue=36.0, mType=0, mName=CPU}", false)

                val json = untrustedJson(handler.execute(buildJsonObject { put("include_zones", true) }))

                assertEquals(JsonNull, json["headroom"])
                val zones = json["zones"]!!.jsonObject
                assertTrue(zones["output"]!!.jsonPrimitive.content.contains("CPU"))
                coVerify(exactly = 1) { elevated.run("dumpsys thermalservice", any()) }
            }

        @Test
        fun `an elevation refusal reaches the client`() =
            runTest {
                coEvery { status.thermal() } returns ThermalStatus("none", null, 30.0)
                coEvery { elevated.run(any(), any()) } throws McpToolException.PermissionDenied("Refused")

                assertThrows<McpToolException.PermissionDenied> {
                    handler.execute(buildJsonObject { put("include_zones", true) })
                }
            }

        @Test
        fun `include_zones must be a boolean`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(buildJsonObject { put("include_zones", "yes") })
                }
            }
    }

    @Nested
    @DisplayName("registerDeviceStatusTools")
    inner class RegistrationTests {
        private val allTools =
            setOf(
                "get_device_info",
                "get_battery_status",
                "get_storage_status",
                "get_memory_status",
                "get_thermal_status",
                "list_sensors",
                "read_sensor",
                "get_step_count",
                "reboot_device",
                "shutdown_device",
                "read_logcat",
                "dumpsys",
                "list_dumpsys_services",
            )

        private fun registeredNames(perms: ToolPermissionsConfig): List<String> {
            val server = mockk<Server>(relaxed = true)
            val names = mutableListOf<String>()
            every {
                server.addTool(name = capture(names), description = any(), inputSchema = any(), handler = any())
            } returns Unit
            val deps =
                DeviceStatusToolDeps(
                    status,
                    mockk<SensorReader>(),
                    mockk<LogcatReader>(),
                    mockk<DevicePowerController>(),
                    elevated,
                    mockk<SettingsRepository>(),
                )
            val registrar =
                LoggedToolRegistrar(server, RecordingServerLogRepository(), inFlightToolCalls = InFlightToolCalls())
            registerDeviceStatusTools(registrar, deps, "android_", perms)
            return names
        }

        @Test
        fun `registers the thirteen tools with the prefix`() {
            val names = registeredNames(ToolPermissionsConfig())

            assertEquals(allTools.map { "android_$it" }.toSet(), names.toSet())
            assertEquals(allTools.size, names.size)
        }

        @Test
        fun `skips the tools turned off in the settings`() {
            val names = registeredNames(ToolPermissionsConfig(disabledTools = setOf("reboot_device", "dumpsys")))

            assertFalse("android_reboot_device" in names)
            assertFalse("android_dumpsys" in names)
            assertEquals(allTools.size - 2, names.size)
        }
    }
}
