package com.danielealbano.androidremotecontrolmcp.services.display

import android.app.Activity
import android.app.KeyguardManager
import android.os.Bundle

/**
 * Transparent trampoline that asks Android to dismiss the lock screen: [KeyguardManager.requestDismissKeyguard] needs
 * an activity shown over the lock screen, which a service does not have. It reports the outcome to
 * [KeyguardDismissRequests] under the request id it was started with, then finishes. Not exported.
 */
class DismissKeyguardActivity : Activity() {
    private var requestId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestId = intent.getStringExtra(EXTRA_REQUEST_ID)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, Callback())
    }

    override fun onDestroy() {
        // A request still pending when the activity goes (the user left the prompt) is cancelled
        KeyguardDismissRequests.complete(requestId, KeyguardDismissOutcome.CANCELLED)
        super.onDestroy()
    }

    private fun finishWith(outcome: KeyguardDismissOutcome) {
        KeyguardDismissRequests.complete(requestId, outcome)
        finish()
    }

    private inner class Callback : KeyguardManager.KeyguardDismissCallback() {
        override fun onDismissSucceeded() = finishWith(KeyguardDismissOutcome.SUCCEEDED)

        override fun onDismissCancelled() = finishWith(KeyguardDismissOutcome.CANCELLED)

        override fun onDismissError() = finishWith(KeyguardDismissOutcome.ERROR)
    }

    companion object {
        /** The [KeyguardDismissRequests] id the activity reports to. */
        const val EXTRA_REQUEST_ID = "com.danielealbano.androidremotecontrolmcp.extra.KEYGUARD_REQUEST_ID"
    }
}
