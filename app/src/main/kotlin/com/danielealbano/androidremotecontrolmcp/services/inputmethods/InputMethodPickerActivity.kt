package com.danielealbano.androidremotecontrolmcp.services.inputmethods

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.inputmethod.InputMethodManager

/**
 * Transparent screen that opens Android's keyboard picker. Android shows the picker only when the focused window asks
 * for it ([InputMethodManager.showInputMethodPicker] is ignored for an app in the background), so this activity takes
 * the focus, asks once, reports through [InputMethodPickerSignal] whether the picker took the focus, and finishes when
 * the picker closes (it gets the focus back), when it leaves the screen, or when the picker did not appear in
 * [NOT_SHOWN_AFTER_MS].
 */
class InputMethodPickerActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var requested = false
    private var pickerShown = false

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        when {
            hasFocus && !requested -> requestPicker()
            !hasFocus && requested && !pickerShown -> markShown()
            hasFocus && pickerShown -> finish()
        }
    }

    override fun onStop() {
        super.onStop()
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        InputMethodPickerSignal.report(pickerShown)
        super.onDestroy()
    }

    private fun requestPicker() {
        requested = true
        getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
        handler.postDelayed(::finishIfNotShown, NOT_SHOWN_AFTER_MS)
    }

    private fun markShown() {
        pickerShown = true
        InputMethodPickerSignal.report(true)
    }

    private fun finishIfNotShown() {
        if (!pickerShown) finish()
    }

    companion object {
        /** How long the picker has to take the focus once asked for. */
        const val NOT_SHOWN_AFTER_MS = 2_000L
    }
}
