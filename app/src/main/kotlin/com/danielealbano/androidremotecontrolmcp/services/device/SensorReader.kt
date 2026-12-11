package com.danielealbano.androidremotecontrolmcp.services.device

/** A sensor as [android.hardware.SensorManager] lists it. */
data class SensorDescription(
    val type: Int,
    val stringType: String?,
    val name: String?,
    val vendor: String?,
    val version: Int,
    val maximumRange: Float,
    val resolution: Float,
    val powerMilliamps: Float,
    val minDelayMicros: Int,
    val maxDelayMicros: Int,
    val reportingMode: String,
    val wakeUp: Boolean,
    val isDefault: Boolean,
)

/**
 * One event of a sensor: its timestamp (nanoseconds since boot), accuracy (null for a trigger event, which has none)
 * and values, copied from the event.
 */
data class SensorSample(
    val timestampNanos: Long,
    val accuracy: Int?,
    val values: List<Float>,
)

/** How often a continuous sensor reports, as [android.hardware.SensorManager] delays. */
enum class SensorRate(
    val wireName: String,
) {
    NORMAL("normal"),
    UI("ui"),
    GAME("game"),
}

/**
 * A read of the sensor of [type] (the default one, or the one named [name]): until [maxSamples] events arrived or
 * [durationMs] passed.
 */
data class SensorReadRequest(
    val type: Int,
    val name: String?,
    val maxSamples: Int,
    val durationMs: Long,
    val rate: SensorRate,
)

/** The samples a read collected; [timedOut] when [SensorReadRequest.durationMs] passed before the last one. */
data class SensorReading(
    val sensor: SensorDescription,
    val samples: List<SensorSample>,
    val timedOut: Boolean,
)

/** Lists and reads the phone's sensors; a listener is registered only for the time of one read. */
interface SensorReader {
    fun listSensors(): List<SensorDescription>

    /**
     * Reads one sensor; the listener is always removed before returning.
     *
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.ActionFailed no such sensor, or Android
     *   refused the listener
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.PermissionDenied the sensor needs a
     *   runtime permission the app does not hold
     */
    suspend fun read(request: SensorReadRequest): SensorReading
}
