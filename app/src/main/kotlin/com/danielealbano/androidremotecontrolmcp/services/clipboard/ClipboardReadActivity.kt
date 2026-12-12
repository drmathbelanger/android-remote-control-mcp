package com.danielealbano.androidremotecontrolmcp.services.clipboard

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/**
 * Transparent screen that reads the clipboard while it has the window focus. From Android 10 the clipboard service
 * lets only the focused app (or the default keyboard) read the clipboard, and on Android 17 it refuses the
 * accessibility service too ("application is not in focus"), answering as if the clipboard were empty. The screen
 * reads [READ_DELAY_MS] after it got the focus, reports through [ClipboardReadSignal] and closes; when it does not get
 * the focus within [GIVE_UP_AFTER_MS], it reports a refusal instead. Leaving the screen closes it through `noHistory`.
 */
class ClipboardReadActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var requestId = NO_REQUEST
    private var reported = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestId = intent.getLongExtra(EXTRA_REQUEST_ID, NO_REQUEST)
        handler.postDelayed(::giveUp, GIVE_UP_AFTER_MS)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !reported && !isFinishing) handler.postDelayed(::readWhileFocused, READ_DELAY_MS)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        reportOnce(ClipboardRead.Failed(NO_FOCUS))
        super.onDestroy()
    }

    private fun readWhileFocused() {
        if (reported || isFinishing || !hasWindowFocus()) return
        val read = runCatching { readClipboardText(this) }.getOrElse { ClipboardRead.Failed("${it.message}") }
        reportOnce(read)
        finishOnce()
    }

    private fun giveUp() {
        reportOnce(ClipboardRead.Failed(NO_FOCUS))
        finishOnce()
    }

    private fun reportOnce(read: ClipboardRead) {
        if (reported) return
        reported = true
        ClipboardReadSignal.report(requestId, read)
    }

    private fun finishOnce() {
        if (!isFinishing) finish()
    }

    companion object {
        /** The extra carrying the [ClipboardReadRequest.id] the screen reports to. */
        const val EXTRA_REQUEST_ID = "com.danielealbano.androidremotecontrolmcp.extra.CLIPBOARD_REQUEST_ID"

        /** How long after getting the focus the screen reads. */
        const val READ_DELAY_MS = 100L

        /** How long after starting the screen reports a refusal when it never got the focus. */
        const val GIVE_UP_AFTER_MS = 3_000L

        /** The refusal reported when the screen could not read while focused. */
        const val NO_FOCUS =
            "Android refused the read: it lets only the app in focus read the clipboard, and the app's reading " +
                "screen did not get the focus in time (the screen must be on and unlocked)"

        private const val NO_REQUEST = -1L
    }
}
