package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.DeviceSettingsToolArgs.putKeyProperty
import com.danielealbano.androidremotecontrolmcp.mcp.tools.DeviceSettingsToolArgs.putNamespaceProperty
import com.danielealbano.androidremotecontrolmcp.mcp.tools.DeviceSettingsToolArgs.putProperty
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SystemSettingsProvider
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject

// ─────────────────────────────────────────────────────────────────────────────
// put_setting
// ─────────────────────────────────────────────────────────────────────────────

/** `put_setting`: writes one Android setting, through the elevated shell when the app lacks the access. */
class PutSettingHandler
    @Inject
    constructor(
        private val systemSettings: SystemSettingsProvider,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val namespace = DeviceSettingsToolArgs.namespace(arguments)
            val key = DeviceSettingsToolArgs.key(arguments)
            val value = McpToolUtils.requireString(arguments, PARAM_VALUE)
            if (value.length > MAX_VALUE_CHARS || value.contains('\u0000')) {
                throw McpToolException.InvalidParams(
                    "Parameter '$PARAM_VALUE' must be at most $MAX_VALUE_CHARS characters, without NUL characters",
                )
            }
            val write = systemSettings.put(namespace, key, value)
            val json =
                buildJsonObject {
                    put("namespace", namespace.key)
                    put("key", key)
                    put("value", value)
                    put("previous_value_known", write.previous != null)
                    write.previous?.let { put("previous_value", it.value) }
                    put("source", write.source.wireName)
                }
            return McpToolUtils.untrustedTextResult(json.toString())
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addTool(
                toolName = TOOL_NAME,
                name = "$toolNamePrefix$TOOL_NAME",
                description =
                    "Writes one Android setting and returns the previous value, to restore it. system needs " +
                        "WRITE_SETTINGS, secure and global WRITE_SECURE_SETTINGS (granted once by adb); without " +
                        "them it goes through the elevated shell. A wrong value can break the device or this app " +
                        "(e.g. secure/enabled_accessibility_services turns off its accessibility service).",
                inputSchema =
                    ToolSchema(
                        properties =
                            buildJsonObject {
                                putNamespaceProperty()
                                putKeyProperty()
                                putProperty(PARAM_VALUE, "string", "The value to store, as text")
                            },
                        required =
                            listOf(
                                DeviceSettingsToolArgs.PARAM_NAMESPACE,
                                DeviceSettingsToolArgs.PARAM_KEY,
                                PARAM_VALUE,
                            ),
                    ),
            ) { request -> execute(request.arguments) }
        }

        companion object {
            const val TOOL_NAME = "put_setting"
            private const val PARAM_VALUE = "value"
            private const val MAX_VALUE_CHARS = 16_384
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// delete_setting
// ─────────────────────────────────────────────────────────────────────────────

/** `delete_setting`: deletes one Android setting through the elevated shell (`settings delete`). */
class DeleteSettingHandler
    @Inject
    constructor(
        private val systemSettings: SystemSettingsProvider,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val namespace = DeviceSettingsToolArgs.namespace(arguments)
            val key = DeviceSettingsToolArgs.key(arguments)
            val deletion = systemSettings.delete(namespace, key)
            val json =
                buildJsonObject {
                    put("namespace", namespace.key)
                    put("key", key)
                    put("deleted", deletion.deletedRows?.let { it > 0 })
                    put("output", deletion.output)
                }
            return McpToolUtils.untrustedTextResult(json.toString())
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addTool(
                toolName = TOOL_NAME,
                name = "$toolNamePrefix$TOOL_NAME",
                description =
                    "Deletes one Android setting through the elevated shell (Shizuku or root). deleted is false " +
                        "when the key did not exist. Deleting a key Android relies on can change device behavior.",
                inputSchema =
                    ToolSchema(
                        properties =
                            buildJsonObject {
                                putNamespaceProperty()
                                putKeyProperty()
                            },
                        required = listOf(DeviceSettingsToolArgs.PARAM_NAMESPACE, DeviceSettingsToolArgs.PARAM_KEY),
                    ),
            ) { request -> execute(request.arguments) }
        }

        companion object {
            const val TOOL_NAME = "delete_setting"
        }
    }
