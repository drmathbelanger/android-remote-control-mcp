package com.danielealbano.androidremotecontrolmcp.services.device

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.TriggerEventListener
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("SensorReaderImpl")
class SensorReaderImplTest {
    private val context = mockk<Context>()
    private val manager = mockk<SensorManager>(relaxed = true)
    private val reader = SensorReaderImpl(context)

    private fun sensor(
        type: Int,
        name: String,
        reportingMode: Int = Sensor.REPORTING_MODE_CONTINUOUS,
    ): Sensor =
        mockk<Sensor>(relaxed = true).also {
            every { it.type } returns type
            every { it.name } returns name
            every { it.reportingMode } returns reportingMode
            every { it.isWakeUpSensor } returns false
        }

    private fun request(
        type: Int,
        name: String? = null,
    ) = SensorReadRequest(type, name, maxSamples = 1, durationMs = 1_000L, rate = SensorRate.GAME)

    @BeforeEach
    fun setUp() {
        every { context.getSystemService(SensorManager::class.java) } returns manager
        every { context.packageName } returns "com.example.app"
        every { context.checkSelfPermission(any()) } returns PackageManager.PERMISSION_GRANTED
    }

    @Test
    fun `lists the sensors and marks the default one`() {
        val default = sensor(Sensor.TYPE_LIGHT, "Light A")
        val other = sensor(Sensor.TYPE_LIGHT, "Light B")
        every { manager.getSensorList(Sensor.TYPE_ALL) } returns listOf(default, other)
        every { manager.getDefaultSensor(Sensor.TYPE_LIGHT, false) } returns default

        val sensors = reader.listSensors()

        assertEquals(listOf("Light A", "Light B"), sensors.map { it.name })
        assertEquals(listOf(true, false), sensors.map { it.isDefault })
        assertEquals("continuous", sensors.first().reportingMode)
    }

    @Test
    fun `reads the default sensor and always removes its listener`() =
        runTest {
            val light = sensor(Sensor.TYPE_LIGHT, "Light")
            every { manager.getSensorList(Sensor.TYPE_LIGHT) } returns listOf(light)
            every { manager.getDefaultSensor(Sensor.TYPE_LIGHT) } returns light
            every { manager.registerListener(any<SensorEventListener>(), light, any<Int>()) } returns true

            val reading = reader.read(request(Sensor.TYPE_LIGHT))

            assertTrue(reading.timedOut)
            assertTrue(reading.samples.isEmpty())
            verify { manager.registerListener(any<SensorEventListener>(), light, SensorManager.SENSOR_DELAY_GAME) }
            verify(exactly = 1) { manager.unregisterListener(any<SensorEventListener>()) }
        }

    @Test
    fun `reads the sensor named in the request`() =
        runTest {
            val first = sensor(Sensor.TYPE_ACCELEROMETER, "Accel A")
            val second = sensor(Sensor.TYPE_ACCELEROMETER, "Accel B")
            every { manager.getSensorList(Sensor.TYPE_ACCELEROMETER) } returns listOf(first, second)
            every { manager.registerListener(any<SensorEventListener>(), any<Sensor>(), any<Int>()) } returns true

            val reading = reader.read(request(Sensor.TYPE_ACCELEROMETER, name = "Accel B"))

            assertEquals("Accel B", reading.sensor.name)
            verify { manager.registerListener(any<SensorEventListener>(), second, any<Int>()) }
        }

    @Test
    fun `an unknown sensor is an error`() =
        runTest {
            every { manager.getSensorList(Sensor.TYPE_PRESSURE) } returns emptyList()
            every { manager.getDefaultSensor(Sensor.TYPE_PRESSURE) } returns null

            assertThrows<McpToolException.ActionFailed> { reader.read(request(Sensor.TYPE_PRESSURE)) }
        }

    @Test
    fun `a step sensor needs ACTIVITY_RECOGNITION`() =
        runTest {
            val steps = sensor(Sensor.TYPE_STEP_COUNTER, "Steps", Sensor.REPORTING_MODE_ON_CHANGE)
            every { manager.getSensorList(Sensor.TYPE_STEP_COUNTER) } returns listOf(steps)
            every { manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) } returns steps
            every { context.checkSelfPermission(any()) } returns PackageManager.PERMISSION_DENIED

            val error =
                assertThrows<McpToolException.PermissionDenied> { reader.read(request(Sensor.TYPE_STEP_COUNTER)) }

            assertTrue(error.message!!.contains("android.permission.ACTIVITY_RECOGNITION"))
            verify(exactly = 0) { manager.registerListener(any<SensorEventListener>(), any<Sensor>(), any<Int>()) }
        }

    @Test
    fun `a refused listener is an error`() =
        runTest {
            val light = sensor(Sensor.TYPE_LIGHT, "Light")
            every { manager.getSensorList(Sensor.TYPE_LIGHT) } returns listOf(light)
            every { manager.getDefaultSensor(Sensor.TYPE_LIGHT) } returns light
            every { manager.registerListener(any<SensorEventListener>(), light, any<Int>()) } returns false

            assertThrows<McpToolException.ActionFailed> { reader.read(request(Sensor.TYPE_LIGHT)) }
        }

    @Test
    fun `a one-shot sensor is read with a trigger listener, cancelled at the end`() =
        runTest {
            val motion = sensor(Sensor.TYPE_SIGNIFICANT_MOTION, "Motion", Sensor.REPORTING_MODE_ONE_SHOT)
            every { manager.getSensorList(Sensor.TYPE_SIGNIFICANT_MOTION) } returns listOf(motion)
            every { manager.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION) } returns motion
            every { manager.requestTriggerSensor(any(), motion) } returns true

            val reading = reader.read(request(Sensor.TYPE_SIGNIFICANT_MOTION))

            assertTrue(reading.timedOut)
            verify(exactly = 1) { manager.cancelTriggerSensor(any<TriggerEventListener>(), motion) }
            verify(exactly = 0) { manager.registerListener(any<SensorEventListener>(), any<Sensor>(), any<Int>()) }
        }
}
