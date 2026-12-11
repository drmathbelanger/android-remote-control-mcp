package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.sms.SmsNumbers
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.regex.PatternSyntaxException

private const val MILLIS_PER_SECOND = 1_000L

/** A storage file named by an MMS attachment. */
internal class MmsAttachmentRef(
    val locationId: String,
    val path: String,
)

/** The numbers of `to`: 1 to [SMS_MAX_RECIPIENTS] phone numbers, normalized, in order, none twice. */
internal fun smsRecipientsOf(reader: ContactArgumentReader): List<String> {
    val values = reader.optionalArray("to")
    if (values.size !in 1..SMS_MAX_RECIPIENTS) {
        ContactArgumentReader.invalid("to", "must hold 1 to $SMS_MAX_RECIPIENTS numbers")
    }
    val numbers = ArrayList<String>()
    values.forEachIndexed { index, value ->
        val raw =
            (value as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?: ContactArgumentReader.invalid("to[$index]", "expected a string")
        val number =
            SmsNumbers.recipientOf(raw)
                ?: ContactArgumentReader.invalid("to[$index]", "expected a phone number of 3 to 15 digits, + allowed")
        if (number in numbers) ContactArgumentReader.invalid("to[$index]", "duplicate number")
        numbers += number
    }
    return numbers
}

/** The text [name]: null when absent and not [required], else not blank and at most [max] characters. */
internal fun smsMessageTextOf(
    reader: ContactArgumentReader,
    name: String,
    required: Boolean,
    max: Int,
): String? {
    val text = if (required) reader.requireString(name) else reader.optionalString(name)
    if (text != null && (text.isBlank() || text.length > max)) {
        ContactArgumentReader.invalid(name, "must be 1 to $max characters, not blank")
    }
    return text
}

/** `account_id`, a subscription id, or null when absent. */
internal fun smsAccountIdOf(
    values: JsonObject,
    reader: ContactArgumentReader,
): Int? {
    val id = if ("account_id" in values) reader.requireId("account_id") else null
    if (id != null && id > Int.MAX_VALUE) ContactArgumentReader.invalid("account_id", "out of range")
    return id?.toInt()
}

/** `timeout_seconds` (1 to [max], default [default]) in milliseconds. */
internal fun smsTimeoutMsOf(
    reader: ContactArgumentReader,
    default: Int,
    max: Int,
): Long {
    val seconds = reader.optionalInt("timeout_seconds", default)
    if (seconds !in 1..max) ContactArgumentReader.invalid("timeout_seconds", "must be 1 to $max")
    return seconds * MILLIS_PER_SECOND
}

/** `pattern`, compiled, or null when absent. */
internal fun smsPatternOf(reader: ContactArgumentReader): Regex? =
    reader.optionalString("pattern")?.let { pattern ->
        if (pattern.isEmpty() || pattern.length > WAIT_MAX_PATTERN_LENGTH) {
            ContactArgumentReader.invalid("pattern", "must be 1 to $WAIT_MAX_PATTERN_LENGTH characters")
        }
        try {
            Regex(pattern)
        } catch (_: PatternSyntaxException) {
            ContactArgumentReader.invalid("pattern", "not a valid regular expression")
        }
    }

/** `attachments`: at most [MMS_MAX_ATTACHMENTS] files, each a `location_id` and a `path`, neither blank. */
internal fun mmsAttachmentRefsOf(reader: ContactArgumentReader): List<MmsAttachmentRef> {
    val objects = reader.optionalObjects("attachments")
    if (objects.size > MMS_MAX_ATTACHMENTS) {
        ContactArgumentReader.invalid("attachments", "must hold at most $MMS_MAX_ATTACHMENTS files")
    }
    return objects.map { attachment ->
        MmsAttachmentRef(nonBlank(attachment, "location_id"), nonBlank(attachment, "path"))
    }
}

private fun nonBlank(
    reader: ContactArgumentReader,
    name: String,
): String {
    val value = reader.requireString(name)
    if (value.isBlank()) ContactArgumentReader.invalid(reader.pathOf(name), "must not be blank")
    return value
}
