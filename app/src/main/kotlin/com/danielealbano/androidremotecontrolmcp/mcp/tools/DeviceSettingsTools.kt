package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.DeviceSettingsToolArgs.putKeyProperty
import com.danielealbano.androidremotecontrolmcp.mcp.tools.DeviceSettingsToolArgs.putNamespaceProperty
import com.danielealbano.androidremotecontrolmcp.mcp.tools.DeviceSettingsToolArgs.putProperty
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SettingEntry
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SettingSource
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SystemSettingsProvider
import com.danielealbano.androidremotecontrolmcp.services.mcp.DeviceSettingsToolDeps
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import javax.inject.Inject

// ─────────────────────────────────────────────────────────────────────────────
// get_setting
// ─────────────────────────────────────────────────────────────────────────────

/** `get_setting`: reads one Android setting (`system`, `secure` or `global`). */
class GetSettingHandler
    @Inject
    constructor(
        private val systemSettings: SystemSettingsProvider,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val namespace = DeviceSettingsToolArgs.namespace(arguments)
            val key = DeviceSettingsToolArgs.key(arguments)
            val read = systemSettings.get(namespace, key)
            val json =
                buildJsonObject {
                    put("namespace", namespace.key)
                    put("key", key)
                    put("value", read.value)
                    put("source", read.source.wireName)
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
                    "Reads one Android setting (namespace system, secure or global). value is null when unset. " +
                        "A key Android hides from apps is read through the elevated shell (Shizuku or root).",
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
            const val TOOL_NAME = "get_setting"
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// list_settings
// ─────────────────────────────────────────────────────────────────────────────

/** `list_settings`: lists the keys and values of one settings namespace, with a key filter and pages. */
class ListSettingsHandler
    @Inject
    constructor(
        private val systemSettings: SystemSettingsProvider,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val namespace = DeviceSettingsToolArgs.namespace(arguments)
            val filter = McpToolUtils.optionalString(arguments, PARAM_FILTER, "")
            val offset = McpToolUtils.optionalInt(arguments, PARAM_OFFSET, 0)
            val limit = McpToolUtils.optionalInt(arguments, PARAM_LIMIT, DEFAULT_LIMIT)
            val elevated = McpToolUtils.optionalBoolean(arguments, PARAM_ELEVATED, false)
            if (offset < 0) throw McpToolException.InvalidParams("Parameter '$PARAM_OFFSET' must be >= 0, got: $offset")
            McpToolUtils.validatePositiveRange(limit.toLong(), PARAM_LIMIT, MAX_LIMIT.toLong())
            val listing = systemSettings.list(namespace, elevated)
            val matching = listing.entries.filter { it.key.contains(filter, ignoreCase = true) }
            val page = matching.drop(offset).take(limit)
            val json =
                buildJsonObject {
                    put("namespace", namespace.key)
                    put("source", listing.source.wireName)
                    put("complete", listing.complete)
                    if (!listing.complete) put("note", incompleteNote(listing.source))
                    put("total", matching.size)
                    put("offset", offset)
                    put("has_more", offset + page.size < matching.size)
                    putJsonArray("settings") { page.forEach { addJsonObject { putEntry(it) } } }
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
                    "Lists the settings of one namespace, sorted by key, with a key filter and pages. Values over " +
                        "$MAX_VALUE_CHARS characters are cut (get_setting reads them whole). Read from the settings " +
                        "provider, which hides some keys from apps (complete false), or through the elevated shell " +
                        "when elevated is true or the provider refuses.",
                inputSchema =
                    ToolSchema(
                        properties =
                            buildJsonObject {
                                putNamespaceProperty()
                                putProperty(PARAM_FILTER, "string", "Only keys containing this text (any case)")
                                putProperty(PARAM_OFFSET, "integer", "Matching keys to skip (default 0)")
                                putProperty(
                                    PARAM_LIMIT,
                                    "integer",
                                    "Keys to return, 1-$MAX_LIMIT (default $DEFAULT_LIMIT)",
                                )
                                putProperty(
                                    PARAM_ELEVATED,
                                    "boolean",
                                    "Read through the elevated shell (settings list), which shows every key " +
                                        "(default false)",
                                )
                            },
                        required = listOf(DeviceSettingsToolArgs.PARAM_NAMESPACE),
                    ),
            ) { request -> execute(request.arguments) }
        }

        private fun incompleteNote(source: SettingSource): String =
            when (source) {
                SettingSource.API -> "Android hides some keys from apps; use elevated: true to list every key"
                SettingSource.ELEVATED_SHELL -> "The elevated output was cut at the Shell output limit; use filter"
            }

        private fun JsonObjectBuilder.putEntry(entry: SettingEntry) {
            put("key", entry.key)
            val value = entry.value
            if (value != null && value.length > MAX_VALUE_CHARS) {
                put("value", value.take(MAX_VALUE_CHARS))
                put("value_truncated", true)
            } else {
                put("value", value)
            }
        }

        companion object {
            const val TOOL_NAME = "list_settings"
            private const val PARAM_FILTER = "filter"
            private const val PARAM_OFFSET = "offset"
            private const val PARAM_LIMIT = "limit"
            private const val PARAM_ELEVATED = "elevated"
            private const val DEFAULT_LIMIT = 100
            private const val MAX_LIMIT = 500
            private const val MAX_VALUE_CHARS = 300
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// Registration function
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Registers the device settings tools (Android settings, flashlight, wallpaper, ringtones) that [perms] leaves
 * enabled.
 */
fun registerDeviceSettingsTools(
    registrar: LoggedToolRegistrar,
    deps: DeviceSettingsToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    val settings = deps.systemSettings
    val ringtones = deps.ringtoneSettings
    val tools: List<Pair<String, () -> Unit>> =
        listOf(
            GetSettingHandler.TOOL_NAME to { GetSettingHandler(settings).register(registrar, toolNamePrefix) },
            ListSettingsHandler.TOOL_NAME to { ListSettingsHandler(settings).register(registrar, toolNamePrefix) },
            PutSettingHandler.TOOL_NAME to { PutSettingHandler(settings).register(registrar, toolNamePrefix) },
            DeleteSettingHandler.TOOL_NAME to { DeleteSettingHandler(settings).register(registrar, toolNamePrefix) },
            SetFlashlightHandler.TOOL_NAME to {
                SetFlashlightHandler(deps.torchController).register(registrar, toolNamePrefix)
            },
            GetFlashlightStateHandler.TOOL_NAME to {
                GetFlashlightStateHandler(deps.torchController).register(registrar, toolNamePrefix)
            },
            SetWallpaperHandler.TOOL_NAME to {
                SetWallpaperHandler(deps.wallpaperSetter).register(registrar, toolNamePrefix)
            },
            ListRingtonesHandler.TOOL_NAME to { ListRingtonesHandler(ringtones).register(registrar, toolNamePrefix) },
            GetDefaultRingtoneHandler.TOOL_NAME to {
                GetDefaultRingtoneHandler(ringtones).register(registrar, toolNamePrefix)
            },
            SetDefaultRingtoneHandler.TOOL_NAME to {
                SetDefaultRingtoneHandler(ringtones).register(registrar, toolNamePrefix)
            },
        )
    tools.filter { (name, _) -> perms.isToolEnabled(name) }.forEach { (_, register) -> register() }
}
