package com.danielealbano.androidremotecontrolmcp.services.audio

import android.app.Activity
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.danielealbano.androidremotecontrolmcp.McpApplication
import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.utils.Logger
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The foreground service of type microphone that a recording runs in: Android requires it to record while the app is
 * not on screen. Started by [AudioRecorderImpl] only; it records nothing itself and hands over to the recorder.
 */
@AndroidEntryPoint
class AudioRecordingService : Service() {
    @Inject lateinit var recorder: AudioRecorderImpl

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val notification =
            NotificationCompat
                .Builder(this, McpApplication.MCP_SERVER_CHANNEL_ID)
                .setContentTitle(getString(R.string.audio_recording_notification_title))
                .setSmallIcon(R.drawable.ic_notification)
                .setOngoing(true)
                .build()
        // Android refuses the microphone type to an app it does not consider in the foreground (Android 14+)
        val promoted =
            runCatching {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            }
        promoted.onFailure { Logger.w(TAG, "Android refused the microphone foreground service: ${it.message}") }
        if (promoted.isSuccess) {
            recorder.onServiceForeground(this, startId)
        } else {
            recorder.onServiceRefused(this, startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        recorder.onServiceDestroyed(this)
        super.onDestroy()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        Logger.w(TAG, "Low memory condition reported")
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        Logger.d(TAG, "onTrimMemory level=$level")
    }

    private companion object {
        const val TAG = "MCP:AudioRecordingService"
        const val NOTIFICATION_ID = 1_301
    }
}

/**
 * An invisible activity that starts [AudioRecordingService] while the app is in the foreground, which Android requires
 * for the microphone, and closes itself a moment later, once the service had the time to take the foreground.
 * Not exported: only the app opens it.
 */
class AudioRecordingTrampolineActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val started = runCatching { startService(Intent(this, AudioRecordingService::class.java)) }
        started.onFailure { Logger.w(TAG, "The recording service could not start: ${it.message}") }
        handler.postDelayed({ finish() }, HOLD_MS)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private companion object {
        const val TAG = "MCP:AudioRecordingTrampoline"
        const val HOLD_MS = 1_000L
    }
}
