package com.danielealbano.androidremotecontrolmcp.services.inputmethods

import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.atomic.AtomicReference

/**
 * Carries the outcome of one keyboard picker request from [InputMethodPickerActivity] back to
 * [InputMethodControllerImpl.showPicker]. A new request replaces an unanswered one, which then reads as not shown.
 */
internal object InputMethodPickerSignal {
    private val pending = AtomicReference<CompletableDeferred<Boolean>?>(null)

    /** Starts a request; its result completes with the outcome [report] gives. */
    fun begin(): CompletableDeferred<Boolean> {
        val request = CompletableDeferred<Boolean>()
        pending.getAndSet(request)?.complete(false)
        return request
    }

    /** Completes the pending request, if any, with [shown]; later reports for the same request change nothing. */
    fun report(shown: Boolean) {
        pending.getAndSet(null)?.complete(shown)
    }
}
