package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.sms.IncomingSmsFilter
import com.danielealbano.androidremotecontrolmcp.services.sms.MmsAttachment
import com.danielealbano.androidremotecontrolmcp.services.sms.MmsSendRequest
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsSendRequest
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsTable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The largest file an MMS attachment is read from; the carrier's limit, checked on the whole MMS, is lower. */
private const val MMS_ATTACHMENT_MAX_BYTES = 5L * 1024 * 1024

/** The attachment types an MMS carries: images, videos, audio and vCards. */
private val MMS_MEDIA_PREFIXES = listOf("image/", "video/", "audio/")
private val MMS_VCARD_TYPES = setOf("text/vcard", "text/x-vcard")

/** The sends, the wait and the changes: `send_sms`, `wait_for_sms`, `send_mms`, `mark_sms_read`, the deletes. */
internal fun smsActionTools(context: SmsToolContext): List<SmsTool> =
    listOf(
        sendSmsTool(context),
        waitTool(context),
        sendMmsTool(context),
        markReadTool(context),
        deleteTool(context, SmsToolNames.DELETE_SMS, SmsTable.SMS),
        deleteTool(context, SmsToolNames.DELETE_MMS, SmsTable.MMS),
    )

/** Each number of the result is the `to` entry as the agent gave it (a placeholder stays one). */
private fun sendSmsTool(context: SmsToolContext) =
    SmsTool(SmsToolNames.SEND_SMS, SmsToolDescriptions.sendSms(context.prefix), SmsToolSchemas.sendSms) { arguments ->
        context.keyed(SmsToolNames.SEND_SMS, arguments) { values, markStarted ->
            val reader = ContactArgumentReader(values)
            context.requireConfirm(reader)
            val request =
                SmsSendRequest(
                    recipients = smsRecipientsOf(reader),
                    text = smsMessageTextOf(reader, "text", true, SMS_MAX_TEXT_LENGTH).orEmpty(),
                    subscriptionId = smsAccountIdOf(values, reader),
                    timeoutMs = smsTimeoutMsOf(reader, SEND_SMS_DEFAULT_TIMEOUT_S, SEND_SMS_MAX_TIMEOUT_S),
                )
            val result = context.unwrap(context.sms.messaging.sendSms(request, markStarted))
            McpToolUtils.textResult(SmsStatusJson.sendResult(result, givenRecipientsOf(arguments)).toString())
        }
    }

private fun waitTool(context: SmsToolContext) =
    SmsTool(SmsToolNames.WAIT_FOR_SMS, SmsToolDescriptions.WAIT_FOR_SMS, SmsToolSchemas.waitForSms) { arguments ->
        val reader = ContactArgumentReader(context.strict(arguments))
        val from = reader.optionalString("from")
        if (from != null && from.isBlank()) ContactArgumentReader.invalid("from", "must not be blank")
        val filter = IncomingSmsFilter(from, smsPatternOf(reader))
        val timeoutMs = smsTimeoutMsOf(reader, WAIT_DEFAULT_TIMEOUT_S, WAIT_MAX_TIMEOUT_S)
        val sms = context.unwrap(context.sms.messaging.waitForSms(filter, timeoutMs))
        McpToolUtils.untrustedTextResult(SmsToolJson.incoming(sms, context.resultPrivacy()).toString())
    }

private fun sendMmsTool(context: SmsToolContext) =
    SmsTool(SmsToolNames.SEND_MMS, SmsToolDescriptions.sendMms(context.prefix), SmsToolSchemas.sendMms) { arguments ->
        context.keyed(SmsToolNames.SEND_MMS, arguments) { values, markStarted ->
            val reader = ContactArgumentReader(values)
            context.requireConfirm(reader)
            val recipients = smsRecipientsOf(reader)
            val subject = smsMessageTextOf(reader, "subject", false, MMS_MAX_SUBJECT_LENGTH)
            val text = smsMessageTextOf(reader, "text", false, SMS_MAX_TEXT_LENGTH)
            val refs = mmsAttachmentRefsOf(reader)
            if (text == null && refs.isEmpty()) ContactArgumentReader.invalid("text", "required without attachments")
            val subscriptionId = smsAccountIdOf(values, reader)
            val timeoutMs = smsTimeoutMsOf(reader, SEND_MMS_DEFAULT_TIMEOUT_S, SEND_MMS_MAX_TIMEOUT_S)
            val attachments = refs.mapIndexed { index, ref -> attachmentOf(context, ref, index) }
            val request = MmsSendRequest(recipients, subject, text, attachments, subscriptionId, timeoutMs)
            val result = context.unwrap(context.sms.messaging.sendMms(request, markStarted))
            McpToolUtils.textResult(SmsStatusJson.sendResult(result, givenRecipientsOf(arguments)).toString())
        }
    }

private fun markReadTool(context: SmsToolContext) =
    SmsTool(SmsToolNames.MARK_READ, SmsToolDescriptions.MARK_READ, SmsToolSchemas.markRead) { arguments ->
        val id = ContactArgumentReader(context.strict(arguments)).requireId("sms_id")
        context.unwrap(context.sms.repository.markRead(id))
        McpToolUtils.textResult(buildJsonObject { put("status", "read") }.toString())
    }

private fun deleteTool(
    context: SmsToolContext,
    name: String,
    table: SmsTable,
): SmsTool {
    val idName = if (table == SmsTable.MMS) "mms_id" else "sms_id"
    val description = if (table == SmsTable.MMS) SmsToolDescriptions.DELETE_MMS else SmsToolDescriptions.DELETE_SMS
    val schema = if (table == SmsTable.MMS) SmsToolSchemas.deleteMms else SmsToolSchemas.deleteSms
    return SmsTool(name, description, schema) { arguments ->
        val reader = ContactArgumentReader(context.strict(arguments))
        val id = reader.requireId(idName)
        context.requireConfirm(reader)
        context.unwrap(context.sms.repository.delete(table, id))
        McpToolUtils.textResult(buildJsonObject { put("status", "deleted") }.toString())
    }
}

/** Reads the attachment [ref]: an image, video, audio or vCard file of at most 5 MiB. */
private suspend fun attachmentOf(
    context: SmsToolContext,
    ref: MmsAttachmentRef,
    index: Int,
): MmsAttachment {
    val file = context.sms.fileOperationProvider.readFileBytes(ref.locationId, ref.path, MMS_ATTACHMENT_MAX_BYTES)
    val type =
        file.mimeType
            .lowercase()
            .substringBefore(';')
            .trim()
    val supported = MMS_MEDIA_PREFIXES.any { type.startsWith(it) } || type in MMS_VCARD_TYPES
    if (!supported) {
        ContactArgumentReader.invalid("attachments[$index]", "expected an image, video, audio or vCard file")
    }
    return MmsAttachment(file.bytes, type, file.fileName)
}

/** The `to` entries as received, before any placeholder is resolved. */
private fun givenRecipientsOf(arguments: JsonObject?): List<String> =
    (arguments?.get("to") as? JsonArray)
        .orEmpty()
        .mapNotNull { (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.content }
