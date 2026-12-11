package com.danielealbano.androidremotecontrolmcp.mcp.tools

import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// The JSON schema builders of the storage and media tools

/** The two ways content is passed. */
internal val ENCODINGS = listOf(ENCODING_TEXT, ENCODING_BASE64)

/** Adds the schema property [name] of JSON type [type]. */
internal fun JsonObjectBuilder.schemaProperty(
    name: String,
    type: String,
    description: String,
) {
    putJsonObject(name) {
        put("type", type)
        put("description", description)
    }
}

/** Adds the schema property [name] of JSON type [type] with its [default]. */
internal fun JsonObjectBuilder.schemaProperty(
    name: String,
    type: String,
    description: String,
    default: JsonPrimitive,
) {
    putJsonObject(name) {
        put("type", type)
        put("description", description)
        put("default", default)
    }
}

/** Adds the string schema property [name] that takes one of [values], [default] when absent. */
internal fun JsonObjectBuilder.enumProperty(
    name: String,
    values: List<String>,
    description: String,
    default: String,
) {
    putJsonObject(name) {
        put("type", "string")
        putJsonArray("enum") { values.forEach { add(it) } }
        put("description", description)
        put("default", default)
    }
}
