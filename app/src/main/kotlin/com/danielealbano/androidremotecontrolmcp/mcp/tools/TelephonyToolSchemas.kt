package com.danielealbano.androidremotecontrolmcp.mcp.tools

import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

internal const val TELEPHONY_DEFAULT_LIMIT = 50
internal const val TELEPHONY_MAX_LIMIT = 200

// The schema pieces the advanced calls tools share

internal fun JsonObjectBuilder.telephonyProperty(
    name: String,
    type: String,
    description: String,
) {
    putJsonObject(name) {
        put("type", type)
        put("description", description)
    }
}

internal fun JsonObjectBuilder.telephonyConfirm(sentence: String) = telephonyProperty("confirm", "boolean", sentence)

internal fun JsonObjectBuilder.telephonyKey() {
    putJsonObject("idempotency_key") {
        put("type", "string")
        put("minLength", 1)
        put("maxLength", CONTACT_KEY_MAX_LENGTH)
        put("description", CONTACT_KEY_SENTENCE)
    }
}

internal fun JsonObjectBuilder.telephonyAccount(description: String) {
    putJsonObject("account_id") {
        put("type", "integer")
        put("minimum", 1)
        put("description", description)
    }
}

internal fun JsonObjectBuilder.telephonyCallTypes(
    name: String,
    description: String,
    array: Boolean,
) {
    putJsonObject(name) {
        if (array) {
            put("type", "array")
            put("minItems", 1)
            putJsonObject("items") { callTypeEnum() }
        } else {
            callTypeEnum()
        }
        put("description", description)
    }
}

internal fun JsonObjectBuilder.telephonyPaging(noun: String) {
    val range = "1 to $TELEPHONY_MAX_LIMIT (default $TELEPHONY_DEFAULT_LIMIT)"
    telephonyProperty("limit", "integer", "$noun per page, $range")
    telephonyProperty("offset", "integer", "$noun to skip, from 0 (default 0)")
}

private fun JsonObjectBuilder.callTypeEnum() {
    put("type", "string")
    putJsonArray("enum") { SEARCHABLE_CALL_TYPES.forEach { add(it) } }
}
