package com.danielealbano.androidremotecontrolmcp.services.inputmethods

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.inputmethod.InputMethodManager

/**
 * Transparent screen that asks Android for its keyboard picker. Android shows the picker only to the window the input
 * method service has as focused ([InputMethodManager.showInputMethodPicker] is ignored otherwise), and that service
 * learns of the focus only after [onWindowFocusChanged] returns, so the screen asks [REQUEST_DELAY_MS] after it got
 * the focus, then again every [RETRY_MS] until the picker takes the focus ([MAX_ATTEMPTS] tries at most, asking
 * only while it has the focus). Whether the picker appeared is decided by [InputMethodControllerImpl] from the
 * accessibility windows, not here.
 *
 * It closes once: when it gets the focus back after losing it (the picker closed), or [GIVE_UP_AFTER_MS] after it
 * started if it never lost the focus after asking. Leaving the screen closes it through `noHistory`. On closing it
 * reports through [InputMethodPickerSignal] whether it got the focus and how often it asked.
 */
class InputMethodPickerActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var requestId = NO_REQUEST
    private var gotFocus = false
    private var attempts = 0
    private var requests = 0
    private var lostFocusAfterRequest = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestId = intent.getLongExtra(EXTRA_REQUEST_ID, NO_REQUEST)
        handler.postDelayed(::giveUpIfPickerNeverTookFocus, GIVE_UP_AFTER_MS)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (isFinishing) return
        when {
            hasFocus && !gotFocus -> {
                gotFocus = true
                handler.postDelayed(::requestPicker, REQUEST_DELAY_MS)
            }

            !hasFocus && requests > 0 -> {
                lostFocusAfterRequest = true
            }

            hasFocus && lostFocusAfterRequest -> {
                finishOnce()
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        InputMethodPickerSignal.report(requestId, PickerActivityReport(gotFocus, requests))
        super.onDestroy()
    }

    private fun requestPicker() {
        if (isFinishing || lostFocusAfterRequest) return
        attempts++
        if (hasWindowFocus()) {
            requests++
            getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
        }
        if (attempts < MAX_ATTEMPTS) handler.postDelayed(::requestPicker, RETRY_MS)
    }

    private fun giveUpIfPickerNeverTookFocus() {
        if (!lostFocusAfterRequest) finishOnce()
    }

    private fun finishOnce() {
        if (!isFinishing) finish()
    }

    companion object {
        /** The extra carrying the [PickerRequest.id] the screen reports to. */
        const val EXTRA_REQUEST_ID = "com.danielealbano.androidremotecontrolmcp.extra.PICKER_REQUEST_ID"

        /** How long after getting the focus the screen first asks for the picker. */
        const val REQUEST_DELAY_MS = 300L

        /** How long the screen waits for the picker before asking again, while it keeps the focus. */
        const val RETRY_MS = 700L

        /** How many times the screen tries at most (it asks only while it has the focus). */
        const val MAX_ATTEMPTS = 3

        /** How long after starting the screen closes when the picker never took the focus. */
        const val GIVE_UP_AFTER_MS = 4_000L

        private const val NO_REQUEST = -1L
    }
}
