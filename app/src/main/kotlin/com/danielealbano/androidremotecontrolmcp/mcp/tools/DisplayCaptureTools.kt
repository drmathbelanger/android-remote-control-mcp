package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.graphics.Bitmap
import android.os.SystemClock
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenRecordingRequest
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenRecordingSizing
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenRecordingState
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenRecordingStatus
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenshotFileFormat
import com.danielealbano.androidremotecontrolmcp.services.mcp.DisplayToolDeps
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val PARAM_LOCATION_ID = "location_id"
private const val PARAM_PATH = "path"

/** What a recording tool answers while Android's consent dialog waits. */
internal const val CONSENT_HINT =
    "Android is showing its screen capture consent dialog: it must be approved on the device (the touch tools can " +
        "tap its start button), then call get_screen_recording_state."

/** What `start_screen_recording` adds to its answer when the screen is off at the start. */
internal const val SCREEN_OFF_WARNING =
    "WARNING: the screen is off. Android captures no frame while it is off, and a recording that ends without any " +
        "frame fails (its file is deleted). Turn the screen on with wake_screen, then start again."

/** The screen capture tools, in registration order. */
internal fun displayCaptureHandlers(deps: DisplayToolDeps): List<DisplayToolHandler> =
    listOf(
        SaveScreenshotHandler(deps),
        StartScreenRecordingHandler(deps),
        StopScreenRecordingHandler(deps),
        GetScreenRecordingStateHandler(deps),
    )

/** [status] as the recording tools answer it, with [CONSENT_HINT] while the consent dialog waits. */
internal fun recordingStatusText(status: ScreenRecordingStatus): String {
    val json =
        buildJsonObject {
            put("state", status.state.name.lowercase())
            put(PARAM_LOCATION_ID, status.locationId)
            put(PARAM_PATH, status.path)
            put("width", status.width)
            put("height", status.height)
            if (status.state == ScreenRecordingState.RECORDING) {
                val startedAt = status.startedAtElapsedMs
                put("elapsed_ms", startedAt?.let { (SystemClock.elapsedRealtime() - it).coerceAtLeast(0) })
            }
            put("duration_ms", status.durationMs)
            put("size_bytes", status.sizeBytes)
            put("error", status.error)
        }
    val hint = if (status.state == ScreenRecordingState.AWAITING_CONSENT) "\n$CONSENT_HINT" else ""
    return "$json$hint"
}

/** Adds the location and path of a file the tool writes to a schema's properties. */
private fun JsonObjectBuilder.fileProperties(example: String) {
    stringProperty(PARAM_LOCATION_ID, "Storage location identifier (see list_storage_locations).")
    stringProperty(PARAM_PATH, "Relative file path, e.g. '$example'. An existing file is replaced.")
}

// ─────────────────────────────────────────────────────────────────────────────
// save_screenshot
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `save_screenshot`: writes the current full-resolution screenshot (masked by Privacy Mode when it
 * is on) to a file of a storage location, without returning the image.
 */
class SaveScreenshotHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val locationId = McpToolUtils.requireString(arguments, PARAM_LOCATION_ID)
        val path = McpToolUtils.requireString(arguments, PARAM_PATH)
        val format = parseFormat(McpToolUtils.optionalString(arguments, PARAM_FORMAT, ScreenshotFileFormat.PNG.name))
        val quality = boundedInt(arguments, PARAM_QUALITY, DEFAULT_QUALITY, 1..MAX_QUALITY)
        val capture = deps.capture
        if (!capture.screenCaptureProvider.isScreenCaptureAvailable()) {
            throw McpToolException.PermissionDenied(ACCESSIBILITY_NOT_ENABLED)
        }
        val captured = capture.screenCaptureProvider.captureScreenshotBitmap(null, null)
        val bitmap =
            captured.getOrElse { throw McpToolException.ActionFailed("Screenshot capture failed: ${it.message}", it) }
        var masked: Bitmap? = null
        try {
            val toWrite = capture.privacyMasker.mask(bitmap).also { masked = it }
            val bytes = capture.screenshotWriter.write(locationId, path, toWrite, format, quality)
            return McpToolUtils.textResult("Screenshot saved: $path (${toWrite.width}x${toWrite.height}, $bytes bytes)")
        } finally {
            masked?.takeIf { it !== bitmap }?.recycle()
            bitmap.recycle()
        }
    }

    private fun parseFormat(value: String): ScreenshotFileFormat =
        ScreenshotFileFormat.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
            ?: throw McpToolException.InvalidParams("Parameter '$PARAM_FORMAT' must be 'png' or 'jpeg', got: '$value'")

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Saves the current screenshot at full resolution to a file of a storage location (masked by " +
                "Privacy Mode when on). Does not return the image.",
            ToolSchema(
                properties =
                    buildJsonObject {
                        fileProperties("screenshots/screen.png")
                        stringProperty(PARAM_FORMAT, "Image format. Default: png.", listOf("png", "jpeg"))
                        integerProperty(PARAM_QUALITY, "JPEG quality 1-$MAX_QUALITY. Default: $DEFAULT_QUALITY.")
                    },
                required = listOf(PARAM_LOCATION_ID, PARAM_PATH),
            ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "save_screenshot"
        private const val PARAM_FORMAT = "format"
        private const val PARAM_QUALITY = "quality"
        private const val DEFAULT_QUALITY = 90
        private const val MAX_QUALITY = 100
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// start_screen_recording
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `start_screen_recording`: records the screen (video only, H.264 MP4) to a file of a storage
 * location. Android asks for consent each time unless granted ahead; the tool returns once recording or while the
 * consent dialog waits.
 */
class StartScreenRecordingHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val request =
            ScreenRecordingRequest(
                locationId = McpToolUtils.requireString(arguments, PARAM_LOCATION_ID),
                path = McpToolUtils.requireString(arguments, PARAM_PATH),
                maxDurationSeconds = boundedInt(arguments, PARAM_MAX_DURATION, DEFAULT_DURATION, 1..MAX_DURATION),
                maxDimension = boundedInt(arguments, PARAM_MAX_DIMENSION, DEFAULT_DIMENSION, DIMENSION_RANGE),
            )
        val screenOff = !deps.power.state().interactive
        val status =
            try {
                deps.capture.recording.start(request)
            } catch (e: IllegalStateException) {
                throw McpToolException.ActionFailed("${e.message}; stop it first with stop_screen_recording", e)
            }
        val text = recordingStatusText(status)
        return McpToolUtils.textResult(if (screenOff) "$SCREEN_OFF_WARNING\n$text" else text)
    }

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Starts recording the screen (video, MP4) to a file; the screen must be on. Android shows a consent " +
                "dialog that must be approved. Stop with stop_screen_recording.",
            ToolSchema(
                properties =
                    buildJsonObject {
                        fileProperties("recordings/screen.mp4")
                        integerProperty(
                            PARAM_MAX_DURATION,
                            "Stops by itself after N s (1-$MAX_DURATION). Default: $DEFAULT_DURATION.",
                        )
                        integerProperty(
                            PARAM_MAX_DIMENSION,
                            "Longest video side in px (${DIMENSION_RANGE.first}-${DIMENSION_RANGE.last}). " +
                                "Default: $DEFAULT_DIMENSION.",
                        )
                    },
                required = listOf(PARAM_LOCATION_ID, PARAM_PATH),
            ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "start_screen_recording"
        private const val PARAM_MAX_DURATION = "max_duration_seconds"
        private const val PARAM_MAX_DIMENSION = "max_dimension"
        private const val DEFAULT_DURATION = 300
        private const val MAX_DURATION = 3_600
        private const val DEFAULT_DIMENSION = ScreenRecordingSizing.DEFAULT_MAX_DIMENSION
        private val DIMENSION_RANGE = ScreenRecordingSizing.MIN_MAX_DIMENSION..ScreenRecordingSizing.MAX_MAX_DIMENSION
    }
}

/** The optional integer [name] of [arguments] ([default] when absent), which must be in [range]. */
internal fun boundedInt(
    arguments: JsonObject?,
    name: String,
    default: Int,
    range: IntRange,
): Int {
    val value = McpToolUtils.optionalInt(arguments, name, default)
    if (value !in range) {
        throw McpToolException.InvalidParams("Parameter '$name' must be ${range.first}-${range.last}, got: $value")
    }
    return value
}

// ─────────────────────────────────────────────────────────────────────────────
// stop_screen_recording
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `stop_screen_recording`: stops the recording and returns its file, size and duration. */
class StopScreenRecordingHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    @Suppress("UnusedParameter")
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val status =
            try {
                deps.capture.recording.stop()
            } catch (e: IllegalStateException) {
                throw McpToolException.ActionFailed(e.message ?: "No screen recording is in progress", e)
            }
        return McpToolUtils.textResult(recordingStatusText(status))
    }

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Stops the screen recording (or cancels one waiting for consent); returns the file path, size " +
                "and duration.",
            noParamsSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "stop_screen_recording"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// get_screen_recording_state
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `get_screen_recording_state`: the state of the current or last recording. */
class GetScreenRecordingStateHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    @Suppress("UnusedParameter")
    suspend fun execute(arguments: JsonObject?): CallToolResult =
        McpToolUtils.textResult(recordingStatusText(deps.capture.recording.status()))

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Returns the state of the current or last screen recording (idle, awaiting_consent, recording, " +
                "finished, failed) and its file.",
            noParamsSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "get_screen_recording_state"
    }
}
