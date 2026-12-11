package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.device.SensorRate
import com.danielealbano.androidremotecontrolmcp.services.device.SensorReadRequest
import kotlinx.serialization.json.JsonObject

/** The arguments of `read_sensor`, validated. */
internal object SensorToolParams {
    private const val MAX_SAMPLES = 200L
    private const val MAX_DURATION_MS = 30_000L
    private const val MAX_NAME_CHARS = 200
    const val DEFAULT_DURATION_MS = 2_000L

    val TYPES = 1L..Int.MAX_VALUE
    val SAMPLES = 1L..MAX_SAMPLES
    val DURATION_MS = 1L..MAX_DURATION_MS
    val RATES = SensorRate.entries.associateBy { it.wireName }

    fun read(arguments: JsonObject?): SensorReadRequest =
        SensorReadRequest(
            type = type(arguments),
            name = name(arguments),
            maxSamples = inRange(arguments, "samples", 1L, SAMPLES).toInt(),
            durationMs = inRange(arguments, "duration_ms", DEFAULT_DURATION_MS, DURATION_MS),
            rate = rate(arguments),
        )

    /** The integer [name], [default] when absent, refused outside [range]. */
    fun inRange(
        arguments: JsonObject?,
        name: String,
        default: Long,
        range: LongRange,
    ): Long {
        val value = McpToolUtils.optionalLong(arguments, name, default)
        if (value !in range) {
            throw McpToolException.InvalidParams(
                "Parameter '$name' must be between ${range.first} and ${range.last}, got: $value",
            )
        }
        return value
    }

    private fun type(arguments: JsonObject?): Int {
        val type = McpToolUtils.requireInt(arguments, "type")
        if (type < 1) throw McpToolException.InvalidParams("Parameter 'type' must be a sensor type from list_sensors")
        return type
    }

    private fun name(arguments: JsonObject?): String? {
        if (arguments?.containsKey("name") != true) return null
        val name = McpToolUtils.requireString(arguments, "name")
        if (name.isEmpty() || name.length > MAX_NAME_CHARS) {
            throw McpToolException.InvalidParams("Parameter 'name' must be 1 to $MAX_NAME_CHARS characters")
        }
        return name
    }

    private fun rate(arguments: JsonObject?): SensorRate {
        val value = McpToolUtils.optionalString(arguments, "rate", SensorRate.GAME.wireName)
        return RATES[value]
            ?: throw McpToolException.InvalidParams(
                "Parameter 'rate' must be one of ${RATES.keys.joinToString()}, got: '$value'",
            )
    }
}
