package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.audio.AudioRecorder
import com.danielealbano.androidremotecontrolmcp.services.audio.RecordingFormat
import com.danielealbano.androidremotecontrolmcp.services.audio.RecordingRequest
import com.danielealbano.androidremotecontrolmcp.services.audio.RecordingSource
import com.danielealbano.androidremotecontrolmcp.services.audio.RecordingStatus
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject

/** The JSON of [status], with a warning when Android feeds the recording silence. */
private fun recordingResult(status: RecordingStatus): CallToolResult {
    val json =
        buildJsonObject {
            AudioToolJson.recording(status).forEach { (key, value) -> put(key, value) }
            if (status.silenced) {
                put(
                    "warning",
                    "Android is feeding this recording silence: it does not let the app use the microphone now " +
                        "(another app may hold it, or the app is not allowed in the background)",
                )
            }
        }
    return McpToolUtils.textResult(json.toString())
}

// ─────────────────────────────────────────────────────────────────────────────
// start_audio_recording
// ─────────────────────────────────────────────────────────────────────────────

/** `start_audio_recording`: records the microphone into a file of a storage location. */
class StartAudioRecordingHandler
    @Inject
    constructor(
        private val recorder: AudioRecorder,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val maxDuration = McpToolUtils.optionalLong(arguments, "max_duration_seconds", DEFAULT_DURATION_SECONDS)
            AudioArguments.requireInRange(maxDuration, "max_duration_seconds", 1L..MAX_DURATION_SECONDS)
            val request =
                RecordingRequest(
                    locationId = McpToolUtils.requireString(arguments, "location_id"),
                    path = McpToolUtils.requireString(arguments, "path"),
                    format =
                        AudioArguments.optionalChoice(arguments, "format", FORMATS, RecordingFormat.Companion::fromKey)
                            ?: RecordingFormat.M4A,
                    source =
                        AudioArguments.optionalChoice(arguments, "source", SOURCES, RecordingSource.Companion::fromKey)
                            ?: RecordingSource.MIC,
                    maxDurationMs = maxDuration * MS_PER_SECOND,
                )
            return recordingResult(recorder.start(request))
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Starts recording the microphone into a storage location file (write permission needed), " +
                    "in a foreground service. Stops at stop_audio_recording, max_duration_seconds, the file size " +
                    "limit or server stop. One recording at a time.",
                ToolSchema(
                    properties =
                        buildJsonObject {
                            audioProperty("location_id", "string", "Storage location identifier")
                            audioProperty("path", "string", "Relative file path, e.g. 'recordings/memo.m4a'")
                            audioChoiceProperty("format", "m4a (AAC), ogg (Opus) or 3gp (AMR). Default: m4a", FORMATS)
                            audioChoiceProperty("source", "Microphone input. Default: mic", SOURCES)
                            audioProperty(
                                "max_duration_seconds",
                                "integer",
                                "Maximum length (1-$MAX_DURATION_SECONDS). Default: $DEFAULT_DURATION_SECONDS",
                            )
                        },
                    required = listOf("location_id", "path"),
                ),
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "start_audio_recording"
            private const val DEFAULT_DURATION_SECONDS = 300L
            private const val MAX_DURATION_SECONDS = 3_600L
            private const val MS_PER_SECOND = 1_000L
            private val FORMATS = RecordingFormat.entries.map { it.key }
            private val SOURCES = RecordingSource.entries.map { it.key }
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// stop_audio_recording
// ─────────────────────────────────────────────────────────────────────────────

/** `stop_audio_recording`: stops the recording and closes its file. */
class StopAudioRecordingHandler
    @Inject
    constructor(
        private val recorder: AudioRecorder,
    ) {
        @Suppress("UnusedParameter")
        suspend fun execute(arguments: JsonObject?): CallToolResult =
            recorder.stop()?.let { recordingResult(it) } ?: McpToolUtils.textResult("No recording was running")

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Stops the microphone recording, closes its file and returns its final state with the file size.",
                AUDIO_NO_ARGUMENTS_SCHEMA,
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "stop_audio_recording"
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// get_audio_recording_state
// ─────────────────────────────────────────────────────────────────────────────

/** `get_audio_recording_state`: the running recording, else the last one. */
class GetAudioRecordingStateHandler
    @Inject
    constructor(
        private val recorder: AudioRecorder,
    ) {
        @Suppress("UnusedParameter")
        suspend fun execute(arguments: JsonObject?): CallToolResult =
            recorder.status()?.let { recordingResult(it) } ?: McpToolUtils.textResult("""{"state":"idle"}""")

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Returns the running microphone recording (elapsed time, silenced or not), else the last one " +
                    "with why it stopped, else state idle.",
                AUDIO_NO_ARGUMENTS_SCHEMA,
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "get_audio_recording_state"
        }
    }
