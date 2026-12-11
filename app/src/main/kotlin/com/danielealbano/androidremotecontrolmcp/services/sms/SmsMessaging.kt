package com.danielealbano.androidremotecontrolmcp.services.sms

import android.app.Activity
import android.telephony.SmsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sending and receiving SMS and MMS through the SIMs. Every call returns a [Result] whose failure is an [SmsError].
 * The sends take the keyed tool's `markStarted` (see [com.danielealbano.androidremotecontrolmcp.mcp.IdempotencyStore]),
 * called right before Android is asked to send: when it returns false nothing is sent.
 */
interface SmsMessaging {
    suspend fun sendSms(
        request: SmsSendRequest,
        markStarted: () -> Boolean,
    ): Result<SmsSendResult>

    suspend fun sendMms(
        request: MmsSendRequest,
        markStarted: () -> Boolean,
    ): Result<SmsSendResult>

    /** The first SMS matching [filter] that arrives within [timeoutMs], or null. */
    suspend fun waitForSms(
        filter: IncomingSmsFilter,
        timeoutMs: Long,
    ): Result<IncomingSms?>
}

/**
 * [SmsMessaging] over the radio platform. A send picks the SIM, hands every message to Android at once, then waits up
 * to the request's timeout for Android's result of each part; a wait registers its receiver for the call only.
 */
@Singleton
class SmsMessagingImpl
    @Inject
    constructor(
        private val device: SmsDevicePlatform,
        private val radio: SmsRadioPlatform,
    ) : SmsMessaging {
        override suspend fun sendSms(
            request: SmsSendRequest,
            markStarted: () -> Boolean,
        ): Result<SmsSendResult> =
            smsAction {
                requireGranted(device, "SEND_SMS")
                val subscriptionId = subscriptionFor(request.subscriptionId)
                val parts = radio.divideMessage(subscriptionId, request.text)
                if (parts.isEmpty()) smsFailure(SmsError.Refused(null))
                if (!markStarted()) throw CancellationException("The SMS was cancelled before it was sent")
                val pending = request.recipients.map { PendingDelivery(it, parts.size, SMS_ERRORS) }
                val handles = ArrayList<AutoCloseable>()
                try {
                    pending.forEach { delivery ->
                        sendOrRefuse(delivery) {
                            radio.sendText(subscriptionId, delivery.number, parts, delivery::report)
                        }?.let(handles::add)
                    }
                    withTimeoutOrNull(request.timeoutMs) { pending.forEach { it.await() } }
                } finally {
                    handles.forEach { it.close() }
                }
                SmsSendResult(subscriptionId, pending.map { it.result() })
            }

        override suspend fun sendMms(
            request: MmsSendRequest,
            markStarted: () -> Boolean,
        ): Result<SmsSendResult> =
            smsAction {
                requireGranted(device, "SEND_SMS")
                val subscriptionId = subscriptionFor(request.subscriptionId)
                val pdu = MmsPduComposer.compose(request, transactionId())
                val limit = radio.mmsMaxSize(subscriptionId)
                if (pdu.size > limit) smsFailure(SmsError.TooLarge(pdu.size, limit))
                if (!markStarted()) throw CancellationException("The MMS was cancelled before it was sent")
                // One group message: every recipient gets its single result
                val delivery = PendingDelivery(request.recipients.first(), 1, MMS_ERRORS)
                val handle = radio.sendMms(subscriptionId, pdu) { code -> delivery.report(0, code) }
                try {
                    withTimeoutOrNull(request.timeoutMs) { delivery.await() }
                } finally {
                    handle.close()
                }
                val result = delivery.result()
                SmsSendResult(subscriptionId, request.recipients.map { result.copy(number = it) })
            }

        override suspend fun waitForSms(
            filter: IncomingSmsFilter,
            timeoutMs: Long,
        ): Result<IncomingSms?> =
            smsAction {
                requireGranted(device, "RECEIVE_SMS")
                val found = CompletableDeferred<IncomingSms>()
                val handle = radio.registerIncoming { sms -> if (filter.matches(sms)) found.complete(sms) }
                try {
                    withTimeoutOrNull(timeoutMs) { found.await() }
                } finally {
                    handle.close()
                }
            }

        /**
         * The SIM to send from: [requested] when it is active (checked with `READ_PHONE_STATE`), else the default SMS
         * SIM, else the only active SIM.
         */
        private suspend fun subscriptionFor(requested: Int?): Int {
            val sims = if (device.isGranted(fullName("READ_PHONE_STATE"))) device.sims() else null
            val default = device.defaultSmsSubscriptionId()
            return when {
                requested != null && sims != null && sims.none { it.subscriptionId == requested } -> {
                    smsFailure(SmsError.SimNotFound())
                }

                requested != null -> {
                    requested
                }

                default >= 0 && default != Int.MAX_VALUE -> {
                    default
                }

                sims != null && sims.size == 1 -> {
                    sims.single().subscriptionId
                }

                sims?.isEmpty() == true -> {
                    smsFailure(SmsError.NoSim())
                }

                else -> {
                    smsFailure(SmsError.SimChoiceNeeded())
                }
            }
        }

        /** [send], or null with [delivery] marked refused when Android refuses to take the message. */
        private inline fun sendOrRefuse(
            delivery: PendingDelivery,
            send: () -> AutoCloseable,
        ): AutoCloseable? =
            try {
                send()
            } catch (_: IllegalArgumentException) {
                delivery.refuse()
                null
            } catch (_: IllegalStateException) {
                delivery.refuse()
                null
            } catch (_: SecurityException) {
                delivery.refuse()
                null
            } catch (_: UnsupportedOperationException) {
                delivery.refuse()
                null
            }

        private fun transactionId(): String {
            val random = UUID.randomUUID().toString().replace("-", "")
            return "T" + random.take(TRANSACTION_ID_LENGTH)
        }

        private companion object {
            const val TRANSACTION_ID_LENGTH = 16

            // The SmsManager.RESULT_ERROR_* and RESULT_* codes of a text part, by name
            val SMS_ERRORS =
                mapOf(
                    SmsManager.RESULT_ERROR_GENERIC_FAILURE to "generic_failure",
                    SmsManager.RESULT_ERROR_RADIO_OFF to "radio_off",
                    SmsManager.RESULT_ERROR_NULL_PDU to "null_pdu",
                    SmsManager.RESULT_ERROR_NO_SERVICE to "no_service",
                    SmsManager.RESULT_ERROR_LIMIT_EXCEEDED to "limit_exceeded",
                    SmsManager.RESULT_ERROR_FDN_CHECK_FAILURE to "fdn_check_failure",
                    SmsManager.RESULT_ERROR_SHORT_CODE_NOT_ALLOWED to "short_code_not_allowed",
                    SmsManager.RESULT_ERROR_SHORT_CODE_NEVER_ALLOWED to "short_code_never_allowed",
                    SmsManager.RESULT_RADIO_NOT_AVAILABLE to "radio_not_available",
                    SmsManager.RESULT_NETWORK_REJECT to "network_reject",
                )

            // The SmsManager.MMS_ERROR_* codes, by name
            val MMS_ERRORS =
                mapOf(
                    SmsManager.MMS_ERROR_UNSPECIFIED to "unspecified",
                    SmsManager.MMS_ERROR_INVALID_APN to "invalid_apn",
                    SmsManager.MMS_ERROR_UNABLE_CONNECT_MMS to "unable_connect_mms",
                    SmsManager.MMS_ERROR_HTTP_FAILURE to "http_failure",
                    SmsManager.MMS_ERROR_IO_ERROR to "io_error",
                    SmsManager.MMS_ERROR_RETRY to "retry",
                    SmsManager.MMS_ERROR_CONFIGURATION_ERROR to "configuration_error",
                    SmsManager.MMS_ERROR_NO_DATA_NETWORK to "no_data_network",
                    SmsManager.MMS_ERROR_INVALID_SUBSCRIPTION_ID to "invalid_subscription_id",
                    SmsManager.MMS_ERROR_INACTIVE_SUBSCRIPTION to "inactive_subscription",
                    SmsManager.MMS_ERROR_DATA_DISABLED to "data_disabled",
                )
        }
    }

/**
 * The result of one message as Android reports it, part by part: `sent` once every part reported success, `failed`
 * at the first part that did not (the first failure's code named through [errors]) or when Android refused to take
 * the message (`refused`, no code), `timeout` while parts are still unreported. Android reports on the main thread
 * while the send awaits on another: the state is guarded.
 */
internal class PendingDelivery(
    val number: String,
    private val partCount: Int,
    private val errors: Map<Int, String>,
) {
    private val lock = Any()
    private val codes = arrayOfNulls<Int>(partCount)
    private val done = CompletableDeferred<Unit>()
    private var refused = false

    fun refuse() {
        synchronized(lock) { refused = true }
        done.complete(Unit)
    }

    fun report(
        partIndex: Int,
        resultCode: Int,
    ) {
        val complete =
            synchronized(lock) {
                if (partIndex in codes.indices && codes[partIndex] == null) codes[partIndex] = resultCode
                codes.all { it != null } || codes.any { it != null && it != Activity.RESULT_OK }
            }
        if (complete) done.complete(Unit)
    }

    suspend fun await() {
        done.await()
    }

    fun result(): SmsDelivery {
        val (snapshot, wasRefused) = synchronized(lock) { codes.toList() to refused }
        val failure = snapshot.firstOrNull { it != null && it != Activity.RESULT_OK }
        val status =
            when {
                wasRefused || failure != null -> "failed"
                snapshot.all { it == Activity.RESULT_OK } -> "sent"
                else -> "timeout"
            }
        val error = if (wasRefused) "refused" else failure?.let { errors[it] ?: "error_$it" }
        return SmsDelivery(number, status, partCount, failure, error)
    }
}
