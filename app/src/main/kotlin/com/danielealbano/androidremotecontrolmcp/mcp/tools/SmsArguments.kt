package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.sms.MmsFilter
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsBox
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsFilter
import kotlinx.serialization.json.JsonObject
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/** The filters `search_sms` and `search_mms` share. */
private class CommonFilter(
    val number: String?,
    val box: SmsBox?,
    val fromMillis: Long?,
    val toMillis: Long?,
    val unreadOnly: Boolean,
    val threadId: Long?,
)

/** `limit` (1 to [max], default [default]) and `offset` (from 0). */
internal fun smsPageOf(
    reader: ContactArgumentReader,
    default: Int,
    max: Int,
): Pair<Int, Int> {
    val limit = reader.optionalInt("limit", default)
    if (limit !in 1..max) ContactArgumentReader.invalid("limit", "must be 1 to $max")
    val offset = reader.optionalInt("offset", 0)
    if (offset < 0) ContactArgumentReader.invalid("offset", "must be 0 or more")
    return limit to offset
}

internal fun smsFilterOf(values: JsonObject): SmsFilter {
    val reader = ContactArgumentReader(values)
    val common = commonFilterOf(values, reader, SMS_BOXES)
    val text = reader.optionalString("text")
    if (text != null && text.isEmpty()) ContactArgumentReader.invalid("text", "must not be empty")
    return SmsFilter(
        number = common.number,
        text = text,
        box = common.box,
        fromMillis = common.fromMillis,
        toMillis = common.toMillis,
        unreadOnly = common.unreadOnly,
        threadId = common.threadId,
    )
}

internal fun mmsFilterOf(values: JsonObject): MmsFilter {
    val common = commonFilterOf(values, ContactArgumentReader(values), MMS_BOXES)
    return MmsFilter(common.number, common.box, common.fromMillis, common.toMillis, common.unreadOnly, common.threadId)
}

private fun commonFilterOf(
    values: JsonObject,
    reader: ContactArgumentReader,
    boxes: List<String>,
): CommonFilter {
    val number = reader.optionalString("number")
    if (number != null && number.isBlank()) ContactArgumentReader.invalid("number", "must not be blank")
    val box = reader.optionalString("box")?.let { boxOf(it, boxes) }
    val from = reader.optionalString("from")?.let { isoMillisOf(it, "from") }
    val to = reader.optionalString("to")?.let { isoMillisOf(it, "to") }
    if (from != null && to != null && to <= from) ContactArgumentReader.invalid("to", "must be after from")
    val unreadOnly = reader.optionalBoolean("unread_only") ?: false
    val threadId = if ("thread_id" in values) reader.requireId("thread_id") else null
    return CommonFilter(number, box, from, to, unreadOnly, threadId)
}

private fun boxOf(
    name: String,
    boxes: List<String>,
): SmsBox =
    SmsBox.entries.firstOrNull { it.key == name && name in boxes }
        ?: ContactArgumentReader.invalid("box", "expected one of ${boxes.joinToString("|")}")

/** An ISO-8601 date-time with offset as epoch milliseconds. */
private fun isoMillisOf(
    text: String,
    path: String,
): Long =
    try {
        OffsetDateTime.parse(text).toInstant().toEpochMilli()
    } catch (_: DateTimeParseException) {
        ContactArgumentReader.invalid(path, "expected an ISO-8601 date-time with offset")
    } catch (_: ArithmeticException) {
        ContactArgumentReader.invalid(path, "out of range")
    }
