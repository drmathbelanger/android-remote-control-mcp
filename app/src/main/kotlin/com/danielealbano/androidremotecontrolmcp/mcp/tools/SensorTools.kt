package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.hardware.Sensor
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.device.SensorDescription
import com.danielealbano.androidremotecontrolmcp.services.device.SensorRate
import com.danielealbano.androidremotecontrolmcp.services.device.SensorReadRequest
import com.danielealbano.androidremotecontrolmcp.services.device.SensorReader
import com.danielealbano.androidremotecontrolmcp.services.device.SensorReading
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val STEP_TIMEOUT_MS = 5_000L
private const val STEP_TIMEOUT_SECONDS = STEP_TIMEOUT_MS / 1_000

private fun JsonObjectBuilder.putSensor(sensor: SensorDescription) {
    put("type", sensor.type)
    put("string_type", sensor.stringType)
    put("name", sensor.name)
    put("vendor", sensor.vendor)
    put("version", sensor.version)
    put("maximum_range", sensor.maximumRange)
    put("resolution", sensor.resolution)
    put("power_ma", sensor.powerMilliamps)
    put("min_delay_us", sensor.minDelayMicros)
    put("max_delay_us", sensor.maxDelayMicros)
    put("reporting_mode", sensor.reportingMode)
    put("wake_up", sensor.wakeUp)
    put("is_default", sensor.isDefault)
}

private fun readingJson(reading: SensorReading): JsonObject =
    buildJsonObject {
        putJsonObject("sensor") { putSensor(reading.sensor) }
        putJsonArray("samples") {
            reading.samples.forEach { sample ->
                add(
                    buildJsonObject {
                        put("timestamp_ns", sample.timestampNanos)
                        put("accuracy", sample.accuracy)
                        putJsonArray("values") { sample.values.forEach { add(it) } }
                    },
                )
            }
        }
        put("timed_out", reading.timedOut)
    }

/** `list_sensors`: every sensor of the phone. */
class ListSensorsHandler(
    private val sensors: SensorReader,
) {
    fun execute(): CallToolResult {
        val list = sensors.listSensors()
        val json =
            buildJsonObject {
                put("count", list.size)
                putJsonArray("sensors") { list.forEach { add(buildJsonObject { putSensor(it) }) } }
            }
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Lists the phone's sensors: type (the number ${toolNamePrefix}read_sensor takes), string type, " +
                    "name, vendor, range, resolution, power, delays, reporting mode, wake-up, and whether it is the " +
                    "default sensor of its type.",
            inputSchema = DeviceStatusToolSchemas.empty,
        ) { _ -> execute() }
    }

    companion object {
        const val TOOL_NAME = "list_sensors"
    }
}

/** `read_sensor`: the events of one sensor over a short time. */
class ReadSensorHandler(
    private val sensors: SensorReader,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val reading = sensors.read(SensorToolParams.read(arguments))
        return McpToolUtils.untrustedTextResult(readingJson(reading).toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Reads one sensor (type from ${toolNamePrefix}list_sensors; name picks one of several) until " +
                    "'samples' events arrived or 'duration_ms' passed; timed_out says the time ran out. An on-change " +
                    "sensor (light, proximity) reports when its value changes and usually once at start; a one-shot " +
                    "sensor gives at most one event. The listener is removed before the call returns. Step sensors " +
                    "need ACTIVITY_RECOGNITION, heart rate BODY_SENSORS.",
            inputSchema = DeviceStatusToolSchemas.readSensor,
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "read_sensor"
    }
}

/** `get_step_count`: the steps the step counter counted since the phone started. */
class GetStepCountHandler(
    private val sensors: SensorReader,
) {
    suspend fun execute(): CallToolResult {
        if (sensors.listSensors().none { it.type == Sensor.TYPE_STEP_COUNTER }) {
            throw McpToolException.ActionFailed("This phone has no step counter sensor")
        }
        val request = SensorReadRequest(Sensor.TYPE_STEP_COUNTER, null, 1, STEP_TIMEOUT_MS, SensorRate.NORMAL)
        val sample =
            sensors.read(request).samples.firstOrNull()
                ?: throw McpToolException.ActionFailed(
                    "The step counter reported nothing within $STEP_TIMEOUT_SECONDS seconds",
                )
        val json =
            buildJsonObject {
                put("steps_since_boot", sample.values.firstOrNull()?.toLong())
                put("timestamp_ns", sample.timestampNanos)
            }
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Returns the steps the step counter counted since the phone last started (timestamp_ns: " +
                    "nanoseconds since boot). Needs ACTIVITY_RECOGNITION, granted once with adb shell pm grant " +
                    "<app package> android.permission.ACTIVITY_RECOGNITION.",
            inputSchema = DeviceStatusToolSchemas.empty,
        ) { _ -> execute() }
    }

    companion object {
        const val TOOL_NAME = "get_step_count"
    }
}
