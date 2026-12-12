package com.danielealbano.androidremotecontrolmcp.services.audio

import android.app.NotificationManager
import android.media.AudioManager

/** An audio stream the volume tools act on, by its tool name and its [AudioManager] stream type. */
enum class AudioStream(
    val key: String,
    val streamType: Int,
) {
    MUSIC("music", AudioManager.STREAM_MUSIC),
    RING("ring", AudioManager.STREAM_RING),
    NOTIFICATION("notification", AudioManager.STREAM_NOTIFICATION),
    ALARM("alarm", AudioManager.STREAM_ALARM),
    VOICE_CALL("voice_call", AudioManager.STREAM_VOICE_CALL),
    SYSTEM("system", AudioManager.STREAM_SYSTEM),
    DTMF("dtmf", AudioManager.STREAM_DTMF),
    ACCESSIBILITY("accessibility", AudioManager.STREAM_ACCESSIBILITY),
    ;

    companion object {
        fun fromKey(key: String): AudioStream? = entries.firstOrNull { it.key == key }
    }
}

/** The volume of one stream: its index between [min] and [max], and whether it is muted. */
data class StreamVolume(
    val stream: AudioStream,
    val current: Int,
    val min: Int,
    val max: Int,
    val muted: Boolean,
)

/** A volume step [adjust_volume][AudioController.adjustVolume] applies, by its tool name and [AudioManager] flag. */
enum class VolumeDirection(
    val key: String,
    val adjustment: Int,
) {
    RAISE("raise", AudioManager.ADJUST_RAISE),
    LOWER("lower", AudioManager.ADJUST_LOWER),
    MUTE("mute", AudioManager.ADJUST_MUTE),
    UNMUTE("unmute", AudioManager.ADJUST_UNMUTE),
    TOGGLE_MUTE("toggle_mute", AudioManager.ADJUST_TOGGLE_MUTE),
    ;

    companion object {
        fun fromKey(key: String): VolumeDirection? = entries.firstOrNull { it.key == key }
    }
}

/** The ringer mode, by its tool name and [AudioManager] value. */
enum class RingerMode(
    val key: String,
    val value: Int,
) {
    NORMAL("normal", AudioManager.RINGER_MODE_NORMAL),
    VIBRATE("vibrate", AudioManager.RINGER_MODE_VIBRATE),
    SILENT("silent", AudioManager.RINGER_MODE_SILENT),
    ;

    companion object {
        fun fromKey(key: String): RingerMode? = entries.firstOrNull { it.key == key }

        fun fromValue(value: Int): RingerMode? = entries.firstOrNull { it.value == value }
    }
}

/** A Do Not Disturb mode, by its tool name and [NotificationManager] interruption filter. */
enum class DndMode(
    val key: String,
    val filter: Int,
) {
    OFF("off", NotificationManager.INTERRUPTION_FILTER_ALL),
    PRIORITY("priority", NotificationManager.INTERRUPTION_FILTER_PRIORITY),
    ALARMS("alarms", NotificationManager.INTERRUPTION_FILTER_ALARMS),
    TOTAL_SILENCE("total_silence", NotificationManager.INTERRUPTION_FILTER_NONE),
    ;

    companion object {
        fun fromKey(key: String): DndMode? = entries.firstOrNull { it.key == key }

        fun fromFilter(filter: Int): DndMode? = entries.firstOrNull { it.filter == filter }
    }
}

/** Do Not Disturb: its mode (null for a filter Android reports as unknown) and whether this app may change it. */
data class DndState(
    val mode: DndMode?,
    val accessGranted: Boolean,
)

/** An audio output device: its type name and the product name the device reports (text from outside the app). */
data class AudioOutput(
    val type: String,
    val name: String?,
)

/** What `get_audio_state` returns. */
data class AudioState(
    val streams: List<StreamVolume>,
    val ringerMode: RingerMode?,
    val dnd: DndState,
    val musicActive: Boolean,
    val audioMode: String,
    val volumeFixed: Boolean,
    val outputs: List<AudioOutput>,
)
