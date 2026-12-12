package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.health.HealthRecordType
import com.danielealbano.androidremotecontrolmcp.services.health.HealthScreen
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

/**
 * `open_health_permissions`: opens the Health Connect screen a third-party app may open, its app permissions screen,
 * else its home screen, for the user to grant the reads, and says which one opened.
 */
internal class OpenHealthPermissionsHandler(
    private val context: AccountsHealthToolContext,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        context.strict(arguments)
        context.requireHealthConnect()
        val screen =
            context.healthCall { context.health.openPermissionScreen() }
                ?: throw McpToolException.ActionFailed(
                    "No Health Connect screen answered: on the phone, open Settings, Security & privacy, Privacy " +
                        "controls, Health Connect, App permissions",
                )
        return McpToolUtils.textResult(openedMessage(screen))
    }

    private fun openedMessage(screen: HealthScreen): String =
        when (screen) {
            HealthScreen.APP_PERMISSIONS -> {
                "Opened Health Connect's app permissions screen (${screen.action}): it shows this app once it holds " +
                    "a health permission, else the list of apps; the user grants the read permissions there"
            }

            HealthScreen.HOME -> {
                "Opened Health Connect's home screen (${screen.action}): the user taps App permissions, then this " +
                    "app, and grants the read permissions there"
            }
        }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Opens Health Connect on the phone, at its app permissions screen when Android allows it, else at its " +
                "home screen, for the user to grant the health read permissions; the result says which screen opened.",
            NO_PARAMETERS,
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "open_health_permissions"
    }
}
