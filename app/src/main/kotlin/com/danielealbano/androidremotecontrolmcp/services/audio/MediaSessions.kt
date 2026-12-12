package com.danielealbano.androidremotecontrolmcp.services.audio

import android.view.KeyEvent

/** One active media session: its app, playback state and what it plays (titles are text from outside the app). */
data class MediaSessionInfo(
    val packageName: String,
    val appLabel: String?,
    val state: String,
    val positionMs: Long?,
    val speed: Float?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long?,
    val actions: List<String>,
)

/** A transport command `media_control` sends, by its tool name and the media key that stands in without a session. */
enum class MediaCommand(
    val key: String,
    val keyCode: Int?,
) {
    PLAY("play", KeyEvent.KEYCODE_MEDIA_PLAY),
    PAUSE("pause", KeyEvent.KEYCODE_MEDIA_PAUSE),
    PLAY_PAUSE("play_pause", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE),
    NEXT("next", KeyEvent.KEYCODE_MEDIA_NEXT),
    PREVIOUS("previous", KeyEvent.KEYCODE_MEDIA_PREVIOUS),
    STOP("stop", KeyEvent.KEYCODE_MEDIA_STOP),
    FAST_FORWARD("fast_forward", KeyEvent.KEYCODE_MEDIA_FAST_FORWARD),
    REWIND("rewind", KeyEvent.KEYCODE_MEDIA_REWIND),
    SEEK_TO("seek_to", null),
    ;

    companion object {
        fun fromKey(key: String): MediaCommand? = entries.firstOrNull { it.key == key }
    }
}

/** How a command reached the player: through the media session of [packageName], or as a media key event. */
data class MediaControlOutcome(
    val viaSession: Boolean,
    val packageName: String?,
)

/**
 * The media sessions of the phone, read with the app's notification listener (Android only lists them to an enabled
 * listener), and the transport commands sent to them.
 */
interface MediaSessions {
    /**
     * The active sessions, highest priority first.
     *
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.PermissionDenied when notification
     *         access is not granted.
     */
    fun list(): List<MediaSessionInfo>

    /**
     * Sends [command] to the session of [packageName], or without one to the session playing (else the first one);
     * with no session reachable, a media key event stands in, except for [MediaCommand.SEEK_TO] which needs one.
     *
     * @param positionMs the position for [MediaCommand.SEEK_TO].
     */
    fun control(
        command: MediaCommand,
        packageName: String?,
        positionMs: Long?,
    ): MediaControlOutcome
}
