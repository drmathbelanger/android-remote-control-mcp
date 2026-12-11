package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.hardware.Sensor
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.device.SensorDescription
import com.danielealbano.androidremotecontrolmcp.services.device.SensorRate
import com.danielealbano.androidremotecontrolmcp.services.device.SensorReadRequest
import com.danielealbano.androidremotecontrolmcp.services.device.SensorReader
import com.danielealbano.androidremotecontrolmcp.services.device.SensorReading
import com.danielealbano.androidremotecontrolmcp.services.device.SensorSample
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("Sensor tools")
class SensorToolsTest {
    private val sensors = mockk<SensorReader>()

    private fun sensor(
        type: Int,
        name: String = "Sensor $type",
    ): SensorDescription =
        SensorDescription(
            type = type,
            stringType = "android.sensor.test",
            name = name,
            vendor = "Vendor",
            version = 1,
            maximumRange = 10f,
            resolution = 0.1f,
            powerMilliamps = 0.5f,
            minDelayMicros = 5_000,
            maxDelayMicros = 200_000,
            reportingMode = "continuous",
            wakeUp = false,
            isDefault = true,
        )

    @Nested
    @DisplayName("list_sensors")
    inner class ListTests {
        @Test
        fun `lists the sensors with the untrusted warning`() {
            every { sensors.listSensors() } returns listOf(sensor(Sensor.TYPE_ACCELEROMETER), sensor(Sensor.TYPE_LIGHT))

            val json = untrustedJson(ListSensorsHandler(sensors).execute())

            assertEquals(2, json["count"]?.jsonPrimitive?.int)
            val second = json["sensors"]!!.jsonArray[1].jsonObject
            assertEquals(Sensor.TYPE_LIGHT, second["type"]?.jsonPrimitive?.int)
        }
    }

    @Nested
    @DisplayName("read_sensor")
    inner class ReadTests {
        private val handler = ReadSensorHandler(sensors)
        private val request = slot<SensorReadRequest>()

        private fun stubRead(samples: List<SensorSample> = emptyList()) {
            coEvery { sensors.read(capture(request)) } returns
                SensorReading(sensor(Sensor.TYPE_ACCELEROMETER), samples, timedOut = samples.isEmpty())
        }

        @Test
        fun `reads with the defaults`() =
            runTest {
                stubRead(listOf(SensorSample(123L, 3, listOf(0.1f, 9.8f, 0.2f))))

                val json = untrustedJson(handler.execute(buildJsonObject { put("type", 1) }))

                val expected = SensorReadRequest(1, null, 1, SensorToolParams.DEFAULT_DURATION_MS, SensorRate.GAME)
                assertEquals(expected, request.captured)
                val sample = json["samples"]!!.jsonArray.single().jsonObject
                assertEquals(3, sample["values"]!!.jsonArray.size)
                assertEquals("false", json["timed_out"]?.jsonPrimitive?.content)
            }

        @Test
        fun `passes every argument`() =
            runTest {
                stubRead()

                val json =
                    untrustedJson(
                        handler.execute(
                            buildJsonObject {
                                put("type", 5)
                                put("name", "Ambient light")
                                put("samples", 20)
                                put("duration_ms", 4_000)
                                put("rate", "ui")
                            },
                        ),
                    )

                assertEquals(SensorReadRequest(5, "Ambient light", 20, 4_000L, SensorRate.UI), request.captured)
                assertEquals("true", json["timed_out"]?.jsonPrimitive?.content)
            }

        @ParameterizedTest
        @ValueSource(
            strings = [
                """{}""",
                """{"type":"1"}""",
                """{"type":1.5}""",
                """{"type":0}""",
                """{"type":-1}""",
                """{"type":1,"samples":0}""",
                """{"type":1,"samples":201}""",
                """{"type":1,"duration_ms":0}""",
                """{"type":1,"duration_ms":30001}""",
                """{"type":1,"rate":"fastest"}""",
                """{"type":1,"name":""}""",
                """{"type":1,"name":7}""",
            ],
        )
        fun `refuses invalid arguments`(arguments: String) =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(parse(arguments)) }
                coVerify(exactly = 0) { sensors.read(any()) }
            }

        @Test
        fun `a missing permission reaches the client`() =
            runTest {
                coEvery { sensors.read(any()) } throws McpToolException.PermissionDenied("ACTIVITY_RECOGNITION")

                assertThrows<McpToolException.PermissionDenied> {
                    handler.execute(buildJsonObject { put("type", Sensor.TYPE_STEP_DETECTOR) })
                }
            }

        @Test
        fun `a refused listener reaches the client`() =
            runTest {
                coEvery { sensors.read(any()) } throws McpToolException.ActionFailed("refused")

                assertThrows<McpToolException.ActionFailed> { handler.execute(buildJsonObject { put("type", 1) }) }
            }
    }

    @Nested
    @DisplayName("get_step_count")
    inner class StepTests {
        private val handler = GetStepCountHandler(sensors)

        @Test
        fun `returns the steps since boot`() =
            runTest {
                every { sensors.listSensors() } returns listOf(sensor(Sensor.TYPE_STEP_COUNTER))
                coEvery { sensors.read(any()) } returns
                    SensorReading(sensor(Sensor.TYPE_STEP_COUNTER), listOf(SensorSample(42L, 3, listOf(1234f))), false)

                val json = untrustedJson(handler.execute())

                assertEquals(1234, json["steps_since_boot"]?.jsonPrimitive?.int)
                coVerify {
                    sensors.read(match { it.type == Sensor.TYPE_STEP_COUNTER && it.maxSamples == 1 })
                }
            }

        @Test
        fun `fails without a step counter`() =
            runTest {
                every { sensors.listSensors() } returns listOf(sensor(Sensor.TYPE_ACCELEROMETER))

                val error = assertThrows<McpToolException.ActionFailed> { handler.execute() }

                assertTrue(error.message!!.contains("no step counter"))
            }

        @Test
        fun `fails when the counter reports nothing`() =
            runTest {
                every { sensors.listSensors() } returns listOf(sensor(Sensor.TYPE_STEP_COUNTER))
                coEvery { sensors.read(any()) } returns
                    SensorReading(sensor(Sensor.TYPE_STEP_COUNTER), emptyList(), true)

                assertThrows<McpToolException.ActionFailed> { handler.execute() }
            }

        @Test
        fun `a missing permission reaches the client`() =
            runTest {
                every { sensors.listSensors() } returns listOf(sensor(Sensor.TYPE_STEP_COUNTER))
                coEvery { sensors.read(any()) } throws McpToolException.PermissionDenied("ACTIVITY_RECOGNITION")

                assertThrows<McpToolException.PermissionDenied> { handler.execute() }
            }
    }

    private fun parse(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject
}
