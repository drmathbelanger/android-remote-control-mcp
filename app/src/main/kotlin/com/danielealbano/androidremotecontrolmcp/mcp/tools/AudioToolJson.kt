package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.audio.AudioState
import com.danielealbano.androidremotecontrolmcp.services.audio.DndState
import com.danielealbano.androidremotecontrolmcp.services.audio.MediaSessionInfo
import com.danielealbano.androidremotecontrolmcp.services.audio.PlaybackStatus
import com.danielealbano.androidremotecontrolmcp.services.audio.RecordingStatus
import com.danielealbano.androidremotecontrolmcp.services.audio.StreamVolume
import com.danielealbano.androidremotecontrolmcp.services.audio.TtsVoice
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** The JSON the audio tools return. */
internal object AudioToolJson {
    /** How many texts of a session [mediaSessions] takes: title, artist, album, app label. */
    const val MEDIA_TEXTS_PER_SESSION = 4
    private const val TITLE = 0
    private const val ARTIST = 1
    private const val ALBUM = 2
    private const val APP_LABEL = 3
    private const val PERCENT_FULL = 100
    private const val MS_PER_SECOND = 1_000L

    /** The percent (0 to 100) [current] stands for within [min]..[max]. */
    fun volumePercent(
        current: Int,
        min: Int,
        max: Int,
    ): Int = if (max <= min) 0 else ((current - min) * PERCENT_FULL + (max - min) / 2) / (max - min)

    /** The volume index within [min]..[max] that [percent] (0 to 100) stands for. */
    fun volumeIndex(
        percent: Int,
        min: Int,
        max: Int,
    ): Int = min + ((max - min) * percent + PERCENT_FULL / 2) / PERCENT_FULL

    fun streamVolume(volume: StreamVolume): JsonObject =
        buildJsonObject {
            put("stream", volume.stream.key)
            put("volume", volume.current)
            put("min", volume.min)
            put("max", volume.max)
            put("percent", volumePercent(volume.current, volume.min, volume.max))
            put("muted", volume.muted)
        }

    fun dnd(state: DndState): JsonObject =
        buildJsonObject {
            put("mode", state.mode?.key ?: "unknown")
            put("access_granted", state.accessGranted)
        }

    fun audioState(state: AudioState): JsonObject =
        buildJsonObject {
            put("ringer_mode", state.ringerMode?.key ?: "unknown")
            put("do_not_disturb", state.dnd.mode?.key ?: "unknown")
            put("dnd_access_granted", state.dnd.accessGranted)
            put("music_active", state.musicActive)
            put("audio_mode", state.audioMode)
            put("volume_fixed", state.volumeFixed)
            putJsonArray("streams") { state.streams.forEach { add(streamVolume(it)) } }
            putJsonArray("outputs") {
                state.outputs.forEach { output ->
                    addJsonObject {
                        put("type", output.type)
                        put("name", output.name)
                    }
                }
            }
        }

    /** [sessions] with the titles, artists, albums and app labels of [texts] (four each, Privacy Mode applied). */
    fun mediaSessions(
        sessions: List<MediaSessionInfo>,
        texts: List<String?>,
    ): JsonObject =
        buildJsonObject {
            putJsonArray("sessions") {
                sessions.forEachIndexed { index, session ->
                    val first = index * MEDIA_TEXTS_PER_SESSION
                    addJsonObject {
                        put("package_name", session.packageName)
                        put("app_label", texts[first + APP_LABEL])
                        put("state", session.state)
                        put("title", texts[first + TITLE])
                        put("artist", texts[first + ARTIST])
                        put("album", texts[first + ALBUM])
                        put("duration_ms", session.durationMs)
                        put("position_ms", session.positionMs)
                        put("speed", session.speed)
                        putJsonArray("actions") { session.actions.forEach { add(it) } }
                    }
                }
            }
        }

    fun playback(status: PlaybackStatus): JsonObject =
        buildJsonObject {
            put("state", status.state)
            put("source", status.source)
            put("position_ms", status.positionMs)
            put("duration_ms", status.durationMs)
            put("loop", status.loop)
            status.error?.let { put("error", it) }
        }

    fun voices(
        engine: String?,
        defaultVoice: String?,
        voices: List<TtsVoice>,
        total: Int,
    ): JsonObject =
        buildJsonObject {
            put("engine", engine)
            put("default_voice", defaultVoice)
            put("total", total)
            putJsonArray("voices") {
                voices.forEach { voice ->
                    addJsonObject {
                        put("name", voice.name)
                        put("locale", voice.locale)
                        put("quality", voice.quality)
                        put("latency", voice.latency)
                        put("network_required", voice.networkRequired)
                        put("installed", voice.installed)
                    }
                }
            }
        }

    fun recording(status: RecordingStatus): JsonObject =
        buildJsonObject {
            put("state", status.state)
            put("location_id", status.request.locationId)
            put("path", status.request.path)
            put("format", status.request.format.key)
            put("source", status.request.source.key)
            put("elapsed_ms", status.elapsedMs)
            put("max_duration_seconds", status.request.maxDurationMs / MS_PER_SECOND)
            put("silenced", status.silenced)
            status.stopReason?.let { put("stop_reason", it) }
            status.fileSizeBytes?.let { put("file_size_bytes", it) }
            status.error?.let { put("error", it) }
        }
}
