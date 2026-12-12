package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioPlayer
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioSource
import com.danielealbano.androidremotecontrolmcp.services.audio.PlaybackRequest
import com.danielealbano.androidremotecontrolmcp.services.audio.PlaybackUsage
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import javax.inject.Inject

// ─────────────────────────────────────────────────────────────────────────────
// play_audio
// ─────────────────────────────────────────────────────────────────────────────

/** `play_audio`: plays a sound file or URL, replacing the sound this app plays. */
class PlayAudioHandler
    @Inject
    constructor(
        private val player: AudioPlayer,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val volume = McpToolUtils.optionalFloat(arguments, "volume", 1f)
            AudioArguments.requireInRange(volume, "volume", 0f..1f)
            val request =
                PlaybackRequest(
                    source = source(arguments),
                    loop = McpToolUtils.optionalBoolean(arguments, "loop", false),
                    volume = volume,
                    usage =
                        AudioArguments.optionalChoice(arguments, "usage", USAGES, PlaybackUsage.Companion::fromKey)
                            ?: PlaybackUsage.MEDIA,
                )
            return McpToolUtils.textResult(AudioToolJson.playback(player.play(request)).toString())
        }

        private fun source(arguments: JsonObject?): AudioSource {
            val url = McpToolUtils.optionalString(arguments, "url", "")
            val locationId = McpToolUtils.optionalString(arguments, "location_id", "")
            val path = McpToolUtils.optionalString(arguments, "path", "")
            val file = locationId.isNotEmpty() || path.isNotEmpty()
            val valid = if (file) url.isEmpty() && locationId.isNotEmpty() && path.isNotEmpty() else url.isNotEmpty()
            if (!valid) {
                throw McpToolException.InvalidParams("Give either 'url', or both 'location_id' and 'path'")
            }
            return if (file) AudioSource.StorageFile(locationId, path) else AudioSource.Url(url)
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Plays a sound from an HTTP(S) URL (download settings apply) or a storage location file " +
                    "(file size limit applies), replacing any sound this app plays. Returns once it plays.",
                ToolSchema(
                    properties =
                        buildJsonObject {
                            audioProperty("url", "string", "HTTP(S) URL of the sound or stream")
                            audioProperty("location_id", "string", "Storage location identifier")
                            audioProperty("path", "string", "Relative file path in the location")
                            audioProperty("loop", "boolean", "Repeat until stop_audio. Default: false")
                            audioProperty("volume", "number", "Player volume 0-1, on top of the stream's. Default: 1")
                            audioChoiceProperty("usage", "Sound usage, which picks the stream. Default: media", USAGES)
                        },
                    required = listOf(),
                ),
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "play_audio"
            private val USAGES = PlaybackUsage.entries.map { it.key }
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// stop_audio
// ─────────────────────────────────────────────────────────────────────────────

/** `stop_audio`: stops the sound `play_audio` plays. */
class StopAudioHandler
    @Inject
    constructor(
        private val player: AudioPlayer,
    ) {
        @Suppress("UnusedParameter")
        suspend fun execute(arguments: JsonObject?): CallToolResult =
            McpToolUtils.textResult(if (player.stop()) "Audio stopped" else "No audio was playing")

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Stops the sound play_audio plays; does nothing when none plays.",
                AUDIO_NO_ARGUMENTS_SCHEMA,
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "stop_audio"
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// get_audio_playback_state
// ─────────────────────────────────────────────────────────────────────────────

/** `get_audio_playback_state`: the state of the sound `play_audio` plays. */
class GetAudioPlaybackStateHandler
    @Inject
    constructor(
        private val player: AudioPlayer,
    ) {
        @Suppress("UnusedParameter")
        suspend fun execute(arguments: JsonObject?): CallToolResult =
            McpToolUtils.textResult(AudioToolJson.playback(player.status()).toString())

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Returns the state of the play_audio sound (idle, preparing, playing, completed, stopped, error), " +
                    "its source, position, duration and loop.",
                AUDIO_NO_ARGUMENTS_SCHEMA,
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "get_audio_playback_state"
        }
    }
