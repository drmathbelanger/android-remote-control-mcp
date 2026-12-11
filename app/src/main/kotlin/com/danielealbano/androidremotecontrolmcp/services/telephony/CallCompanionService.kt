package com.danielealbano.androidremotecontrolmcp.services.telephony

import android.telecom.Call
import android.telecom.InCallService

/**
 * The non-UI `InCallService` Telecom binds as a call companion while calls exist, once the app may manage ongoing
 * calls. It only records the bound service and its calls in [CallCompanionRegistry]; it shows nothing and never acts
 * on a call by itself.
 */
class CallCompanionService : InCallService() {
    override fun onCallAdded(call: Call) {
        CallCompanionRegistry.add(this, call)
    }

    override fun onCallRemoved(call: Call) {
        CallCompanionRegistry.remove(call)
    }

    override fun onDestroy() {
        CallCompanionRegistry.detach(this)
        super.onDestroy()
    }
}

/** The bound [CallCompanionService] and its calls, shared with [TelecomCallCompanion]; every access is locked. */
internal object CallCompanionRegistry {
    private val lock = Any()
    private var service: CallCompanionService? = null
    private val calls = ArrayList<Call>()

    fun add(
        bound: CallCompanionService,
        call: Call,
    ) {
        synchronized(lock) {
            if (service !== bound) calls.clear()
            service = bound
            calls += call
        }
    }

    fun remove(call: Call) {
        synchronized(lock) { calls -= call }
    }

    fun detach(bound: CallCompanionService) {
        synchronized(lock) {
            if (service === bound) {
                service = null
                calls.clear()
            }
        }
    }

    /** The bound service, or null. */
    fun service(): CallCompanionService? = synchronized(lock) { service }

    /** The single top-level call in the active state (a conference, not its parts), or null when none or several. */
    fun activeCall(): Call? =
        synchronized(lock) {
            calls.singleOrNull { it.parent == null && it.details.state == Call.STATE_ACTIVE }
        }
}
