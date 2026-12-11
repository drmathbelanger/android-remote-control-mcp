package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.sms.MmsMessage
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val SAFE_EXTENSION = Regex("[A-Za-z0-9]{1,8}")

/** The reads: `list_sms_threads`, `search_sms`, `get_sms`, `search_mms`, `get_mms` and `get_sms_app_status`. */
internal fun smsReadTools(context: SmsToolContext): List<SmsTool> =
    listOf(
        threadsTool(context),
        searchSmsTool(context),
        getSmsTool(context),
        searchMmsTool(context),
        getMmsTool(context),
        statusTool(context),
    )

private fun threadsTool(context: SmsToolContext) =
    SmsTool(SmsToolNames.LIST_THREADS, SmsToolDescriptions.LIST_THREADS, SmsToolSchemas.listThreads) { arguments ->
        val reader = ContactArgumentReader(context.strict(arguments))
        val (limit, offset) = smsPageOf(reader, THREADS_DEFAULT_LIMIT, THREADS_MAX_LIMIT)
        val page = context.unwrap(context.sms.repository.threads(limit, offset))
        McpToolUtils.untrustedTextResult(SmsToolJson.threads(page, context.resultPrivacy()).toString())
    }

private fun searchSmsTool(context: SmsToolContext) =
    SmsTool(SmsToolNames.SEARCH_SMS, SmsToolDescriptions.SEARCH_SMS, SmsToolSchemas.searchSms) { arguments ->
        val values = context.strict(arguments)
        val filter = smsFilterOf(values)
        val (limit, offset) = smsPageOf(ContactArgumentReader(values), SMS_DEFAULT_LIMIT, SMS_MAX_LIMIT)
        val page = context.unwrap(context.sms.repository.searchSms(filter, limit, offset))
        McpToolUtils.untrustedTextResult(SmsToolJson.smsPage(page, context.resultPrivacy()).toString())
    }

private fun getSmsTool(context: SmsToolContext) =
    SmsTool(SmsToolNames.GET_SMS, SmsToolDescriptions.GET_SMS, SmsToolSchemas.getSms) { arguments ->
        val id = ContactArgumentReader(context.strict(arguments)).requireId("sms_id")
        val message = context.unwrap(context.sms.repository.sms(id))
        McpToolUtils.untrustedTextResult(SmsToolJson.sms(message, context.resultPrivacy()).toString())
    }

private fun searchMmsTool(context: SmsToolContext) =
    SmsTool(SmsToolNames.SEARCH_MMS, SmsToolDescriptions.SEARCH_MMS, SmsToolSchemas.searchMms) { arguments ->
        val values = context.strict(arguments)
        val filter = mmsFilterOf(values)
        val (limit, offset) = smsPageOf(ContactArgumentReader(values), MMS_DEFAULT_LIMIT, MMS_MAX_LIMIT)
        val page = context.unwrap(context.sms.repository.searchMms(filter, limit, offset))
        McpToolUtils.untrustedTextResult(MmsToolJson.mmsPage(page, context.resultPrivacy()).toString())
    }

/** With `location_id`, every non-text part is copied to a file of that location before the result is built. */
private fun getMmsTool(context: SmsToolContext) =
    SmsTool(SmsToolNames.GET_MMS, SmsToolDescriptions.GET_MMS, SmsToolSchemas.getMms) { arguments ->
        val values = context.strict(arguments)
        val reader = ContactArgumentReader(values)
        val id = reader.requireId("mms_id")
        val locationId = reader.optionalString("location_id")
        val directory = reader.optionalString("directory")
        if (locationId?.isBlank() == true) ContactArgumentReader.invalid("location_id", "must not be blank")
        if (directory != null && locationId == null) ContactArgumentReader.invalid("directory", "needs location_id")
        val message = context.unwrap(context.sms.repository.mms(id))
        val saved = locationId?.let { savePartsOf(context, message, it, directory.orEmpty()) }.orEmpty()
        val privacy = context.resultPrivacy()
        val json = MmsToolJson.mms(message, privacy) { partId -> saved[partId] ?: JsonObject(emptyMap()) }
        McpToolUtils.untrustedTextResult(json.toString())
    }

private fun statusTool(context: SmsToolContext) =
    SmsTool(SmsToolNames.APP_STATUS, SmsToolDescriptions.APP_STATUS, SmsToolSchemas.appStatus) { arguments ->
        context.strict(arguments)
        val status = context.unwrap(context.sms.repository.status())
        McpToolUtils.untrustedTextResult(SmsStatusJson.status(status).toString())
    }

/** Copies each non-text part of [message] to [directory] of [locationId]; the extra fields of each saved part. */
private suspend fun savePartsOf(
    context: SmsToolContext,
    message: MmsMessage,
    locationId: String,
    directory: String,
): Map<Long, JsonObject> {
    val prefix = directory.trim('/').let { if (it.isEmpty()) "" else "$it/" }
    return message.parts
        .filter { it.text == null }
        .associate { part ->
            val path = "${prefix}mms_${message.mmsId}_${part.partId}${extensionOf(part.name)}"
            val target = context.sms.fileOperationProvider.createFileUri(locationId, path, part.contentType)
            val size = context.unwrap(context.sms.repository.copyPart(part.partId, target))
            part.partId to
                buildJsonObject {
                    put("saved_path", path)
                    put("size_bytes", size)
                }
        }
}

/** The extension of a part name, with its dot, when it is 1 to 8 letters or digits; the name itself is not used. */
private fun extensionOf(name: String?): String {
    val extension = name?.substringAfterLast('.', "").orEmpty()
    return if (SAFE_EXTENSION.matches(extension)) ".$extension" else ""
}
