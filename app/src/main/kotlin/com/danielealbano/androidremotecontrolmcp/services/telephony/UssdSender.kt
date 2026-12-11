package com.danielealbano.androidremotecontrolmcp.services.telephony

/** The longest wait for a USSD answer. */
const val USSD_TIMEOUT_MS = 30_000L

/** How a USSD request ended. */
sealed interface UssdReply {
    /** The network answered with [text], carrier text never trusted. */
    data class Answer(
        val text: String,
    ) : UssdReply

    /** Android or the network refused the request with a `TelephonyManager.USSD_*` [code]. */
    data class Failed(
        val code: Int,
    ) : UssdReply

    /** No answer within [USSD_TIMEOUT_MS]: the request may still be pending on the network. */
    data object TimedOut : UssdReply
}

/**
 * Sends USSD requests through `TelephonyManager.sendUssdRequest`, one at a time (Android refuses a second request
 * while one is pending). A missing `CALL_PHONE` throws
 * [com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.PermissionDenied].
 */
interface UssdSender {
    /** Sends [code] on the SIM [subscriptionId] (the default SIM when null) and waits for its answer. */
    suspend fun send(
        code: String,
        subscriptionId: Int?,
    ): UssdReply
}
