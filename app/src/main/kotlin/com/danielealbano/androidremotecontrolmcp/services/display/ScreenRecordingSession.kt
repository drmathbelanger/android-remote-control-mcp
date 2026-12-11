package com.danielealbano.androidremotecontrolmcp.services.display

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** What `start_screen_recording` asked for. */
data class ScreenRecordingRequest(
    val locationId: String,
    val path: String,
    val maxDurationSeconds: Int,
    val maxDimension: Int,
)

/** Where a screen recording is. */
enum class ScreenRecordingState {
    /** No recording was started since the app started. */
    IDLE,

    /** Android's screen-capture consent dialog is waiting for an answer. */
    AWAITING_CONSENT,

    /** The screen is being recorded. */
    RECORDING,

    /** The last recording ended and its file is complete. */
    FINISHED,

    /** The last recording could not start or failed. */
    FAILED,
}

/** The state of the current or last screen recording; null fields do not apply to [state]. */
data class ScreenRecordingStatus(
    val state: ScreenRecordingState,
    val locationId: String? = null,
    val path: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val startedAtElapsedMs: Long? = null,
    val durationMs: Long? = null,
    val sizeBytes: Long? = null,
    val error: String? = null,
)

/** A recording waiting for the consent result: what was asked, and the file it goes to. */
data class PendingScreenRecording(
    val request: ScreenRecordingRequest,
    val uri: Uri,
)

/**
 * The one screen recording of the app, shared by [ScreenRecordingControllerImpl], [ScreenRecordingConsentActivity]
 * and [ScreenRecordingService]: its status, the request waiting for consent, and how to stop it.
 */
@Singleton
class ScreenRecordingSession
    @Inject
    constructor() {
        private val lock = Any()
        private val mutableStatus = MutableStateFlow(ScreenRecordingStatus(ScreenRecordingState.IDLE))

        /** The status, updated at each step. */
        val status: StateFlow<ScreenRecordingStatus> = mutableStatus.asStateFlow()

        private var pending: PendingScreenRecording? = null
        private var stopAction: (() -> Unit)? = null

        /** Whether a recording is waiting for consent or running. */
        fun isBusy(): Boolean =
            status.value.state == ScreenRecordingState.AWAITING_CONSENT ||
                status.value.state == ScreenRecordingState.RECORDING

        /** Starts waiting for consent for [request], to be written to [uri]; false when a recording is busy. */
        fun begin(
            request: ScreenRecordingRequest,
            uri: Uri,
        ): Boolean =
            synchronized(lock) {
                val free = !isBusy()
                if (free) {
                    pending = PendingScreenRecording(request, uri)
                    mutableStatus.value =
                        ScreenRecordingStatus(
                            ScreenRecordingState.AWAITING_CONSENT,
                            locationId = request.locationId,
                            path = request.path,
                        )
                }
                free
            }

        /** The request waiting for consent, handed over once to the service. */
        fun takePending(): PendingScreenRecording? =
            synchronized(lock) {
                pending.also { pending = null }
            }

        /**
         * The recording runs at [width] x [height]; [stop] ends it. False, and nothing changes, when the request was
         * cancelled meanwhile (it is no longer waiting for consent): the caller then stops what it started.
         */
        fun recording(
            width: Int,
            height: Int,
            startedAtElapsedMs: Long,
            stop: () -> Unit,
        ): Boolean =
            synchronized(lock) {
                val waiting = status.value.state == ScreenRecordingState.AWAITING_CONSENT
                if (waiting) {
                    stopAction = stop
                    mutableStatus.value =
                        mutableStatus.value.copy(
                            state = ScreenRecordingState.RECORDING,
                            width = width,
                            height = height,
                            startedAtElapsedMs = startedAtElapsedMs,
                        )
                }
                waiting
            }

        /** The recording ended after [durationMs] in a file of [sizeBytes] (null when unknown). */
        fun finished(
            durationMs: Long,
            sizeBytes: Long?,
        ) {
            synchronized(lock) {
                stopAction = null
                mutableStatus.value =
                    mutableStatus.value.copy(
                        state = ScreenRecordingState.FINISHED,
                        durationMs = durationMs,
                        sizeBytes = sizeBytes,
                    )
            }
        }

        /** The recording could not start or failed, for [reason]. */
        fun failed(reason: String) {
            synchronized(lock) {
                pending = null
                stopAction = null
                mutableStatus.value = mutableStatus.value.copy(state = ScreenRecordingState.FAILED, error = reason)
            }
        }

        /** Asks the running recording to stop; false when none runs. */
        fun requestStop(): Boolean {
            val stop = synchronized(lock) { stopAction }
            stop?.invoke()
            return stop != null
        }
    }
