package com.danielealbano.androidremotecontrolmcp.mcp.tools

import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private const val PACKAGE_ID_DESCRIPTION = "The application package name (e.g., 'com.example.app')"

/** The input schema of an app administration tool: its properties, built by [properties], and [required]. */
internal fun appAdminSchema(
    required: List<String>,
    properties: JsonObjectBuilder.() -> Unit,
): ToolSchema = ToolSchema(properties = buildJsonObject(properties), required = required)

/** The schema of an app administration tool whose only parameter is `package_id`. */
internal fun appAdminPackageSchema(): ToolSchema =
    appAdminSchema(listOf(APP_ADMIN_PACKAGE_ID)) { appAdminPackageId() }

/** The `package_id` property. */
internal fun JsonObjectBuilder.appAdminPackageId() {
    appAdminProperty(APP_ADMIN_PACKAGE_ID, "string", PACKAGE_ID_DESCRIPTION)
}

/** A property of [type] with its [description]. */
internal fun JsonObjectBuilder.appAdminProperty(
    name: String,
    type: String,
    description: String,
) {
    putJsonObject(name) {
        put("type", type)
        put("description", description)
    }
}

/** A string property taking one of [values]. */
internal fun JsonObjectBuilder.appAdminEnum(
    name: String,
    values: List<String>,
    description: String,
) {
    putJsonObject(name) {
        put("type", "string")
        put("enum", buildJsonArray { values.forEach { add(JsonPrimitive(it)) } })
        put("description", description)
    }
}
