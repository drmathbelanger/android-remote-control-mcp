package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.provider.Telephony
import com.danielealbano.androidremotecontrolmcp.data.model.CallContact
import com.danielealbano.androidremotecontrolmcp.data.model.CallParty
import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyToolGate
import com.danielealbano.androidremotecontrolmcp.services.calls.CallPartyResolver
import com.danielealbano.androidremotecontrolmcp.services.sms.IncomingSms
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsBox
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsMessage
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsPage
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsThreadPage
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.time.Instant

/** The free texts of the SMS results, as Privacy Mode detects them (their detection context). */
internal const val SMS_MESSAGE_FIELD = "message"
internal const val SMS_SUBJECT_FIELD = "subject"

/**
 * Privacy Mode as it applies to one SMS result: numbers and contact names through the [CallPartyResolver] (numbers
 * are phone numbers, names follow the contacts rule), message texts and subjects as free text in one batch. With
 * Privacy Mode off ([enabled] false) nothing is detected or sent to the gate.
 */
internal class SmsPrivacy(
    private val resolver: CallPartyResolver,
    private val gate: PrivacyToolGate,
    private val enabled: Boolean,
) {
    suspend fun parties(numbers: List<String?>): List<CallParty> = resolver.resolve(numbers, omitModelNames = false)

    suspend fun texts(
        values: List<String?>,
        field: String,
    ): List<String?> {
        val batch = ContactPrivacyBatch(enabled)
        val slots = values.map { batch.register(it, ContactValuePrivacy(textField = field)) }
        batch.resolve(gate)
        return slots.map { it() }
    }
}

/** The JSON of the SMS reads and of `wait_for_sms`; dates are ISO-8601 in UTC. */
internal object SmsToolJson {
    suspend fun threads(
        page: SmsThreadPage,
        privacy: SmsPrivacy,
    ): JsonObject {
        val parties = privacy.parties(page.threads.flatMap { it.numbers })
        val snippets = privacy.texts(page.threads.map { it.snippet }, SMS_MESSAGE_FIELD)
        var next = 0
        return buildJsonObject {
            putJsonArray("threads") {
                page.threads.forEachIndexed { index, thread ->
                    val own = parties.subList(next, next + thread.numbers.size)
                    next += thread.numbers.size
                    addJsonObject {
                        put("thread_id", thread.threadId)
                        put("date", smsIsoOf(thread.dateMillis))
                        put("message_count", thread.messageCount)
                        put("unread_count", thread.unreadCount)
                        put("snippet", snippets[index])
                        putJsonArray("participants") { own.forEach { add(smsPartyJson(it)) } }
                        put("has_attachment", thread.hasAttachment)
                    }
                }
            }
            put("offset", page.offset)
            put("has_more", page.hasMore)
        }
    }

    suspend fun smsPage(
        page: SmsPage,
        privacy: SmsPrivacy,
    ): JsonObject {
        val messages = smsObjects(page.messages, privacy)
        return buildJsonObject {
            putJsonArray("messages") { messages.forEach { add(it) } }
            put("offset", page.offset)
            put("has_more", page.hasMore)
        }
    }

    suspend fun sms(
        message: SmsMessage,
        privacy: SmsPrivacy,
    ): JsonObject = smsObjects(listOf(message), privacy).single()

    suspend fun incoming(
        sms: IncomingSms?,
        privacy: SmsPrivacy,
    ): JsonObject {
        if (sms == null) return buildJsonObject { put("received", false) }
        val party = privacy.parties(listOf(sms.number)).single()
        val body = privacy.texts(listOf(sms.body), SMS_MESSAGE_FIELD).single()
        return buildJsonObject {
            put("received", true)
            put(
                "message",
                buildJsonObject {
                    put("number", party.number)
                    put("contact", smsContactJson(party.contact))
                    put("body", body)
                    put("date", smsIsoOf(sms.dateMillis))
                    put("subscription_id", sms.subscriptionId)
                },
            )
        }
    }

    private suspend fun smsObjects(
        messages: List<SmsMessage>,
        privacy: SmsPrivacy,
    ): List<JsonObject> {
        val parties = privacy.parties(messages.map { it.number })
        val bodies = privacy.texts(messages.map { it.body }, SMS_MESSAGE_FIELD)
        return messages.mapIndexed { index, message ->
            buildJsonObject {
                put("sms_id", message.smsId)
                put("thread_id", message.threadId)
                put("box", SmsBox.keyOf(message.boxCode))
                put("number", parties[index].number)
                put("contact", smsContactJson(parties[index].contact))
                put("date", smsIsoOf(message.dateMillis))
                put("date_sent", message.dateSentMillis?.let(::smsIsoOf))
                put("read", message.read)
                put("status", statusOf(message.status))
                put("subscription_id", message.subscriptionId)
                put("body", bodies[index])
            }
        }
    }

    private fun statusOf(status: Int?): String =
        when (status) {
            null, Telephony.Sms.STATUS_NONE -> "none"
            Telephony.Sms.STATUS_COMPLETE -> "complete"
            Telephony.Sms.STATUS_PENDING -> "pending"
            Telephony.Sms.STATUS_FAILED -> "failed"
            else -> "unknown"
        }
}

/** A message party: its number and its contact. */
internal fun smsPartyJson(party: CallParty): JsonObject =
    buildJsonObject {
        put("number", party.number)
        put("contact", smsContactJson(party.contact))
    }

internal fun smsContactJson(contact: CallContact?): JsonElement =
    contact?.let {
        buildJsonObject {
            put("contact_id", it.contactId)
            put("display_name", it.displayName)
        }
    } ?: JsonNull

internal fun smsIsoOf(millis: Long): String = Instant.ofEpochMilli(millis).toString()
