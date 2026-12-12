package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyToolGate
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioController
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioStream
import com.danielealbano.androidremotecontrolmcp.services.audio.DndMode
import com.danielealbano.androidremotecontrolmcp.services.audio.RingerMode
import com.danielealbano.androidremotecontrolmcp.services.audio.StreamVolume
import com.danielealbano.androidremotecontrolmcp.services.audio.VolumeDirection
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import javax.inject.Inject

private val STREAMS = AudioStream.entries.map { it.key }
private const val STREAM_DESCRIPTION =
    "Audio stream: music (media), ring, notification, alarm, voice_call, system, dtmf or accessibility"
private const val SHOW_UI_DESCRIPTION = "Show Android's volume panel. Default: false"
private const val DND_NOTE = "Silencing the ring or notification stream needs Do Not Disturb access."
private const val ALSO_CHANGED_NOTE =
    "also_changed lists the other streams Android moved with it (some phones tie accessibility to music)."

/** Every stream's volume, to tell afterwards which ones a change moved besides the stream asked for. */
private fun AudioController.allVolumes(): Map<AudioStream, StreamVolume> {
    val streams = AudioStream.entries
    return streams.associateWith { streamVolume(it) }
}

/**
 * The result of a volume change of [result]'s stream: its volume, [requested] when given, and `also_changed`, the other
 * streams whose volume or mute moved from [before], since Android ties some streams to others.
 */
private fun volumeChangeResult(
    audio: AudioController,
    before: Map<AudioStream, StreamVolume>,
    result: StreamVolume,
    requested: Int?,
): CallToolResult {
    val moved =
        audio.allVolumes().values.filter { now ->
            val was = before[now.stream]
            now.stream != result.stream && was != null && (was.current != now.current || was.muted != now.muted)
        }
    val json =
        buildJsonObject {
            AudioToolJson.streamVolume(result).forEach { (key, value) -> put(key, value) }
            requested?.let { put("requested", it) }
            putJsonArray("also_changed") {
                moved.forEach { now ->
                    addJsonObject {
                        AudioToolJson.streamVolume(now).forEach { (key, value) -> put(key, value) }
                        before[now.stream]?.let { put("previous", it.current) }
                    }
                }
            }
        }
    return McpToolUtils.textResult(json.toString())
}

// ─────────────────────────────────────────────────────────────────────────────
// get_audio_state
// ─────────────────────────────────────────────────────────────────────────────

/** `get_audio_state`: every stream's volume, the ringer mode, Do Not Disturb, the audio mode and the outputs. */
class GetAudioStateHandler
    @Inject
    constructor(
        private val audio: AudioController,
        private val privacyToolGate: PrivacyToolGate,
    ) {
        @Suppress("UnusedParameter")
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val state = audio.state()
            val names = privacyToolGate.texts(state.outputs.map { it.name to "audio_device_name" })
            val outputs = state.outputs.zip(names) { output, name -> output.copy(name = name) }
            return McpToolUtils.untrustedTextResult(AudioToolJson.audioState(state.copy(outputs = outputs)).toString())
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Returns each audio stream's volume (index, range, percent, muted), the ringer mode, Do Not " +
                    "Disturb, whether music plays, the audio mode and the output devices.",
                AUDIO_NO_ARGUMENTS_SCHEMA,
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "get_audio_state"
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// set_volume
// ─────────────────────────────────────────────────────────────────────────────

/** `set_volume`: sets a stream's volume to an index or a percent of its range. */
class SetVolumeHandler
    @Inject
    constructor(
        private val audio: AudioController,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val stream = AudioArguments.requireChoice(arguments, "stream", STREAMS, AudioStream.Companion::fromKey)
            val level = AudioArguments.optionalLong(arguments, "level")
            val percent = AudioArguments.optionalLong(arguments, "percent")
            if ((level == null) == (percent == null)) {
                throw McpToolException.InvalidParams("Give exactly one of 'level' and 'percent'")
            }
            val showUi = McpToolUtils.optionalBoolean(arguments, "show_ui", false)
            val before = audio.allVolumes()
            val range = before.getValue(stream)
            val index =
                if (level != null) {
                    AudioArguments.requireInRange(level, "level", range.min.toLong()..range.max.toLong())
                    level.toInt()
                } else {
                    val wanted = percent ?: 0L
                    AudioArguments.requireInRange(wanted, "percent", 0L..PERCENT_MAX)
                    AudioToolJson.volumeIndex(wanted.toInt(), range.min, range.max)
                }
            return volumeChangeResult(audio, before, audio.setVolume(stream, index, showUi), index)
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Sets a stream's volume to a level (an index of its range, see get_audio_state) or a percent. " +
                    "Returns the volume Android applied. $ALSO_CHANGED_NOTE $DND_NOTE",
                ToolSchema(
                    properties =
                        buildJsonObject {
                            audioChoiceProperty("stream", STREAM_DESCRIPTION, STREAMS)
                            audioProperty("level", "integer", "Volume index between the stream's min and max")
                            audioProperty("percent", "integer", "Volume as a percent of the stream's range (0-100)")
                            audioProperty("show_ui", "boolean", SHOW_UI_DESCRIPTION)
                        },
                    required = listOf("stream"),
                ),
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "set_volume"
            private const val PERCENT_MAX = 100L
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// adjust_volume
// ─────────────────────────────────────────────────────────────────────────────

/** `adjust_volume`: raises, lowers, mutes or unmutes a stream. */
class AdjustVolumeHandler
    @Inject
    constructor(
        private val audio: AudioController,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val stream = AudioArguments.requireChoice(arguments, "stream", STREAMS, AudioStream.Companion::fromKey)
            val direction =
                AudioArguments.requireChoice(arguments, "direction", DIRECTIONS, VolumeDirection.Companion::fromKey)
            val steps = McpToolUtils.optionalLong(arguments, "steps", 1L)
            AudioArguments.requireInRange(steps, "steps", 1L..MAX_STEPS)
            val showUi = McpToolUtils.optionalBoolean(arguments, "show_ui", false)
            val before = audio.allVolumes()
            return volumeChangeResult(audio, before, audio.adjustVolume(stream, direction, steps.toInt(), showUi), null)
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Raises or lowers a stream's volume by steps, or mutes, unmutes or toggles its mute. " +
                    "Returns the resulting volume. $ALSO_CHANGED_NOTE $DND_NOTE",
                ToolSchema(
                    properties =
                        buildJsonObject {
                            audioChoiceProperty("stream", STREAM_DESCRIPTION, STREAMS)
                            audioChoiceProperty("direction", "What to do", DIRECTIONS)
                            audioProperty("steps", "integer", "Steps for raise and lower (1-$MAX_STEPS). Default: 1")
                            audioProperty("show_ui", "boolean", SHOW_UI_DESCRIPTION)
                        },
                    required = listOf("stream", "direction"),
                ),
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "adjust_volume"
            private const val MAX_STEPS = 50L
            private val DIRECTIONS = VolumeDirection.entries.map { it.key }
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// set_ringer_mode
// ─────────────────────────────────────────────────────────────────────────────

/** `set_ringer_mode`: normal, vibrate or silent. */
class SetRingerModeHandler
    @Inject
    constructor(
        private val audio: AudioController,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val mode = AudioArguments.requireChoice(arguments, "mode", MODES, RingerMode.Companion::fromKey)
            val applied = audio.setRingerMode(mode)
            val json =
                buildJsonObject {
                    put("requested", mode.key)
                    put("ringer_mode", applied?.key ?: "unknown")
                }
            return McpToolUtils.textResult(json.toString())
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Sets the ringer mode: normal, vibrate or silent. Returns the mode Android applied (a phone " +
                    "without vibrator goes silent). Silent, and leaving it, need Do Not Disturb access.",
                ToolSchema(
                    properties = buildJsonObject { audioChoiceProperty("mode", "Ringer mode", MODES) },
                    required = listOf("mode"),
                ),
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "set_ringer_mode"
            private val MODES = RingerMode.entries.map { it.key }
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// get_do_not_disturb
// ─────────────────────────────────────────────────────────────────────────────

/** `get_do_not_disturb`: the Do Not Disturb mode, and whether this app may change it. */
class GetDoNotDisturbHandler
    @Inject
    constructor(
        private val audio: AudioController,
    ) {
        @Suppress("UnusedParameter")
        suspend fun execute(arguments: JsonObject?): CallToolResult =
            McpToolUtils.textResult(AudioToolJson.dnd(audio.dndState()).toString())

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Returns the Do Not Disturb mode (off, priority, alarms, total_silence) and whether this app " +
                    "has the Do Not Disturb access set_do_not_disturb needs.",
                AUDIO_NO_ARGUMENTS_SCHEMA,
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "get_do_not_disturb"
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// set_do_not_disturb
// ─────────────────────────────────────────────────────────────────────────────

/** `set_do_not_disturb`: off, priority only, alarms only, or total silence. */
class SetDoNotDisturbHandler
    @Inject
    constructor(
        private val audio: AudioController,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val mode = AudioArguments.requireChoice(arguments, "mode", MODES, DndMode.Companion::fromKey)
            return McpToolUtils.textResult(AudioToolJson.dnd(audio.setDnd(mode)).toString())
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Sets Do Not Disturb: off, priority (only priority interruptions), alarms (only alarms) or " +
                    "total_silence. Needs Do Not Disturb access. Returns the resulting mode.",
                ToolSchema(
                    properties = buildJsonObject { audioChoiceProperty("mode", "Do Not Disturb mode", MODES) },
                    required = listOf("mode"),
                ),
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "set_do_not_disturb"
            private val MODES = DndMode.entries.map { it.key }
        }
    }
