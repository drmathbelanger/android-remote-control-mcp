package com.danielealbano.androidremotecontrolmcp.services.sms

import android.provider.Telephony

/**
 * The message boxes by tool name, with their `Telephony.Sms.TYPE` code, which is also the `Telephony.Mms.MESSAGE_BOX`
 * code for the first five (MMS has no queued box).
 */
enum class SmsBox(
    val key: String,
    val code: Int,
) {
    INBOX("inbox", Telephony.Sms.MESSAGE_TYPE_INBOX),
    SENT("sent", Telephony.Sms.MESSAGE_TYPE_SENT),
    DRAFT("draft", Telephony.Sms.MESSAGE_TYPE_DRAFT),
    OUTBOX("outbox", Telephony.Sms.MESSAGE_TYPE_OUTBOX),
    FAILED("failed", Telephony.Sms.MESSAGE_TYPE_FAILED),
    QUEUED("queued", Telephony.Sms.MESSAGE_TYPE_QUEUED),
    ;

    companion object {
        /** The tool name of [code], or `unknown` for a code Android adds later. */
        fun keyOf(code: Int): String = entries.firstOrNull { it.code == code }?.key ?: "unknown"
    }
}

/** One SMS as read from the provider; [number] is the other party, null when the provider has none. */
data class SmsMessage(
    val smsId: Long,
    val threadId: Long,
    val boxCode: Int,
    val number: String?,
    val dateMillis: Long,
    val dateSentMillis: Long?,
    val read: Boolean,
    val status: Int?,
    val subscriptionId: Int?,
    val body: String?,
)

data class SmsPage(
    val messages: List<SmsMessage>,
    val offset: Int,
    val hasMore: Boolean,
)

/** A conversation: its last message date and snippet, its counts and the numbers of its participants. */
data class SmsThread(
    val threadId: Long,
    val dateMillis: Long,
    val messageCount: Int,
    val unreadCount: Int,
    val snippet: String?,
    val numbers: List<String>,
    val hasAttachment: Boolean,
)

data class SmsThreadPage(
    val threads: List<SmsThread>,
    val offset: Int,
    val hasMore: Boolean,
)

/** The `search_sms` filters; every set filter must match. Dates are epoch milliseconds, [toMillis] excluded. */
data class SmsFilter(
    val number: String? = null,
    val text: String? = null,
    val box: SmsBox? = null,
    val fromMillis: Long? = null,
    val toMillis: Long? = null,
    val unreadOnly: Boolean = false,
    val threadId: Long? = null,
)

/** The `search_mms` filters, as in [SmsFilter]; the provider keeps MMS dates in seconds. */
data class MmsFilter(
    val number: String? = null,
    val box: SmsBox? = null,
    val fromMillis: Long? = null,
    val toMillis: Long? = null,
    val unreadOnly: Boolean = false,
    val threadId: Long? = null,
)

/** One MMS part: its id, content type, name, and its text for a text part. */
data class MmsPart(
    val partId: Long,
    val contentType: String,
    val name: String?,
    val text: String?,
)

/** One MMS: [from] is null for the phone's own messages, [to] lists the To, Cc and Bcc numbers. */
data class MmsMessage(
    val mmsId: Long,
    val threadId: Long,
    val boxCode: Int,
    val dateMillis: Long,
    val dateSentMillis: Long?,
    val read: Boolean,
    val subscriptionId: Int?,
    val from: String?,
    val to: List<String>,
    val subject: String?,
    val parts: List<MmsPart>,
)

data class MmsPage(
    val messages: List<MmsMessage>,
    val offset: Int,
    val hasMore: Boolean,
)

/** An active SIM as the SMS tools name it: [subscriptionId] is the `account_id` of the calls tools. */
data class SmsSim(
    val subscriptionId: Int,
    val simSlot: Int,
    val displayName: String?,
    val carrierName: String?,
    val defaultForSms: Boolean,
)

/** Who the default SMS app is, what this app may do, and the SIMs (null without `READ_PHONE_STATE`). */
data class SmsAppStatus(
    val defaultSmsPackage: String?,
    val isDefault: Boolean,
    val roleAvailable: Boolean,
    val permissions: Map<String, Boolean>,
    val sims: List<SmsSim>?,
)

/** An SMS to send: one message to each of [recipients] (normalized numbers), from [subscriptionId] when set. */
data class SmsSendRequest(
    val recipients: List<String>,
    val text: String,
    val subscriptionId: Int?,
    val timeoutMs: Long,
)

/** One MMS attachment: its bytes, MIME type and file name. */
class MmsAttachment(
    val bytes: ByteArray,
    val contentType: String,
    val name: String,
)

/** An MMS to send to every one of [recipients] at once (one group message). */
class MmsSendRequest(
    val recipients: List<String>,
    val subject: String?,
    val text: String?,
    val attachments: List<MmsAttachment>,
    val subscriptionId: Int?,
    val timeoutMs: Long,
)

/** What Android reported for one recipient: `sent`, `failed` (with [errorCode] and [error]) or `timeout`. */
data class SmsDelivery(
    val number: String,
    val status: String,
    val parts: Int,
    val errorCode: Int?,
    val error: String?,
)

data class SmsSendResult(
    val subscriptionId: Int,
    val deliveries: List<SmsDelivery>,
)

/** `wait_for_sms`' filter: the sender (loosely matched) and a pattern found in the text, each optional. */
class IncomingSmsFilter(
    val from: String?,
    val pattern: Regex?,
) {
    fun matches(sms: IncomingSms): Boolean =
        (from == null || sms.number?.let { SmsNumbers.matches(it, from) } == true) &&
            (pattern == null || pattern.containsMatchIn(sms.body))
}

/** An SMS as it arrived: the sender, the whole text (all its parts), when it was sent and the SIM it came on. */
data class IncomingSms(
    val number: String?,
    val body: String,
    val dateMillis: Long,
    val subscriptionId: Int?,
)
