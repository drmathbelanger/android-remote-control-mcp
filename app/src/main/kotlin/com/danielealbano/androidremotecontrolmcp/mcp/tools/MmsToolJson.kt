package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.sms.MmsMessage
import com.danielealbano.androidremotecontrolmcp.services.sms.MmsPage
import com.danielealbano.androidremotecontrolmcp.services.sms.MmsPart
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsBox
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** A part's name, as Privacy Mode detects it (a file name can carry a person's name). */
private const val PART_NAME_FIELD = "file name"

/** The JSON of the MMS reads: the parties, subject and text after Privacy Mode, each part with its extra fields. */
internal object MmsToolJson {
    suspend fun mmsPage(
        page: MmsPage,
        privacy: SmsPrivacy,
    ): JsonObject {
        val messages = mmsObjects(page.messages, privacy) { JsonObject(emptyMap()) }
        return buildJsonObject {
            putJsonArray("messages") { messages.forEach { add(it) } }
            put("offset", page.offset)
            put("has_more", page.hasMore)
        }
    }

    /** One MMS; [saved] gives the extra fields of each part (its saved file, when saved). */
    suspend fun mms(
        message: MmsMessage,
        privacy: SmsPrivacy,
        saved: (partId: Long) -> JsonObject,
    ): JsonObject = mmsObjects(listOf(message), privacy, saved).single()

    private suspend fun mmsObjects(
        messages: List<MmsMessage>,
        privacy: SmsPrivacy,
        partExtras: (partId: Long) -> JsonObject,
    ): List<JsonObject> {
        // Each message's sender, then its recipients, in one resolver batch
        val parties = privacy.parties(messages.flatMap { listOf(it.from) + it.to })
        val subjects = privacy.texts(messages.map { it.subject }, SMS_SUBJECT_FIELD)
        val texts = privacy.texts(messages.map(::textOf), SMS_MESSAGE_FIELD)
        val names = privacy.texts(messages.flatMap { message -> message.parts.map { it.name } }, PART_NAME_FIELD)
        var next = 0
        var nextName = 0
        return messages.mapIndexed { index, message ->
            val from = parties[next]
            val to = parties.subList(next + 1, next + 1 + message.to.size)
            next += 1 + message.to.size
            val partNames = names.subList(nextName, nextName + message.parts.size)
            nextName += message.parts.size
            buildJsonObject {
                put("mms_id", message.mmsId)
                put("thread_id", message.threadId)
                put("box", SmsBox.keyOf(message.boxCode))
                put("date", smsIsoOf(message.dateMillis))
                put("date_sent", message.dateSentMillis?.let(::smsIsoOf))
                put("read", message.read)
                put("subscription_id", message.subscriptionId)
                put("from", if (message.from == null) JsonNull else smsPartyJson(from))
                putJsonArray("to") { to.forEach { add(smsPartyJson(it)) } }
                put("subject", subjects[index])
                put("text", texts[index])
                putJsonArray("parts") {
                    message.parts.forEachIndexed { partIndex, part ->
                        add(partOf(part, partNames[partIndex], partExtras))
                    }
                }
            }
        }
    }

    private fun partOf(
        part: MmsPart,
        name: String?,
        partExtras: (partId: Long) -> JsonObject,
    ): JsonObject =
        buildJsonObject {
            put("part_id", part.partId)
            put("content_type", part.contentType)
            put("name", name)
            partExtras(part.partId).forEach { (key, value) -> put(key, value) }
        }

    private fun textOf(message: MmsMessage): String? =
        message.parts
            .mapNotNull { it.text }
            .takeIf { it.isNotEmpty() }
            ?.joinToString("\n")
}
