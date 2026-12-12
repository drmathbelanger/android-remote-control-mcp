package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.Base64

// The argument readers the storage and media tools share

/** The parameter of the path tools. */
internal const val PARAM_SHARED_PATH = "path"

/** What the `path` parameter of every path tool means. */
internal const val PATH_DESCRIPTION = "Absolute path in shared storage, e.g. /storage/emulated/0/Download/report.pdf"

/** The parameter that says how content is passed. */
internal const val PARAM_ENCODING = "encoding"

/** The `encoding` of content passed as UTF-8 text. */
internal const val ENCODING_TEXT = "text"

/** The `encoding` of content passed as Base64. */
internal const val ENCODING_BASE64 = "base64"

/** The optional string parameter [name], or null when it is absent. */
internal fun optionalStringOrNull(
    arguments: JsonObject?,
    name: String,
): String? = if (arguments?.containsKey(name) == true) McpToolUtils.requireString(arguments, name) else null

/** The optional integer parameter [name], or null when it is absent. */
internal fun optionalLongOrNull(
    arguments: JsonObject?,
    name: String,
): Long? = if (arguments?.containsKey(name) == true) McpToolUtils.requireLong(arguments, name) else null

/** The optional number parameter [name] as a [Double], or null when it is absent. */
internal fun optionalDoubleOrNull(
    arguments: JsonObject?,
    name: String,
): Double? {
    val element = arguments?.get(name) ?: return null
    val value =
        (element as? JsonPrimitive)
            ?.takeUnless { it.isString }
            ?.content
            ?.toDoubleOrNull()
            ?.takeIf { it.isFinite() }
    return value ?: throw McpToolException.InvalidParams("Parameter '$name' must be a finite number")
}

/** The optional integer parameter [name], [default] when absent, refused outside [range]. */
internal fun intInRange(
    arguments: JsonObject?,
    name: String,
    default: Int,
    range: IntRange,
): Int {
    val value = McpToolUtils.optionalInt(arguments, name, default)
    if (value !in range) {
        throw McpToolException.InvalidParams(
            "Parameter '$name' must be between ${range.first} and ${range.last}, got: $value",
        )
    }
    return value
}

/** The required array of positive integer ids [name], 1 to [max] of them, duplicates removed. */
internal fun requirePositiveIds(
    arguments: JsonObject?,
    name: String,
    max: Int,
): List<Long> {
    val array = arguments?.get(name) as? JsonArray
    val ids = array.orEmpty().map { (it as? JsonPrimitive)?.takeUnless { p -> p.isString }?.content?.toLongOrNull() }
    val error =
        when {
            array == null -> "Parameter '$name' must be an array of ids"
            array.isEmpty() || array.size > max -> "Parameter '$name' must hold 1 to $max ids"
            ids.any { it == null || it <= 0L } -> "Each id in '$name' must be a positive integer"
            else -> null
        }
    if (error != null) throw McpToolException.InvalidParams(error)
    return ids.filterNotNull().distinct()
}

/** The `encoding` parameter: `text` (the default) or `base64`. */
internal fun requireEncoding(arguments: JsonObject?): String {
    val encoding = McpToolUtils.optionalString(arguments, PARAM_ENCODING, ENCODING_TEXT)
    if (encoding != ENCODING_TEXT && encoding != ENCODING_BASE64) {
        throw McpToolException.InvalidParams("Parameter 'encoding' must be 'text' or 'base64', got: '$encoding'")
    }
    return encoding
}

/** The `content` parameter as bytes, decoded as its `encoding` says. */
internal fun contentBytes(arguments: JsonObject?): ByteArray {
    val content = McpToolUtils.requireString(arguments, "content")
    val base64 = requireEncoding(arguments) == ENCODING_BASE64
    return if (base64) decodeBase64(content) else content.toByteArray(Charsets.UTF_8)
}

private fun decodeBase64(content: String): ByteArray =
    try {
        Base64.getDecoder().decode(content.filterNot { it.isWhitespace() })
    } catch (e: IllegalArgumentException) {
        throw McpToolException.InvalidParams("Parameter 'content' is not valid Base64: ${e.message}", e)
    }
