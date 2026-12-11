package com.danielealbano.androidremotecontrolmcp.services.audio

import android.app.Service
import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import android.os.SystemClock

/** A recording in progress: its [MediaRecorder], its open file and the foreground service it runs in. */
internal class ActiveRecording private constructor(
    val request: RecordingRequest,
    val service: Service,
    private val file: ParcelFileDescriptor,
    private val recorder: MediaRecorder,
    private val startedAt: Long,
) {
    /** The recording's state now. */
    fun status(): RecordingStatus =
        RecordingStatus(
            state = STATE_RECORDING,
            request = request,
            elapsedMs = SystemClock.elapsedRealtime() - startedAt,
            silenced = isSilenced(),
            stopReason = null,
            fileSizeBytes = null,
            error = null,
        )

    /** Whether Android feeds the recording silence, because it does not let this app use the microphone now. */
    private fun isSilenced(): Boolean =
        runCatching { recorder.activeRecordingConfiguration?.isClientSilenced == true }.getOrDefault(false)

    /** Stops the recorder for [reason], closes the file, ends the service; returns the final state. */
    fun stop(
        reason: String,
        error: String?,
    ): RecordingStatus {
        val stopError = runCatching { recorder.stop() }.exceptionOrNull()
        recorder.release()
        val size = runCatching { file.statSize }.getOrNull()?.takeIf { it >= 0L }
        runCatching { file.close() }
        endService(service)
        // After a limit the recorder has stopped by itself, so its stop failing then says nothing about the file
        val limitReached = reason == REASON_MAX_DURATION || reason == REASON_MAX_FILE_SIZE
        val stopFailure = stopError?.takeUnless { limitReached }?.let { "The file holds no usable audio" }
        return RecordingStatus(
            state = STATE_STOPPED,
            request = request,
            elapsedMs = SystemClock.elapsedRealtime() - startedAt,
            silenced = false,
            stopReason = reason,
            fileSizeBytes = size,
            error = error ?: stopFailure,
        )
    }

    companion object {
        const val REASON_REQUESTED = "requested"
        const val REASON_MAX_DURATION = "max_duration"
        const val REASON_MAX_FILE_SIZE = "max_file_size"
        const val REASON_SERVER_STOPPED = "server_stopped"
        const val REASON_SERVICE_STOPPED = "service_stopped"
        const val REASON_ERROR = "error"
        private const val STATE_RECORDING = "recording"
        private const val STATE_STOPPED = "stopped"

        /**
         * Starts recording [request] into [file] (at most [maxFileBytes]) in [service]. [onEnd] is called with the
         * reason, and an error for a recorder error, when the recorder ends by itself.
         */
        fun begin(
            service: Service,
            request: RecordingRequest,
            file: ParcelFileDescriptor,
            maxFileBytes: Long,
            onEnd: (reason: String, error: String?) -> Unit,
        ): ActiveRecording {
            val recorder = MediaRecorder(service)
            val started =
                runCatching {
                    val encoding = request.format.encoding
                    recorder.setAudioSource(request.source.value)
                    recorder.setOutputFormat(encoding.outputFormat)
                    recorder.setAudioEncoder(encoding.encoder)
                    recorder.setAudioSamplingRate(encoding.sampleRateHz)
                    recorder.setAudioEncodingBitRate(encoding.bitRate)
                    recorder.setMaxDuration(request.maxDurationMs.toInt())
                    recorder.setMaxFileSize(maxFileBytes)
                    recorder.setOutputFile(file.fileDescriptor)
                    recorder.setOnInfoListener { _, what, _ -> limitReason(what)?.let { onEnd(it, null) } }
                    recorder.setOnErrorListener { _, what, extra ->
                        onEnd(REASON_ERROR, "Recorder error $what, $extra")
                    }
                    recorder.prepare()
                    recorder.start()
                }
            started.onFailure { recorder.release() }
            started.getOrThrow()
            return ActiveRecording(request, service, file, recorder, SystemClock.elapsedRealtime())
        }

        /** Takes [service] out of the foreground and stops it. */
        fun endService(service: Service) {
            service.stopForeground(Service.STOP_FOREGROUND_REMOVE)
            service.stopSelf()
        }

        private fun limitReason(what: Int): String? =
            when (what) {
                MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED -> REASON_MAX_DURATION
                MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED -> REASON_MAX_FILE_SIZE
                else -> null
            }
    }
}
