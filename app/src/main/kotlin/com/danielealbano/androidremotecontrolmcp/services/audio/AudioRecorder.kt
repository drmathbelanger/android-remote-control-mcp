package com.danielealbano.androidremotecontrolmcp.services.audio

import android.media.MediaRecorder

/** The [MediaRecorder] container and encoder of a format, with the sampling rate and bit rate it records at. */
data class RecordingEncoding(
    val outputFormat: Int,
    val encoder: Int,
    val sampleRateHz: Int,
    val bitRate: Int,
)

/** A recording file format, by its tool name, encoding and MIME type. */
enum class RecordingFormat(
    val key: String,
    val encoding: RecordingEncoding,
    val mimeType: String,
) {
    M4A(
        key = "m4a",
        encoding =
            RecordingEncoding(
                outputFormat = MediaRecorder.OutputFormat.MPEG_4,
                encoder = MediaRecorder.AudioEncoder.AAC,
                sampleRateHz = 44_100,
                bitRate = 128_000,
            ),
        mimeType = "audio/mp4",
    ),
    OGG(
        key = "ogg",
        encoding =
            RecordingEncoding(
                outputFormat = MediaRecorder.OutputFormat.OGG,
                encoder = MediaRecorder.AudioEncoder.OPUS,
                sampleRateHz = 48_000,
                bitRate = 64_000,
            ),
        mimeType = "audio/ogg",
    ),
    THREE_GPP(
        key = "3gp",
        encoding =
            RecordingEncoding(
                outputFormat = MediaRecorder.OutputFormat.THREE_GPP,
                encoder = MediaRecorder.AudioEncoder.AMR_NB,
                sampleRateHz = 8_000,
                bitRate = 12_200,
            ),
        mimeType = "audio/3gpp",
    ),
    ;

    companion object {
        fun fromKey(key: String): RecordingFormat? = entries.firstOrNull { it.key == key }
    }
}

/** The microphone input a recording uses, by its tool name and [MediaRecorder.AudioSource] value. */
enum class RecordingSource(
    val key: String,
    val value: Int,
) {
    MIC("mic", MediaRecorder.AudioSource.MIC),
    VOICE_RECOGNITION("voice_recognition", MediaRecorder.AudioSource.VOICE_RECOGNITION),
    CAMCORDER("camcorder", MediaRecorder.AudioSource.CAMCORDER),
    UNPROCESSED("unprocessed", MediaRecorder.AudioSource.UNPROCESSED),
    ;

    companion object {
        fun fromKey(key: String): RecordingSource? = entries.firstOrNull { it.key == key }
    }
}

/** A `start_audio_recording` request: the file to write in an authorized storage location, and its limits. */
data class RecordingRequest(
    val locationId: String,
    val path: String,
    val format: RecordingFormat,
    val source: RecordingSource,
    val maxDurationMs: Long,
)

/**
 * A recording's state: recording, or stopped with [stopReason] (requested, max_duration, max_file_size,
 * server_stopped, error). [silenced] is true when Android feeds the recording silence because it does not let this
 * app use the microphone at the moment.
 */
data class RecordingStatus(
    val state: String,
    val request: RecordingRequest,
    val elapsedMs: Long,
    val silenced: Boolean,
    val stopReason: String?,
    val fileSizeBytes: Long?,
    val error: String?,
)

/**
 * The one microphone recording the app makes at a time, in a foreground service of type microphone (which Android
 * requires to record while the app is not on screen). It stops on request, at its maximum duration or the file size
 * limit, and when the MCP server stops.
 */
interface AudioRecorder {
    /**
     * Starts [request], returning once the microphone records.
     *
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.PermissionDenied when the microphone
     *         permission is missing, or Android refuses the microphone to the app in the background.
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.ActionFailed when a recording is already
     *         running, or the file or the microphone cannot be opened.
     */
    suspend fun start(request: RecordingRequest): RecordingStatus

    /** Stops the recording and closes its file; returns its final state, or null when none was running. */
    fun stop(): RecordingStatus?

    /** The running recording, else the last one, else null. */
    fun status(): RecordingStatus?

    /** Stops any recording because the MCP server stops. */
    fun shutdown()
}
