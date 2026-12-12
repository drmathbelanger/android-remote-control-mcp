package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.CallType
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/** The longest phone number the advanced calls tools accept. */
internal const val TELEPHONY_MAX_NUMBER_LENGTH = 64

private const val MIN_PHONE_DIGITS = 3
private const val MAX_PHONE_DIGITS = 15

/** A phone number's characters: digits, a leading `+`, and spaces, dashes, dots or parentheses between them. */
private val PHONE_NUMBER_SHAPE = Regex("^\\+?[0-9 ().-]+$")

private const val PHONE_NUMBER_RULE =
    "expected a phone number of 3 to 15 digits, + allowed first, with spaces, dashes, dots or parentheses"

private val TYPES_BY_NAME: Map<String, CallType> =
    CallType.entries.filter { it.key in SEARCHABLE_CALL_TYPES }.associateBy { it.key }

/** A page request: `limit` 1 to 200 (default 50) and `offset` from 0. */
internal class TelephonyPaging(
    val limit: Int,
    val offset: Int,
)

internal fun telephonyPagingOf(reader: ContactArgumentReader): TelephonyPaging {
    val limit = reader.optionalInt("limit", TELEPHONY_DEFAULT_LIMIT)
    if (limit !in 1..TELEPHONY_MAX_LIMIT) ContactArgumentReader.invalid("limit", "must be 1 to $TELEPHONY_MAX_LIMIT")
    val offset = reader.optionalInt("offset", 0)
    if (offset < 0) ContactArgumentReader.invalid("offset", "must be 0 or more")
    return TelephonyPaging(limit, offset)
}

/** The phone number [name]: required, not blank, at most 64 characters. */
internal fun telephonyNumberOf(
    reader: ContactArgumentReader,
    name: String,
): String {
    val number = reader.requireString(name)
    if (number.isBlank()) ContactArgumentReader.invalid(name, "must not be blank")
    if (number.length > TELEPHONY_MAX_NUMBER_LENGTH) {
        ContactArgumentReader.invalid(name, "must be at most $TELEPHONY_MAX_NUMBER_LENGTH characters")
    }
    return number
}

/** The phone number [name], checked by its shape: [telephonyNumberOf], then 3 to 15 digits and nothing else. */
internal fun telephonyPhoneNumberOf(
    reader: ContactArgumentReader,
    name: String,
): String {
    val number = telephonyNumberOf(reader, name)
    val digits = number.count { it in '0'..'9' }
    if (!PHONE_NUMBER_SHAPE.matches(number) || digits !in MIN_PHONE_DIGITS..MAX_PHONE_DIGITS) {
        ContactArgumentReader.invalid(name, PHONE_NUMBER_RULE)
    }
    return number
}

/** One call type of [SEARCHABLE_CALL_TYPES] at [path]. */
internal fun telephonyCallTypeOf(
    value: JsonElement,
    path: String,
): CallType {
    val name = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
    return TYPES_BY_NAME[name] ?: ContactArgumentReader.invalid(
        path,
        "expected one of ${SEARCHABLE_CALL_TYPES.joinToString("|")}",
    )
}

/** An ISO-8601 date-time with offset as epoch milliseconds. */
internal fun telephonyMillisOf(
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
