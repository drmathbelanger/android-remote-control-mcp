package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.RingtoneType
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SettingsNamespace
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** The arguments and schema properties the device settings tools share. */
internal object DeviceSettingsToolArgs {
    const val PARAM_NAMESPACE = "namespace"
    const val PARAM_KEY = "key"
    const val PARAM_TYPE = "type"
    private const val MAX_KEY_CHARS = 255
    private val KEY_PATTERN = Regex("[A-Za-z0-9_][A-Za-z0-9_.:-]*")

    /** The required `namespace`: `system`, `secure` or `global`. */
    fun namespace(arguments: JsonObject?): SettingsNamespace {
        val name = McpToolUtils.requireString(arguments, PARAM_NAMESPACE)
        return SettingsNamespace.fromKey(name) ?: throw McpToolException.InvalidParams(
            "Parameter '$PARAM_NAMESPACE' must be one of ${namespaceNames().joinToString()}, got: '$name'",
        )
    }

    /** The required settings `key`: letters, digits, `_ . : -`, not starting with `-`, `.` or `:`. */
    fun key(arguments: JsonObject?): String {
        val key = McpToolUtils.requireString(arguments, PARAM_KEY)
        if (key.length > MAX_KEY_CHARS || !KEY_PATTERN.matches(key)) {
            throw McpToolException.InvalidParams(
                "Parameter '$PARAM_KEY' must be a settings key such as 'screen_off_timeout' (letters, digits and " +
                    "_ . : - only, at most $MAX_KEY_CHARS characters), got: '$key'",
            )
        }
        return key
    }

    /** The required ringtone `type`: `ringtone`, `notification` or `alarm`. */
    fun ringtoneType(arguments: JsonObject?): RingtoneType {
        val name = McpToolUtils.requireString(arguments, PARAM_TYPE)
        return RingtoneType.fromWireName(name) ?: throw McpToolException.InvalidParams(
            "Parameter '$PARAM_TYPE' must be one of ${RingtoneType.entries.joinToString { it.wireName }}, got: '$name'",
        )
    }

    /** The required boolean [name]. */
    fun requireBoolean(
        arguments: JsonObject?,
        name: String,
    ): Boolean {
        if (arguments?.containsKey(name) != true) {
            throw McpToolException.InvalidParams("Missing required parameter: '$name'")
        }
        return McpToolUtils.optionalBoolean(arguments, name, false)
    }

    /** The optional integer [name], or null when absent. */
    fun optionalIntOrNull(
        arguments: JsonObject?,
        name: String,
    ): Int? = if (arguments?.containsKey(name) == true) McpToolUtils.optionalInt(arguments, name, 0) else null

    /** The optional string [name], or null when absent. */
    fun optionalStringOrNull(
        arguments: JsonObject?,
        name: String,
    ): String? = if (arguments?.containsKey(name) == true) McpToolUtils.optionalString(arguments, name, "") else null

    fun JsonObjectBuilder.putNamespaceProperty() {
        putJsonObject(PARAM_NAMESPACE) {
            put("type", "string")
            putJsonArray("enum") { namespaceNames().forEach { add(it) } }
            put("description", "Settings namespace")
        }
    }

    fun JsonObjectBuilder.putKeyProperty() {
        putJsonObject(PARAM_KEY) {
            put("type", "string")
            put("description", "Settings key, e.g. screen_off_timeout")
        }
    }

    fun JsonObjectBuilder.putRingtoneTypeProperty() {
        putJsonObject(PARAM_TYPE) {
            put("type", "string")
            putJsonArray("enum") { RingtoneType.entries.forEach { add(it.wireName) } }
            put("description", "Which sound: phone ringtone, notification sound or alarm")
        }
    }

    fun JsonObjectBuilder.putProperty(
        name: String,
        type: String,
        description: String,
    ) {
        putJsonObject(name) {
            put("type", type)
            put("description", description)
        }
    }

    private fun namespaceNames(): List<String> = SettingsNamespace.entries.map { it.key }
}
