package com.danielealbano.androidremotecontrolmcp.services.display

import kotlinx.coroutines.CompletableDeferred
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The pending lock-screen dismissals, by request id: [KeyguardControllerImpl] creates one before starting
 * [DismissKeyguardActivity], which completes it from the [android.app.KeyguardManager.KeyguardDismissCallback].
 * Process-wide, since the activity is created by Android and cannot be injected.
 */
object KeyguardDismissRequests {
    private val pending = ConcurrentHashMap<String, CompletableDeferred<KeyguardDismissOutcome>>()

    /** Creates a pending request and returns its id. */
    fun create(): String {
        val id = UUID.randomUUID().toString()
        pending[id] = CompletableDeferred()
        return id
    }

    /** Completes the request [id] with [outcome]; a request already completed or forgotten is left alone. */
    fun complete(
        id: String?,
        outcome: KeyguardDismissOutcome,
    ) {
        id?.let { pending[it]?.complete(outcome) }
    }

    /** The outcome of the request [id], waited for by the caller, or null when the request is unknown. */
    fun outcome(id: String): CompletableDeferred<KeyguardDismissOutcome>? = pending[id]

    /** Forgets the request [id]. */
    fun forget(id: String) {
        pending.remove(id)
    }
}
