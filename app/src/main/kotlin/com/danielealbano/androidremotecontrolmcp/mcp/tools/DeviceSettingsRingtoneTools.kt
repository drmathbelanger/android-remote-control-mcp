package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.DeviceSettingsToolArgs.putProperty
import com.danielealbano.androidremotecontrolmcp.mcp.tools.DeviceSettingsToolArgs.putRingtoneTypeProperty
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.RingtoneInfo
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.RingtoneSettings
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.RingtoneType
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import javax.inject.Inject

/** The answer of the default ringtone tools: the [type], the [sound] (null for silent). */
private fun defaultSoundResult(
    type: RingtoneType,
    sound: RingtoneInfo?,
): CallToolResult {
    val json =
        buildJsonObject {
            put("type", type.wireName)
            put("silent", sound == null)
            put("uri", sound?.uri)
            put("title", sound?.title)
        }
    return McpToolUtils.untrustedTextResult(json.toString())
}

// ─────────────────────────────────────────────────────────────────────────────
// list_ringtones
// ─────────────────────────────────────────────────────────────────────────────

/** `list_ringtones`: the sounds Android offers for one type, with a title filter. */
class ListRingtonesHandler
    @Inject
    constructor(
        private val ringtoneSettings: RingtoneSettings,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val type = DeviceSettingsToolArgs.ringtoneType(arguments)
            val query = McpToolUtils.optionalString(arguments, PARAM_NAME_QUERY, "")
            val sounds = ringtoneSettings.list(type).filter { it.title.orEmpty().contains(query, ignoreCase = true) }
            val json =
                buildJsonObject {
                    put("type", type.wireName)
                    put("count", sounds.size)
                    putJsonArray("ringtones") {
                        sounds.forEach { sound ->
                            addJsonObject {
                                put("title", sound.title)
                                put("uri", sound.uri)
                            }
                        }
                    }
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
                    "Lists the sounds Android offers as ringtone, notification sound or alarm (title and uri for " +
                        "set_default_ringtone). Sounds on shared storage need the music and audio permission.",
                inputSchema =
                    ToolSchema(
                        properties =
                            buildJsonObject {
                                putRingtoneTypeProperty()
                                putProperty(PARAM_NAME_QUERY, "string", "Only titles containing this text (any case)")
                            },
                        required = listOf(DeviceSettingsToolArgs.PARAM_TYPE),
                    ),
            ) { request -> execute(request.arguments) }
        }

        companion object {
            const val TOOL_NAME = "list_ringtones"
            private const val PARAM_NAME_QUERY = "name_query"
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// get_default_ringtone
// ─────────────────────────────────────────────────────────────────────────────

/** `get_default_ringtone`: the default sound of one type. */
class GetDefaultRingtoneHandler
    @Inject
    constructor(
        private val ringtoneSettings: RingtoneSettings,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val type = DeviceSettingsToolArgs.ringtoneType(arguments)
            return defaultSoundResult(type, ringtoneSettings.getDefault(type))
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addTool(
                toolName = TOOL_NAME,
                name = "$toolNamePrefix$TOOL_NAME",
                description =
                    "Returns the default ringtone, notification sound or alarm (uri and title; silent if none).",
                inputSchema =
                    ToolSchema(
                        properties = buildJsonObject { putRingtoneTypeProperty() },
                        required = listOf(DeviceSettingsToolArgs.PARAM_TYPE),
                    ),
            ) { request -> execute(request.arguments) }
        }

        companion object {
            const val TOOL_NAME = "get_default_ringtone"
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// set_default_ringtone
// ─────────────────────────────────────────────────────────────────────────────

/** `set_default_ringtone`: sets the default sound of one type, or silence. */
class SetDefaultRingtoneHandler
    @Inject
    constructor(
        private val ringtoneSettings: RingtoneSettings,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val type = DeviceSettingsToolArgs.ringtoneType(arguments)
            val uri = McpToolUtils.requireString(arguments, PARAM_URI)
            val requested =
                when {
                    uri == SILENT -> {
                        null
                    }

                    uri.length <= MAX_URI_CHARS && CONTENT_URI.matches(uri) -> {
                        uri
                    }

                    else -> {
                        throw McpToolException.InvalidParams(
                            "Parameter '$PARAM_URI' must be a content:// URI from list_ringtones, or '$SILENT', " +
                                "got: '$uri'",
                        )
                    }
                }
            return defaultSoundResult(type, ringtoneSettings.setDefault(type, requested))
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addTool(
                toolName = TOOL_NAME,
                name = "$toolNamePrefix$TOOL_NAME",
                description =
                    "Sets the default ringtone, notification sound or alarm to a uri from list_ringtones, or to " +
                        "'$SILENT'. Needs WRITE_SETTINGS (granted once: adb shell appops set <app> WRITE_SETTINGS " +
                        "allow).",
                inputSchema =
                    ToolSchema(
                        properties =
                            buildJsonObject {
                                putRingtoneTypeProperty()
                                putProperty(PARAM_URI, "string", "content:// URI of the sound, or '$SILENT'")
                            },
                        required = listOf(DeviceSettingsToolArgs.PARAM_TYPE, PARAM_URI),
                    ),
            ) { request -> execute(request.arguments) }
        }

        companion object {
            const val TOOL_NAME = "set_default_ringtone"
            private const val PARAM_URI = "uri"
            private const val SILENT = "silent"
            private const val MAX_URI_CHARS = 2048
            private val CONTENT_URI = Regex("content://\\S+")
        }
    }
