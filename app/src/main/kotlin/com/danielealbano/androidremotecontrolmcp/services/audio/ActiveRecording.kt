package com.danielealbano.androidremotecontrolmcp.services.audio

import android.Manifest
import android.app.Service
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.core.content.ContextCompat

/** What a recording start hands to the service: the request, its open file, and the file size limit. */
internal class RecordingStart(
    val request: RecordingRequest,
    val file: ParcelFileDescriptor,
    val maxFileBytes: Long,
)

/**
 * A recording in progress: its [MediaRecorder], its open file, and the foreground service it runs in with the start
 * id that started it.
 */
internal class ActiveRecording private constructor(
    val start: RecordingStart,
    val service: Service,
    private val startId: Int,
    private val recorder: MediaRecorder,
) {
    private val startedAt = SystemClock.elapsedRealtime()

    /** The recording's state now. */
    fun status(): RecordingStatus =
        RecordingStatus(
            state = STATE_RECORDING,
            request = start.request,
            elapsedMs = SystemClock.elapsedRealtime() - startedAt,
            silenced = isSilenced(),
            stopReason = null,
            fileSizeBytes = null,
            error = null,
        )

    /** Whether Android feeds the recording silence, because it does not let this app use the microphone now. */
    private fun isSilenced(): Boolean {
        val configuration = runCatching { recorder.activeRecordingConfiguration }.getOrNull()
        return configuration?.isClientSilenced == true
    }

    /** Stops the recorder for [reason], closes the file, ends the service; returns the final state. */
    fun stop(
        reason: String,
        error: String?,
    ): RecordingStatus {
        val stopError = runCatching { recorder.stop() }.exceptionOrNull()
        recorder.release()
        val size = runCatching { start.file.statSize }.getOrNull()?.takeIf { it >= 0L }
        runCatching { start.file.close() }
        endService(service, startId)
        // After a limit the recorder has stopped by itself, so its stop failing then says nothing about the file
        val limitReached = reason == REASON_MAX_DURATION || reason == REASON_MAX_FILE_SIZE
        val stopFailure = stopError?.takeUnless { limitReached }?.let { "The file holds no usable audio" }
        return RecordingStatus(
            state = STATE_STOPPED,
            request = start.request,
            elapsedMs = SystemClock.elapsedRealtime() - startedAt,
            silenced = false,
            stopReason = reason,
            fileSizeBytes = size,
            error = error ?: stopFailure,
        )
    }

    companion object {
        const val STATE_RECORDING = "recording"
        const val REASON_REQUESTED = "requested"
        const val REASON_MAX_DURATION = "max_duration"
        const val REASON_MAX_FILE_SIZE = "max_file_size"
        const val REASON_SERVER_STOPPED = "server_stopped"
        const val REASON_SERVICE_STOPPED = "service_stopped"
        const val REASON_ERROR = "error"
        private const val STATE_STOPPED = "stopped"

        /**
         * Starts recording [start] in [service] (started with [startId]). [onEnd] is called with the reason, and an
         * error for a recorder error, when the recorder ends by itself.
         */
        fun begin(
            service: Service,
            startId: Int,
            start: RecordingStart,
            onEnd: (reason: String, error: String?) -> Unit,
        ): ActiveRecording {
            val granted =
                ContextCompat.checkSelfPermission(service, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
            check(granted) { "the microphone permission was revoked" }
            val recorder = MediaRecorder(service)
            val started =
                runCatching {
                    val encoding = start.request.format.encoding
                    recorder.setAudioSource(start.request.source.value)
                    recorder.setOutputFormat(encoding.outputFormat)
                    recorder.setAudioEncoder(encoding.encoder)
                    recorder.setAudioSamplingRate(encoding.sampleRateHz)
                    recorder.setAudioEncodingBitRate(encoding.bitRate)
                    recorder.setMaxDuration(start.request.maxDurationMs.toInt())
                    recorder.setMaxFileSize(start.maxFileBytes)
                    recorder.setOutputFile(start.file.fileDescriptor)
                    recorder.setOnInfoListener { _, what, _ -> limitReason(what)?.let { onEnd(it, null) } }
                    recorder.setOnErrorListener { _, what, extra ->
                        onEnd(REASON_ERROR, "Recorder error $what, $extra")
                    }
                    recorder.prepare()
                    recorder.start()
                }
            started.onFailure { recorder.release() }
            started.getOrThrow()
            return ActiveRecording(start, service, startId, recorder)
        }

        /** Stops [service] for [startId]: it stays, in the foreground, when a later start command reached it. */
        fun endService(
            service: Service,
            startId: Int,
        ) {
            service.stopSelf(startId)
        }

        private fun limitReason(what: Int): String? =
            when (what) {
                MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED -> REASON_MAX_DURATION
                MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED -> REASON_MAX_FILE_SIZE
                else -> null
            }
    }
}
