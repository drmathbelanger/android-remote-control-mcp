package com.danielealbano.androidremotecontrolmcp.mcp.tools

import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertTrue

// What the storage and media tool tests share

/** Tool arguments from pairs of a name and a string, number or boolean. */
internal fun toolArgs(vararg pairs: Pair<String, Any>): JsonObject =
    buildJsonObject {
        for ((key, value) in pairs) {
            when (value) {
                is String -> put(key, value)
                is Number -> put(key, value)
                is Boolean -> put(key, value)
                else -> error("Unsupported argument type: $value")
            }
        }
    }

/** The first object of the array [key]. */
internal fun JsonObject.firstIn(key: String): JsonObject = getValue(key).jsonArray[0].jsonObject

/** The string value of [key], or null. */
internal fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.content

/** The text of the first content item. */
internal fun CallToolResult.firstText(): String = (content[0] as TextContent).text

/** The JSON after the untrusted content warning, which must come first. */
internal fun CallToolResult.untrustedJson(): JsonObject {
    assertTrue(firstText().startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
    return Json.parseToJsonElement(stripUntrustedWarning(firstText())).jsonObject
}
