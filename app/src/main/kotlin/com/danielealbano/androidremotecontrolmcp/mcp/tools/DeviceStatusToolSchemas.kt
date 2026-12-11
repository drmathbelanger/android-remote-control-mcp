package com.danielealbano.androidremotecontrolmcp.mcp.tools

import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** The sentence of the `confirm` argument of the power tools. */
internal const val POWER_CONFIRM_SENTENCE = "Must be true, set ONLY after the user explicitly asked for this"

private fun JsonObjectBuilder.property(
    name: String,
    type: String,
    description: String,
) {
    putJsonObject(name) {
        put("type", type)
        put("description", description)
    }
}

private fun JsonObjectBuilder.integer(
    name: String,
    range: LongRange,
    description: String,
) {
    putJsonObject(name) {
        put("type", "integer")
        put("minimum", range.first)
        put("maximum", range.last)
        put("description", description)
    }
}

private fun JsonObjectBuilder.keyword(
    name: String,
    values: Collection<String>,
    description: String,
) {
    putJsonObject(name) {
        put("type", "string")
        putJsonArray("enum") { values.forEach { add(it) } }
        put("description", description)
    }
}

/** The input schemas of the device status and diagnostics tools. */
internal object DeviceStatusToolSchemas {
    val empty = ToolSchema(properties = buildJsonObject { }, required = emptyList())

    val thermal =
        ToolSchema(
            properties =
                buildJsonObject {
                    property(
                        "include_zones",
                        "boolean",
                        "Also return the temperature of every thermal zone (elevated dumpsys thermalservice; " +
                            "default false)",
                    )
                },
            required = emptyList(),
        )

    val readSensor =
        ToolSchema(
            properties =
                buildJsonObject {
                    property("type", "integer", "The sensor type, as list_sensors gives it (1 = accelerometer)")
                    property("name", "string", "The exact name of one of several sensors of this type")
                    integer("samples", SensorToolParams.SAMPLES, "Events to collect (default 1)")
                    integer(
                        "duration_ms",
                        SensorToolParams.DURATION_MS,
                        "Longest time to listen, in milliseconds (default ${SensorToolParams.DEFAULT_DURATION_MS})",
                    )
                    keyword("rate", SensorToolParams.RATES.keys, "How often a continuous sensor reports (default game)")
                },
            required = listOf("type"),
        )

    val readLogcat =
        ToolSchema(
            properties =
                buildJsonObject {
                    keyword("priority", LogcatParams.PRIORITIES.keys, "Lowest priority shown (default info)")
                    property("tag", "string", "Only this log tag (letters, digits, _ . - \$ /)")
                    property("package_name", "string", "Only the logs of this installed app")
                    property("since", "string", "Only lines from this ISO-8601 date-time with offset")
                    integer("lines", LogcatParams.LINES, "Newest lines (default ${LogcatParams.DEFAULT_LINES})")
                    keyword("buffer", LogcatParams.BUFFERS.keys, "Log buffer (default: main, system and crash)")
                    property(
                        "elevated",
                        "boolean",
                        "true: every app's logs through Shizuku or root; false: as the app with READ_LOGS; " +
                            "default: READ_LOGS when granted, else elevated",
                    )
                },
            required = emptyList(),
        )

    val dumpsys =
        ToolSchema(
            properties =
                buildJsonObject {
                    property("service", "string", "The service, as list_dumpsys_services lists it (e.g. battery)")
                    putJsonObject("args") {
                        put("type", "array")
                        put("maxItems", DumpsysParams.MAX_ARGS)
                        putJsonObject("items") { put("type", "string") }
                        put("description", "Arguments passed to the service (letters, digits and _ . , : = @ / + % -)")
                    }
                    integer("offset", DumpsysParams.OFFSET, "Bytes of output to skip: next_offset of a previous call")
                },
            required = listOf("service"),
        )

    val power =
        ToolSchema(
            properties = buildJsonObject { property("confirm", "boolean", POWER_CONFIRM_SENTENCE) },
            required = listOf("confirm"),
        )
}
