package com.danielealbano.androidremotecontrolmcp.services.clipboard

import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * One clipboard read through [ClipboardReadActivity].
 *
 * @property id the id the reading screen receives, so a result reaches only its own request.
 * @property result completes with the screen's read, or with null when the request was replaced.
 */
internal class ClipboardReadRequest(
    val id: Long,
    val result: CompletableDeferred<ClipboardRead?>,
)

/**
 * Carries the read of [ClipboardReadActivity] back to [ForegroundClipboardReader]. One request is pending at a time: a
 * new one completes the previous with null.
 */
internal object ClipboardReadSignal {
    private val ids = AtomicLong(0)
    private val pending = AtomicReference<ClipboardReadRequest?>(null)

    /** Starts a request. */
    fun begin(): ClipboardReadRequest {
        val request = ClipboardReadRequest(ids.incrementAndGet(), CompletableDeferred())
        pending.getAndSet(request)?.result?.complete(null)
        return request
    }

    /** Completes the pending request [id] with [read]; a result for another request changes nothing. */
    fun report(
        id: Long,
        read: ClipboardRead,
    ) {
        val request = pending.get() ?: return
        if (request.id == id && pending.compareAndSet(request, null)) request.result.complete(read)
    }
}
