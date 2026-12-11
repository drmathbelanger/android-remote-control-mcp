package com.danielealbano.androidremotecontrolmcp.services.display

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import com.danielealbano.androidremotecontrolmcp.services.storage.FileOperationProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Starts, stops and reports the screen recording. */
interface ScreenRecordingController {
    /**
     * Creates the output file, shows Android's screen-capture consent dialog, and waits briefly for the recording to
     * start. Returns the status then: [ScreenRecordingState.RECORDING] when consent came at once (or was granted
     * ahead), [ScreenRecordingState.AWAITING_CONSENT] while the dialog waits for an answer.
     *
     * @throws IllegalStateException when a recording is already waiting for consent or running.
     */
    suspend fun start(request: ScreenRecordingRequest): ScreenRecordingStatus

    /**
     * Stops the running recording and waits for its file to be complete, or cancels a recording still waiting for
     * consent.
     *
     * @throws IllegalStateException when no recording is waiting or running.
     */
    suspend fun stop(): ScreenRecordingStatus

    /** The status of the current or last recording. */
    fun status(): ScreenRecordingStatus
}

/** [ScreenRecordingController] over [ScreenRecordingSession], [ScreenRecordingConsentActivity] and the service. */
class ScreenRecordingControllerImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val session: ScreenRecordingSession,
        private val fileOperationProvider: FileOperationProvider,
    ) : ScreenRecordingController {
        override suspend fun start(request: ScreenRecordingRequest): ScreenRecordingStatus {
            val current = session.status.value.state
            check(!session.isBusy()) { "A screen recording is already ${current.name.lowercase()}" }
            val uri = fileOperationProvider.createFileUri(request.locationId, request.path, MIME_TYPE)
            check(session.begin(request, uri)) { "A screen recording was started at the same time" }
            try {
                context.startActivity(
                    Intent(context, ScreenRecordingConsentActivity::class.java).addFlags(TRAMPOLINE_FLAGS),
                )
            } catch (e: ActivityNotFoundException) {
                Log.e(TAG, "The screen recording consent activity is not declared", e)
                session.failed("The screen recording consent activity is not declared in this build")
            }
            withTimeoutOrNull(CONSENT_GRACE_MS) {
                session.status.first { it.state != ScreenRecordingState.AWAITING_CONSENT }
            }
            return session.status.value
        }

        override suspend fun stop(): ScreenRecordingStatus {
            when (session.status.value.state) {
                ScreenRecordingState.AWAITING_CONSENT -> {
                    session.failed("Cancelled before Android's screen capture consent was given")
                }

                ScreenRecordingState.RECORDING -> {
                    session.requestStop()
                    withTimeoutOrNull(STOP_WAIT_MS) {
                        session.status.first { it.state != ScreenRecordingState.RECORDING }
                    }
                }

                else -> {
                    error("No screen recording is in progress")
                }
            }
            return session.status.value
        }

        override fun status(): ScreenRecordingStatus = session.status.value

        private companion object {
            const val TAG = "MCP:ScreenRecording"
            const val MIME_TYPE = "video/mp4"
            const val CONSENT_GRACE_MS = 3_000L
            const val STOP_WAIT_MS = 10_000L
            const val TRAMPOLINE_FLAGS =
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
        }
    }
