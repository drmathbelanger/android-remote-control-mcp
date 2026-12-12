package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.media.MediaLibrary
import com.danielealbano.androidremotecontrolmcp.services.mediaroute.MediaRouteController
import com.danielealbano.androidremotecontrolmcp.services.mediaroute.OutputSwitcherOutcome
import com.danielealbano.androidremotecontrolmcp.services.mediaroute.RouteSelectionOutcome
import com.danielealbano.androidremotecontrolmcp.services.printing.PrintKind
import com.danielealbano.androidremotecontrolmcp.services.printing.PrintLauncher
import com.danielealbano.androidremotecontrolmcp.services.printing.PrintRequest
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedFileReader
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

private const val PARAM_MEDIA_ID = "media_id"
private const val PARAM_SCAN_MS = "scan_ms"
private const val PARAM_TIMEOUT_MS = "timeout_ms"
private const val PARAM_ROUTE_ID = "route_id"
private const val DEFAULT_SCAN_MS = 3000
private const val MAX_SCAN_MS = 10_000
private const val DEFAULT_TIMEOUT_MS = 5000
private const val MIN_TIMEOUT_MS = 1000
private const val MAX_TIMEOUT_MS = 15_000
private const val SCREEN_CAST = "cast"
private const val SCREEN_OUTPUT_SWITCHER = "output_switcher"
private const val NOT_PRINTABLE = "Only PDF files and images can be printed"
private const val NO_PRINTING = "This device does not support printing"
private const val CAST_UNAVAILABLE = "This device has no Cast screen: try screen: output_switcher"
private const val SWITCHER_REFUSED =
    "Android refused to show the media output switcher, although the app's activity was in the foreground"
private const val SWITCHER_NOT_STARTED =
    "Android shows the media output switcher only for an app in the foreground, and it did not let the app's " +
        "activity come to the foreground (starting it from the background was blocked): keep the app's " +
        "accessibility service enabled, or use screen: cast"

private fun printFileSchema(): ToolSchema {
    val properties =
        buildJsonObject {
            schemaProperty(
                PARAM_SHARED_PATH,
                "string",
                "Absolute path of a PDF or image in shared storage (All files access)",
            )
            schemaProperty(PARAM_MEDIA_ID, "integer", "Or the id of a gallery image, from search_media")
        }
    return ToolSchema(properties = properties, required = emptyList())
}

private fun scanSchemaProperty(): JsonObject =
    buildJsonObject {
        schemaProperty(
            PARAM_SCAN_MS,
            "integer",
            "How long to scan, ms (max $MAX_SCAN_MS)",
            JsonPrimitive(DEFAULT_SCAN_MS),
        )
    }

private fun castScreenSchema(): ToolSchema =
    ToolSchema(
        properties =
            buildJsonObject {
                enumProperty("screen", listOf(SCREEN_CAST, SCREEN_OUTPUT_SWITCHER), "Which screen", SCREEN_CAST)
            },
        required = emptyList(),
    )

/** Why the output switcher did not open, from what Android did, or null when it opened. */
private fun outputSwitcherFailure(outcome: OutputSwitcherOutcome): String? =
    when (outcome) {
        OutputSwitcherOutcome.SHOWN -> null
        OutputSwitcherOutcome.UNSUPPORTED -> "The media output switcher needs Android 14 or later"
        OutputSwitcherOutcome.REFUSED -> SWITCHER_REFUSED
        OutputSwitcherOutcome.NOT_STARTED -> SWITCHER_NOT_STARTED
    }

private fun noAnswerMessage(routeName: String): String =
    "Android did not confirm moving this app's media to '$routeName': it ignores the request when switching an " +
        "output needs a system permission. Use open_cast_settings to let the user choose."

private fun selectRouteSchema(): ToolSchema {
    val properties =
        buildJsonObject {
            schemaProperty(PARAM_ROUTE_ID, "string", "The route id, from list_media_routes")
            scanSchemaProperty().forEach { (key, value) -> put(key, value) }
            schemaProperty(
                PARAM_TIMEOUT_MS,
                "integer",
                "How long to wait for Android's answer, ms ($MIN_TIMEOUT_MS-$MAX_TIMEOUT_MS)",
                JsonPrimitive(DEFAULT_TIMEOUT_MS),
            )
        }
    return ToolSchema(properties = properties, required = listOf(PARAM_ROUTE_ID))
}

// ─────────────────────────────────────────────────────────────────────────────
// print_file
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `print_file`: opens Android's print screen for a PDF or an image. Android shows that screen
 * every time; nothing prints until someone picks a printer and taps Print there, which the tool cannot see.
 */
class PrintFileHandler(
    private val reader: SharedFileReader,
    private val library: MediaLibrary,
    private val launcher: PrintLauncher,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val path = optionalStringOrNull(arguments, PARAM_SHARED_PATH)
        val mediaId = optionalLongOrNull(arguments, PARAM_MEDIA_ID)
        if ((path == null) == (mediaId == null)) {
            throw McpToolException.InvalidParams("Give exactly one of '$PARAM_SHARED_PATH' or '$PARAM_MEDIA_ID'")
        }
        if (!launcher.isPrintingSupported()) throw McpToolException.ActionFailed(NO_PRINTING)
        val request = if (path != null) requestForPath(path) else requestForMedia(mediaId ?: 0L)
        launcher.launch(request)
        return McpToolUtils.textResult(
            "Android's print screen was opened on the device for '${request.jobName}'. Nothing prints until " +
                "someone picks a printer and taps Print there; this tool cannot see whether it printed.",
        )
    }

    private suspend fun requestForPath(path: String): PrintRequest {
        val stat = reader.stat(path)
        if (!stat.isFile) throw McpToolException.ActionFailed("Not a file: ${stat.entry.path}")
        val kind =
            PrintKind.of(stat.entry.name, stat.entry.mimeType) ?: throw McpToolException.InvalidParams(NOT_PRINTABLE)
        return PrintRequest(File(stat.entry.path).toURI().toString(), stat.entry.name, kind)
    }

    private suspend fun requestForMedia(id: Long): PrintRequest {
        val item =
            library.find(id)
                ?: throw McpToolException.ActionFailed("No media with id $id visible to the app")
        val kind = PrintKind.of(item.displayName, item.mimeType) ?: throw McpToolException.InvalidParams(NOT_PRINTABLE)
        return PrintRequest(item.uri, item.displayName, kind)
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Opens Android's print screen on the device for a PDF or an image (path, or media_id of a gallery " +
                    "image). Android shows it every time and nothing prints until someone picks a printer and taps " +
                    "Print; the tool only opens it.",
            inputSchema = printFileSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "print_file"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// list_media_routes
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `list_media_routes`: the media outputs Android offers this app (speaker, Bluetooth, TVs). */
class ListMediaRoutesHandler(
    private val routes: MediaRouteController,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val scanMs = intInRange(arguments, PARAM_SCAN_MS, DEFAULT_SCAN_MS, 0..MAX_SCAN_MS)
        val found = routes.listRoutes(scanMs.toLong())
        val json =
            buildJsonObject {
                putJsonArray("routes") {
                    found.forEach { route ->
                        addJsonObject {
                            put("id", route.id)
                            put("name", route.name)
                            put("description", route.description)
                            put("type", route.type)
                            putJsonArray("features") { route.features.forEach { add(it) } }
                            put("connection_state", route.connectionState)
                            put("system_route", route.systemRoute)
                            put("selected", route.selected)
                            put("volume", route.volume)
                            put("volume_max", route.volumeMax)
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
                "Lists the media outputs Android offers this app (MediaRouter2, no Google Play Services): the " +
                    "phone's speaker, Bluetooth/wired/USB devices, and TVs or speakers a route provider on the " +
                    "phone publishes. Cast devices appear only if such a provider publishes them.",
            inputSchema = ToolSchema(properties = scanSchemaProperty(), required = emptyList()),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "list_media_routes"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// select_media_route
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `select_media_route`: asks Android to move this app's media to a route. It never moves another
 * app's playback nor mirrors the screen, and Android may ignore it for the phone's own outputs.
 */
class SelectMediaRouteHandler(
    private val routes: MediaRouteController,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val routeId = McpToolUtils.requireString(arguments, PARAM_ROUTE_ID)
        if (routeId.isBlank()) throw McpToolException.InvalidParams("Parameter '$PARAM_ROUTE_ID' must not be empty")
        val scanMs = intInRange(arguments, PARAM_SCAN_MS, DEFAULT_SCAN_MS, 0..MAX_SCAN_MS)
        val timeoutMs = intInRange(arguments, PARAM_TIMEOUT_MS, DEFAULT_TIMEOUT_MS, MIN_TIMEOUT_MS..MAX_TIMEOUT_MS)
        val selection = routes.selectRoute(routeId, scanMs.toLong(), timeoutMs.toLong())
        val name = selection.routeName ?: routeId
        val message =
            when (selection.outcome) {
                RouteSelectionOutcome.TRANSFERRED -> "Android moved this app's media to '$name'."
                RouteSelectionOutcome.FAILED -> "Android refused to move this app's media to '$name'."
                RouteSelectionOutcome.NO_ANSWER -> noAnswerMessage(name)
                RouteSelectionOutcome.NOT_FOUND -> "No route '$routeId' was found: call list_media_routes again."
            }
        if (selection.outcome == RouteSelectionOutcome.NOT_FOUND) throw McpToolException.ActionFailed(message)
        return McpToolUtils.untrustedTextResult(message)
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Asks Android to move this app's media session to a route from list_media_routes. It does not " +
                    "move another app's playback nor mirror the screen, and Android may ignore it for the phone's " +
                    "own outputs (system permission); open_cast_settings lets the user choose instead.",
            inputSchema = selectRouteSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "select_media_route"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// open_cast_settings
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `open_cast_settings`: opens Android's Cast screen, or its output switcher. */
class OpenCastSettingsHandler(
    private val routes: MediaRouteController,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val screen = McpToolUtils.optionalString(arguments, "screen", SCREEN_CAST)
        val failure =
            when (screen) {
                SCREEN_CAST -> if (routes.openCastSettings()) null else CAST_UNAVAILABLE
                SCREEN_OUTPUT_SWITCHER -> outputSwitcherFailure(routes.openOutputSwitcher())
                else -> throw McpToolException.InvalidParams("Parameter 'screen' must be cast or output_switcher")
            }
        if (failure != null) throw McpToolException.ActionFailed(failure)
        return McpToolUtils.textResult(
            "Android's $screen screen is open on the device: the user picks the TV or the output there " +
                "(Android asks every time).",
        )
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Opens Android's Cast screen (screen mirroring to a TV) or, with screen=output_switcher, the media " +
                    "output switcher (Android 14+, shown from a brief invisible screen of the app, as Android shows " +
                    "it only for an app in the foreground), on the device; the user picks the TV or output there.",
            inputSchema = castScreenSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "open_cast_settings"
    }
}
