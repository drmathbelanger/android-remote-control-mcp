package com.danielealbano.androidremotecontrolmcp.services.audio

import android.app.Service
import android.content.Context
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.storage.FileOperationProvider
import com.danielealbano.androidremotecontrolmcp.utils.Logger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [AudioRecorder] on [MediaRecorder][android.media.MediaRecorder] inside [AudioRecordingService]. The service is
 * started directly first; when Android refuses it the microphone in the background, it is started again from
 * [AudioRecordingTrampolineActivity], which brings the app to the foreground for a moment (Android lets an app with an
 * enabled accessibility service do that from the background).
 */
@Singleton
class AudioRecorderImpl
    @Inject
    constructor(
        @ApplicationContext context: Context,
        private val settingsRepository: SettingsRepository,
        fileOperationProvider: FileOperationProvider,
    ) : AudioRecorder {
        private class Pending(
            val start: RecordingStart,
            val outcome: CompletableDeferred<Unit> = CompletableDeferred(),
            var viaForeground: Boolean = false,
        )

        private val launcher = RecordingLauncher(context, fileOperationProvider)
        private val lock = Any()
        private var reserved = false
        private var pending: Pending? = null
        private var active: ActiveRecording? = null
        private var last: RecordingStatus? = null

        override suspend fun start(request: RecordingRequest): RecordingStatus {
            val pendingStart = prepare(request)
            var started = false
            try {
                if (!launcher.startService()) retryOrFail()
                withTimeoutOrNull(START_TIMEOUT_MS) { pendingStart.outcome.await() }
                    ?: throw McpToolException.PermissionDenied(BACKGROUND_REFUSED)
                // Android reports a silenced client only once the recording runs: let it settle before reading it
                delay(SILENCE_CHECK_DELAY_MS)
                val status =
                    status()?.takeIf { it.state == ActiveRecording.STATE_RECORDING }
                        ?: throw McpToolException.ActionFailed(
                            "The recording stopped right after it started: ${last?.error ?: last?.stopReason}",
                        )
                started = true
                return status
            } finally {
                // Not started (an error, or the caller cancelled): drop the start no service took, and stop the
                // recording a service began for it meanwhile
                pendingStart.outcome.cancel()
                val (dropped, orphan) =
                    synchronized(lock) {
                        reserved = false
                        val untaken = pending?.takeIf { it === pendingStart }?.also { pending = null }
                        untaken to (!started && active?.start === pendingStart.start)
                    }
                dropped?.let { runCatching { it.start.file.close() } }
                if (orphan) finish(ActiveRecording.REASON_ERROR, "The start was abandoned")
            }
        }

        override fun stop(): RecordingStatus? = finish(ActiveRecording.REASON_REQUESTED, null)

        override fun status(): RecordingStatus? = synchronized(lock) { active?.status() ?: last }

        override fun shutdown() {
            finish(ActiveRecording.REASON_SERVER_STOPPED, null)
            val dropped = synchronized(lock) { pending.also { pending = null } }
            dropped?.let {
                runCatching { it.start.file.close() }
                it.outcome.completeExceptionally(McpToolException.ActionFailed("The MCP server is stopping"))
            }
        }

        /** Called by [AudioRecordingService] once it runs in the foreground with the microphone type. */
        internal fun onServiceForeground(
            service: Service,
            startId: Int,
        ) {
            val taken = synchronized(lock) { pending.also { pending = null } }
            if (taken == null) {
                // A start that already ended: nothing for this start command to record
                ActiveRecording.endService(service, startId)
                return
            }
            val begun =
                runCatching {
                    ActiveRecording.begin(service, startId, taken.start) { reason, error -> finish(reason, error) }
                }
            begun.onSuccess { recording ->
                synchronized(lock) { active = recording }
                // The caller gave up meanwhile: stop at once rather than record for nobody
                if (!taken.outcome.complete(Unit)) finish(ActiveRecording.REASON_ERROR, "The start was abandoned")
            }
            begun.onFailure { error ->
                Logger.w(TAG, "The recording could not start: ${error.message}")
                runCatching { taken.start.file.close() }
                ActiveRecording.endService(service, startId)
                taken.outcome.completeExceptionally(
                    McpToolException.ActionFailed("The microphone could not start recording: ${error.message}"),
                )
            }
        }

        /** Called by [AudioRecordingService] when Android refuses it the foreground with the microphone type. */
        internal fun onServiceRefused(
            service: Service,
            startId: Int,
        ) {
            service.stopSelf(startId)
            retryOrFail()
        }

        /** Called by [AudioRecordingService] when it is destroyed, by this recorder or by Android. */
        internal fun onServiceDestroyed(service: Service) {
            if (synchronized(lock) { active?.service === service }) {
                finish(ActiveRecording.REASON_SERVICE_STOPPED, null)
            }
        }

        /** Checks the permission, reserves the recorder and opens the file: the start the service will take. */
        private suspend fun prepare(request: RecordingRequest): Pending {
            launcher.requireMicrophonePermission()
            val maxFileBytes = settingsRepository.getServerConfig().fileSizeLimitMb.toLong() * BYTES_PER_MB
            synchronized(lock) {
                if (reserved || active != null) {
                    throw McpToolException.ActionFailed(
                        "A recording is already running: stop it with stop_audio_recording first",
                    )
                }
                reserved = true
            }
            val file =
                runCatching { launcher.openFile(request) }
                    .onFailure { synchronized(lock) { reserved = false } }
                    .getOrThrow()
            return Pending(RecordingStart(request, file, maxFileBytes)).also { synchronized(lock) { pending = it } }
        }

        /** After a refusal: tries once more from the foreground, else fails the pending start. */
        private fun retryOrFail() {
            val retry = synchronized(lock) { pending?.takeIf { !it.viaForeground }?.also { it.viaForeground = true } }
            if (retry != null && launcher.startFromForeground()) return
            val failed = synchronized(lock) { pending.also { pending = null } } ?: return
            runCatching { failed.start.file.close() }
            failed.outcome.completeExceptionally(McpToolException.PermissionDenied(BACKGROUND_REFUSED))
        }

        /** Stops the running recording for [reason]; null when none runs. */
        private fun finish(
            reason: String,
            error: String?,
        ): RecordingStatus? {
            val recording = synchronized(lock) { active.also { active = null } } ?: return null
            val status = recording.stop(reason, error)
            synchronized(lock) { last = status }
            return status
        }

        private companion object {
            const val TAG = "MCP:AudioRecorder"
            const val START_TIMEOUT_MS = 10_000L
            const val SILENCE_CHECK_DELAY_MS = 500L
            const val BYTES_PER_MB = 1_024L * 1_024L
            const val BACKGROUND_REFUSED =
                "Android refused the microphone to this app in the background (since Android 14 a recording must " +
                    "start while the app may come to the foreground): enable the app's accessibility service, which " +
                    "lets it come forward, or bring the app on screen, then retry"
        }
    }
