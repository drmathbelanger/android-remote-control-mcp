package com.danielealbano.androidremotecontrolmcp.services.display

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.util.Log
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * Transparent trampoline that shows Android's screen-capture consent dialog (a service cannot ask for it), then hands
 * the answer to [ScreenRecordingService], which starts recording, or reports the refusal to [ScreenRecordingSession].
 * Not exported.
 */
class ScreenRecordingConsentActivity : Activity() {
    /** How the activity reaches the singleton session (an [Activity] cannot be injected by Hilt). */
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface SessionEntryPoint {
        fun screenRecordingSession(): ScreenRecordingSession
    }

    private val session: ScreenRecordingSession
        get() =
            EntryPointAccessors
                .fromApplication(applicationContext, SessionEntryPoint::class.java)
                .screenRecordingSession()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val manager = getSystemService(MediaProjectionManager::class.java)
        try {
            startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_CONSENT)
        } catch (e: ActivityNotFoundException) {
            Log.e(TAG, "No screen capture consent dialog on this device", e)
            session.failed("This device has no screen capture consent dialog")
            finish()
        }
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CONSENT) {
            if (resultCode == RESULT_OK && data != null) {
                startForegroundService(ScreenRecordingService.startIntent(this, resultCode, data))
            } else {
                session.failed("Android's screen capture consent was refused or dismissed")
            }
        }
        finish()
    }

    private companion object {
        const val TAG = "MCP:ScreenRecConsent"
        const val REQUEST_CONSENT = 1
    }
}
