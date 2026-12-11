package com.danielealbano.androidremotecontrolmcp.services.display

/** How a lock-screen dismissal requested with [KeyguardController.requestDismiss] ended. */
enum class KeyguardDismissOutcome {
    /** The lock screen is gone. */
    SUCCEEDED,

    /** The dismissal was cancelled (for example the user backed out of the credential prompt). */
    CANCELLED,

    /** Android reported an error, or refused the dismissal. */
    ERROR,

    /** No answer came within the time allowed: a credential prompt is probably waiting. */
    TIMED_OUT,
}

/** Locks the screen and asks Android to dismiss the lock screen. */
interface KeyguardController {
    /**
     * Locks the screen with the accessibility service's lock-screen global action.
     *
     * @return a failure with an [IllegalStateException] whose message says "not available" when the accessibility
     *   service is not connected, or another failure when Android refused the action.
     */
    fun lockScreen(): Result<Unit>

    /**
     * Starts the transparent activity that asks Android to dismiss the lock screen. On a secure lock screen Android
     * shows its credential prompt (the PIN pad) instead, unless a trust agent keeps the device unlocked.
     *
     * @return the request id to pass to [awaitDismiss], or null when the activity could not be started.
     */
    fun requestDismiss(): String?

    /** Waits up to [timeoutMs] for the outcome of the request [requestId], then forgets the request. */
    suspend fun awaitDismiss(
        requestId: String,
        timeoutMs: Long,
    ): KeyguardDismissOutcome
}
