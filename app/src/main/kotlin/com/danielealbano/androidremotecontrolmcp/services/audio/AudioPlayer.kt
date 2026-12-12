package com.danielealbano.androidremotecontrolmcp.services.audio

import android.media.AudioAttributes

/** Where `play_audio` reads the sound: an HTTP(S) URL, or a file of an authorized storage location. */
sealed interface AudioSource {
    /** What the state reports as the source. */
    val description: String

    data class Url(
        val url: String,
    ) : AudioSource {
        override val description: String get() = url
    }

    data class StorageFile(
        val locationId: String,
        val path: String,
    ) : AudioSource {
        override val description: String get() = "$locationId/$path"
    }
}

/** The audio usage the sound plays as, by its tool name and [AudioAttributes] usage (which stream volume applies). */
enum class PlaybackUsage(
    val key: String,
    val usage: Int,
) {
    MEDIA("media", AudioAttributes.USAGE_MEDIA),
    ALARM("alarm", AudioAttributes.USAGE_ALARM),
    NOTIFICATION("notification", AudioAttributes.USAGE_NOTIFICATION),
    ASSISTANT("assistant", AudioAttributes.USAGE_ASSISTANT),
    ;

    companion object {
        fun fromKey(key: String): PlaybackUsage? = entries.firstOrNull { it.key == key }
    }
}

/** A `play_audio` request; [volume] is the player's own volume (0 to 1), applied on top of the stream volume. */
data class PlaybackRequest(
    val source: AudioSource,
    val loop: Boolean,
    val volume: Float,
    val usage: PlaybackUsage,
)

/** The player's state: idle, preparing, playing, completed, stopped or error. */
data class PlaybackStatus(
    val state: String,
    val source: String?,
    val positionMs: Long?,
    val durationMs: Long?,
    val loop: Boolean,
    val error: String?,
)

/**
 * The one sound the app plays at a time. A new [play] replaces the sound playing; the player is released when the sound
 * ends, on [stop], and when the MCP server stops.
 */
interface AudioPlayer {
    /**
     * Prepares and starts [request] (replacing any sound playing), returning once it plays.
     *
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.ActionFailed when the source cannot be
     *         read or played, or does not start in time.
     */
    suspend fun play(request: PlaybackRequest): PlaybackStatus

    /** Stops and releases the sound playing; returns false when nothing was playing. */
    fun stop(): Boolean

    /** The current state. */
    fun status(): PlaybackStatus
}
