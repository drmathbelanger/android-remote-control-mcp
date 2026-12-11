package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.DeviceSettingsToolArgs.putProperty
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.WallpaperImage
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.WallpaperSetter
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.WallpaperTarget
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import javax.inject.Inject

/** `set_wallpaper`: sets the home and/or lock screen wallpaper from an image file or an HTTP(S) URL. */
class SetWallpaperHandler
    @Inject
    constructor(
        private val wallpaperSetter: WallpaperSetter,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val target = targetOf(arguments)
            val url = DeviceSettingsToolArgs.optionalStringOrNull(arguments, PARAM_URL)
            val locationId = DeviceSettingsToolArgs.optionalStringOrNull(arguments, PARAM_LOCATION_ID)
            val path = DeviceSettingsToolArgs.optionalStringOrNull(arguments, PARAM_PATH)
            val image =
                when {
                    url != null && locationId == null && path == null -> {
                        wallpaperSetter.setFromUrl(url, target)
                    }

                    url == null && locationId != null && path != null -> {
                        wallpaperSetter.setFromFile(locationId, path, target)
                    }

                    else -> {
                        throw McpToolException.InvalidParams(
                            "Give either '$PARAM_URL', or '$PARAM_LOCATION_ID' with '$PARAM_PATH' (not both)",
                        )
                    }
                }
            return McpToolUtils.textResult(confirmation(image, target))
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addTool(
                toolName = TOOL_NAME,
                name = "$toolNamePrefix$TOOL_NAME",
                description =
                    "Sets the wallpaper of the home screen, lock screen or both from an image: a file in a " +
                        "storage location (location_id + path) or an HTTP(S) url, downloaded under the same " +
                        "settings and file size limit as download_from_url.",
                inputSchema =
                    ToolSchema(
                        properties =
                            buildJsonObject {
                                putProperty(PARAM_URL, "string", "HTTP(S) URL of the image")
                                putProperty(PARAM_LOCATION_ID, "string", "Storage location of the image file")
                                putProperty(PARAM_PATH, "string", "Image path in the storage location")
                                putJsonObject(PARAM_TARGET) {
                                    put("type", "string")
                                    putJsonArray("enum") { WallpaperTarget.entries.forEach { add(it.wireName) } }
                                    put("description", "Which wallpaper to replace (default both)")
                                }
                            },
                        required = listOf(),
                    ),
            ) { request -> execute(request.arguments) }
        }

        private fun targetOf(arguments: JsonObject?): WallpaperTarget {
            val name = McpToolUtils.optionalString(arguments, PARAM_TARGET, WallpaperTarget.BOTH.wireName)
            return WallpaperTarget.fromWireName(name) ?: throw McpToolException.InvalidParams(
                "Parameter '$PARAM_TARGET' must be one of ${WallpaperTarget.entries.joinToString { it.wireName }}, " +
                    "got: '$name'",
            )
        }

        private fun confirmation(
            image: WallpaperImage,
            target: WallpaperTarget,
        ): String {
            val screens =
                when (target) {
                    WallpaperTarget.HOME -> "home screen"
                    WallpaperTarget.LOCK -> "lock screen"
                    WallpaperTarget.BOTH -> "home and lock screens"
                }
            return "Wallpaper set on the $screens from a ${image.width}x${image.height} image " +
                "(${image.sizeBytes} bytes)"
        }

        companion object {
            const val TOOL_NAME = "set_wallpaper"
            private const val PARAM_URL = "url"
            private const val PARAM_LOCATION_ID = "location_id"
            private const val PARAM_PATH = "path"
            private const val PARAM_TARGET = "target"
        }
    }
