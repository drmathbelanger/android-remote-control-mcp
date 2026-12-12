package com.danielealbano.androidremotecontrolmcp.services.mediaroute

import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** The outcome of the answer of the trampoline activity: [shown], or null when it never answered. */
internal fun outputSwitcherOutcome(shown: Boolean?): OutputSwitcherOutcome =
    when (shown) {
        true -> OutputSwitcherOutcome.SHOWN
        false -> OutputSwitcherOutcome.REFUSED
        null -> OutputSwitcherOutcome.NOT_STARTED
    }

/**
 * A request to show the output switcher, waiting for [OutputSwitcherTrampolineActivity] to answer it.
 *
 * @property id What the activity is started with, to answer this request.
 * @property shown Completes with whether Android showed the output switcher.
 */
internal class OutputSwitcherRequest(
    val id: Int,
    val shown: CompletableDeferred<Boolean>,
)

/**
 * The output switcher requests in flight. The tool registers one and starts the trampoline activity with its id; the
 * activity, once in the foreground, answers it. An answer to a request no longer waited for (timed out) is dropped.
 */
internal object OutputSwitcherRequests {
    /** The id of an activity started without a request. */
    const val NO_REQUEST = -1

    private val nextId = AtomicInteger(0)
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<Boolean>>()

    /** A new request, waited for until [remove]. */
    fun register(): OutputSwitcherRequest {
        val request = OutputSwitcherRequest(nextId.incrementAndGet(), CompletableDeferred())
        pending[request.id] = request.shown
        return request
    }

    /** Answers the request [id] with [shown]; nothing happens when no one waits for it. */
    fun complete(
        id: Int,
        shown: Boolean,
    ) {
        pending.remove(id)?.complete(shown)
    }

    /** Stops waiting for the request [id]. */
    fun remove(id: Int) {
        pending.remove(id)
    }
}
