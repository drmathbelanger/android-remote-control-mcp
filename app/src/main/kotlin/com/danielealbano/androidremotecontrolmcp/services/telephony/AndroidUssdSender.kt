package com.danielealbano.androidremotecontrolmcp.services.telephony

import android.Manifest
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.telephony.TelephonyManager
import androidx.annotation.RequiresPermission
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * [UssdSender] over `TelephonyManager.sendUssdRequest`, whose callback runs on the main looper. The mutex keeps one
 * request in flight per process, the timeout bounds the wait, and a callback arriving after the timeout is dropped.
 */
@Singleton
class AndroidUssdSender
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : UssdSender {
        private val mutex = Mutex()

        @RequiresPermission(Manifest.permission.CALL_PHONE)
        override suspend fun send(
            code: String,
            subscriptionId: Int?,
        ): UssdReply =
            mutex.withLock {
                val base = context.getSystemService(TelephonyManager::class.java)
                val manager = subscriptionId?.let { base.createForSubscriptionId(it) } ?: base
                withTimeoutOrNull(USSD_TIMEOUT_MS) { request(manager, code) } ?: UssdReply.TimedOut
            }

        @RequiresPermission(Manifest.permission.CALL_PHONE)
        private suspend fun request(
            manager: TelephonyManager,
            code: String,
        ): UssdReply =
            suspendCancellableCoroutine { continuation ->
                try {
                    manager.sendUssdRequest(code, ReplyCallback(continuation), Handler(Looper.getMainLooper()))
                } catch (e: SecurityException) {
                    continuation.resumeWithException(
                        TelephonyAccess.missingPermission(context.packageName, Manifest.permission.CALL_PHONE, e),
                    )
                }
            }
    }

/** Resumes [continuation] once with the answer or the failure; later or cancelled answers are dropped. */
private class ReplyCallback(
    private val continuation: CancellableContinuation<UssdReply>,
) : TelephonyManager.UssdResponseCallback() {
    override fun onReceiveUssdResponse(
        telephonyManager: TelephonyManager,
        request: String,
        response: CharSequence?,
    ) {
        if (continuation.isActive) continuation.resume(UssdReply.Answer(response?.toString().orEmpty()))
    }

    override fun onReceiveUssdResponseFailed(
        telephonyManager: TelephonyManager,
        request: String,
        failureCode: Int,
    ) {
        if (continuation.isActive) continuation.resume(UssdReply.Failed(failureCode))
    }
}
