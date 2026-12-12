package com.danielealbano.androidremotecontrolmcp.services.clipboard

import android.content.Context
import android.content.Intent
import com.danielealbano.androidremotecontrolmcp.utils.Logger
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * [ClipboardReader] that reads directly first; when that gives no text (an empty clipboard, or Android refusing an
 * app that is not in focus, which look the same), it reads again from [ClipboardReadActivity], which has the window
 * focus. A null text from that screen is an empty clipboard; a screen that never got the focus is a refusal.
 */
class ForegroundClipboardReader
    @Inject
    constructor() : ClipboardReader {
        override suspend fun read(context: Context): ClipboardRead {
            val direct = readSafely(context)
            return if (direct is ClipboardRead.Text && direct.text == null) readInForeground(context) else direct
        }

        private fun readSafely(context: Context): ClipboardRead =
            runCatching { readClipboardText(context) }.getOrElse { ClipboardRead.Failed("${it.message}") }

        private suspend fun readInForeground(context: Context): ClipboardRead {
            val request = ClipboardReadSignal.begin()
            val intent = Intent(context, ClipboardReadActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            intent.putExtra(ClipboardReadActivity.EXTRA_REQUEST_ID, request.id)
            val started =
                runCatching { context.startActivity(intent) }
                    .onFailure { Logger.w(TAG, "The clipboard reading screen did not start", it) }
                    .isSuccess
            if (!started) ClipboardReadSignal.report(request.id, ClipboardRead.Failed(NOT_STARTED))
            return withTimeoutOrNull(READ_TIMEOUT_MS) { request.result.await() }
                ?: ClipboardRead.Failed(ClipboardReadActivity.NO_FOCUS)
        }

        companion object {
            private const val TAG = "MCP:Clipboard"

            /** How long the reading screen has to start, get the focus and read. */
            const val READ_TIMEOUT_MS = 4_000L

            /** The failure when Android does not start the reading screen. */
            const val NOT_STARTED = "Android did not start the app's clipboard reading screen"
        }
    }
