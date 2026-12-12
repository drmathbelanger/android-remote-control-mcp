package com.danielealbano.androidremotecontrolmcp.services.inputmethods

import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * What [InputMethodPickerActivity] did before it closed.
 *
 * @property gotFocus whether its window got the focus.
 * @property requests how many times it asked Android for the picker.
 */
internal data class PickerActivityReport(
    val gotFocus: Boolean,
    val requests: Int,
)

/**
 * One keyboard picker request.
 *
 * @property id the id the picker screen receives, so a report reaches only its own request.
 * @property result completes with the screen's report when it closes, or with null when the request was replaced or
 *   the screen did not start.
 */
internal class PickerRequest(
    val id: Long,
    val result: CompletableDeferred<PickerActivityReport?>,
)

/**
 * Carries the report of [InputMethodPickerActivity] back to [InputMethodControllerImpl.showPicker]. One request is
 * pending at a time: a new one completes the previous with null.
 */
internal object InputMethodPickerSignal {
    private val ids = AtomicLong(0)
    private val pending = AtomicReference<PickerRequest?>(null)

    /** Starts a request. */
    fun begin(): PickerRequest {
        val request = PickerRequest(ids.incrementAndGet(), CompletableDeferred())
        pending.getAndSet(request)?.result?.complete(null)
        return request
    }

    /** Completes the pending request [id] with [report]; a report for another request changes nothing. */
    fun report(
        id: Long,
        report: PickerActivityReport?,
    ) {
        val request = pending.get() ?: return
        if (request.id == id && pending.compareAndSet(request, null)) request.result.complete(report)
    }
}
