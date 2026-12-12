package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.health.HealthRecordType
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** A tool without parameters. */
private val NO_PARAMETERS = ToolSchema(properties = buildJsonObject { }, required = emptyList())

/** `get_health_connect_status`: whether Health Connect can be used, and which read permissions this app holds. */
internal class GetHealthConnectStatusHandler(
    private val context: AccountsHealthToolContext,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        context.strict(arguments)
        return McpToolUtils.textResult(status().toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Whether Health Connect is usable (Android 14+) and which of its read permissions this app holds, " +
                "including background reads and reads older than 30 days.",
            NO_PARAMETERS,
        ) { request -> execute(request.arguments) }
    }

    private fun status(): JsonObject {
        val health = context.health
        val available = health.isAvailable()
        return buildJsonObject {
            put("available", available)
            put("sdk_int", health.sdkInt)
            put("package_name", health.packageName)
            if (!available) {
                put("reason", context.notAvailableMessage())
                return@buildJsonObject
            }
            val granted = HealthRecordType.entries.filter { health.isGranted(it.permission) }
            put("granted_count", granted.size)
            putJsonArray("read_permissions") {
                HealthRecordType.entries.forEach { type ->
                    addJsonObject {
                        put("type", type.key)
                        put("permission", type.permission)
                        put("granted", type in granted)
                    }
                }
            }
            put("background_read_granted", health.isGranted(HealthRecordType.BACKGROUND_PERMISSION))
            put("history_read_granted", health.isGranted(HealthRecordType.HISTORY_PERMISSION))
        }
    }

    companion object {
        const val TOOL_NAME = "get_health_connect_status"
    }
}

/** `list_health_record_types`: the types the health tools read, with their fields, metrics and permissions. */
internal class ListHealthRecordTypesHandler(
    private val context: AccountsHealthToolContext,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        context.strict(arguments)
        return McpToolUtils.textResult(AccountsHealthJson.types(context.health).toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Lists the Health Connect record types readable here: type, read permission and whether it is granted, " +
                "record fields, and the metrics ${toolNamePrefix}${AggregateHealthDataHandler.TOOL_NAME} computes.",
            NO_PARAMETERS,
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "list_health_record_types"
    }
}

/** `open_health_permissions`: opens Health Connect's permission screen of this app, for the user to grant reads. */
internal class OpenHealthPermissionsHandler(
    private val context: AccountsHealthToolContext,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        context.strict(arguments)
        context.requireHealthConnect()
        if (!context.health.openPermissionScreen()) {
            throw McpToolException.ActionFailed(
                "No screen answered Health Connect's permission intent: open Settings, Security & privacy, Privacy " +
                    "controls, Health Connect, App permissions",
            )
        }
        return McpToolUtils.textResult(
            "Opened Health Connect's permission screen for this app: the user grants the read permissions there",
        )
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Opens Health Connect's permission screen of this app on the phone, where the user grants or revokes " +
                "its health read permissions.",
            NO_PARAMETERS,
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "open_health_permissions"
    }
}
