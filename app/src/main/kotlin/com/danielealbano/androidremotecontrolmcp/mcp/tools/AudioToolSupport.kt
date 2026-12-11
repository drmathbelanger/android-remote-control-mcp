package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// What the audio tool handlers share: their registration, schema properties and argument checks

/** Registers the audio tool [name] (un-prefixed) running [execute] on the call's arguments. */
internal fun LoggedToolRegistrar.addAudioTool(
    name: String,
    toolNamePrefix: String,
    description: String,
    schema: ToolSchema,
    execute: suspend (JsonObject?) -> CallToolResult,
) {
    addTool(name, "$toolNamePrefix$name", description, schema) { request -> execute(request.arguments) }
}

/** The schema of an audio tool taking no argument. */
internal val AUDIO_NO_ARGUMENTS_SCHEMA = ToolSchema(properties = buildJsonObject {}, required = listOf())

internal fun JsonObjectBuilder.audioProperty(
    name: String,
    type: String,
    description: String,
) {
    putJsonObject(name) {
        put("type", type)
        put("description", description)
    }
}

internal fun JsonObjectBuilder.audioChoiceProperty(
    name: String,
    description: String,
    choices: List<String>,
) {
    putJsonObject(name) {
        put("type", "string")
        put("description", description)
        putJsonArray("enum") { choices.forEach { add(it) } }
    }
}

internal fun JsonObjectBuilder.audioArrayProperty(
    name: String,
    itemType: String,
    description: String,
) {
    putJsonObject(name) {
        put("type", "array")
        putJsonObject("items") { put("type", itemType) }
        put("description", description)
    }
}

/** The argument checks of the audio tools, on top of [McpToolUtils]. */
internal object AudioArguments {
    /** The required string [name], parsed by [parse] into one of [choices]. */
    fun <T> requireChoice(
        arguments: JsonObject?,
        name: String,
        choices: List<String>,
        parse: (String) -> T?,
    ): T {
        val value = McpToolUtils.requireString(arguments, name)
        return parse(value) ?: throw invalidChoice(name, choices, value)
    }

    /** The optional string [name], parsed by [parse] into one of [choices], or null when absent. */
    fun <T> optionalChoice(
        arguments: JsonObject?,
        name: String,
        choices: List<String>,
        parse: (String) -> T?,
    ): T? =
        if (arguments?.get(name) == null) {
            null
        } else {
            requireChoice(arguments, name, choices, parse)
        }

    /** The optional integer [name], or null when absent. */
    fun optionalLong(
        arguments: JsonObject?,
        name: String,
    ): Long? = if (arguments?.get(name) == null) null else McpToolUtils.requireLong(arguments, name)

    /** Throws InvalidParams unless [value] is in [range]. */
    fun requireInRange(
        value: Long,
        name: String,
        range: LongRange,
    ) {
        if (value !in range) {
            throw McpToolException.InvalidParams(
                "Parameter '$name' must be between ${range.first} and ${range.last}, got: $value",
            )
        }
    }

    /** Throws InvalidParams unless [value] is in [range]. */
    fun requireInRange(
        value: Float,
        name: String,
        range: ClosedFloatingPointRange<Float>,
    ) {
        if (value !in range) {
            throw McpToolException.InvalidParams(
                "Parameter '$name' must be between ${range.start} and ${range.endInclusive}, got: $value",
            )
        }
    }

    private fun invalidChoice(
        name: String,
        choices: List<String>,
        value: String,
    ) = McpToolException.InvalidParams("Parameter '$name' must be one of ${choices.joinToString()}, got: '$value'")
}
