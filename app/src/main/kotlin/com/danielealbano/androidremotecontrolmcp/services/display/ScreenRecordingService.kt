package com.danielealbano.androidremotecontrolmcp.services.display

import android.app.Activity
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import dagger.hilt.android.AndroidEntryPoint
import java.io.IOException
import javax.inject.Inject

/**
 * Foreground service (type `mediaProjection`) that records the screen with [MediaRecorder] into the file of the
 * pending [ScreenRecordingSession] request. Started by [ScreenRecordingConsentActivity] with Android's consent result;
 * it calls [startForeground] before asking for the [MediaProjection], as Android 14 requires, and registers the
 * projection callback before creating the virtual display. The recording ends on [ScreenRecordingSession.requestStop],
 * when the maximum duration is reached, or when the user stops the projection from the system UI.
 */
@AndroidEntryPoint
class ScreenRecordingService : Service() {
    @Inject
    lateinit var session: ScreenRecordingSession

    private val lock = Any()
    private var recorder: MediaRecorder? = null
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var output: ParcelFileDescriptor? = null
    private var startedAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        startForeground(
            NOTIFICATION_ID,
            screenRecordingNotification(this),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
        )
        val pending = session.takePending()
        val data = intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        if (pending == null || data == null) {
            session.failed("The screen recording request was lost before it could start")
            shutDown()
        } else {
            start(pending, resultCode, data)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        finishRecording()
        super.onDestroy()
    }

    /**
     * Starts recording, or fails the session without letting anything escape: [MediaRecorder] reports an encoder that
     * refuses the size or the format with a bare RuntimeException, hence the generic catch.
     */
    @Suppress("TooGenericExceptionCaught")
    private fun start(
        pending: PendingScreenRecording,
        resultCode: Int,
        data: Intent,
    ) {
        try {
            synchronized(lock) { startLocked(pending, resultCode, data) }
        } catch (e: IOException) {
            failStart("The output file could not be opened or the recorder prepared: ${e.message}", e)
        } catch (e: RuntimeException) {
            failStart("The screen recording could not start: ${e.message}", e)
        }
    }

    private fun startLocked(
        pending: PendingScreenRecording,
        resultCode: Int,
        data: Intent,
    ) {
        val mediaProjection =
            checkNotNull(getSystemService(MediaProjectionManager::class.java).getMediaProjection(resultCode, data)) {
                "Android returned no screen capture session"
            }
        projection = mediaProjection
        mediaProjection.registerCallback(StopCallback(), Handler(Looper.getMainLooper()))
        val bounds = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        val size = ScreenRecordingSizing.videoSize(bounds.width(), bounds.height(), pending.request.maxDimension)
        val fd = openRecordingOutput(contentResolver, pending.uri)
        session.outputOpened()
        output = fd
        val mediaRecorder =
            newScreenRecorder(this, size, pending.request.maxDurationSeconds, fd) { finishRecording() }
        recorder = mediaRecorder
        virtualDisplay =
            mediaProjection.createVirtualDisplay(
                VIRTUAL_DISPLAY_NAME,
                size.width,
                size.height,
                resources.displayMetrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                mediaRecorder.surface,
                null,
                null,
            )
        mediaRecorder.start()
        startedAt = SystemClock.elapsedRealtime()
        check(session.recording(size.width, size.height, startedAt) { finishRecording() }) {
            "it was cancelled before Android's consent arrived"
        }
    }

    private fun failStart(
        reason: String,
        cause: Exception,
    ) {
        Log.e(TAG, "Screen recording failed to start", cause)
        releaseAll()
        session.failed(reason)
        shutDown()
    }

    /** Ends the recording once (later calls do nothing), completes the file and stops the service. */
    private fun finishRecording() {
        val mediaRecorder = synchronized(lock) { recorder.also { recorder = null } } ?: return
        val stopped = stopAndRelease(mediaRecorder)
        val sizeBytes = output?.statSize?.takeIf { it >= 0 }
        releaseAll()
        if (stopped) {
            session.finished(SystemClock.elapsedRealtime() - startedAt, sizeBytes)
        } else {
            session.failed("The recording ended before any frame was written; the file is not playable")
        }
        shutDown()
    }

    private fun releaseAll() {
        synchronized(lock) {
            virtualDisplay?.release()
            virtualDisplay = null
            recorder?.release()
            recorder = null
            projection?.stop()
            projection = null
            try {
                output?.close()
            } catch (e: IOException) {
                Log.w(TAG, "Closing the recording file failed", e)
            }
            output = null
        }
    }

    private fun shutDown() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private inner class StopCallback : MediaProjection.Callback() {
        override fun onStop() = finishRecording()
    }

    companion object {
        private const val TAG = "MCP:ScreenRecordingSvc"
        private const val NOTIFICATION_ID = 1101
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"
        private const val VIRTUAL_DISPLAY_NAME = "arc-screen-recording"

        /** The intent that starts the recording with Android's consent result. */
        fun startIntent(
            context: Context,
            resultCode: Int,
            data: Intent,
        ): Intent =
            Intent(context, ScreenRecordingService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)
    }
}
