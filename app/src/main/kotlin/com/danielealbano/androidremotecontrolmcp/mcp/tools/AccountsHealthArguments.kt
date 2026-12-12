package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.health.HealthRecordType
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/** Reads the health tools' arguments; every error is InvalidParams `<path>: <rule>`, never a value. */
internal object AccountsHealthArguments {
    /** Every type key, as the error of an unknown `type` lists them. */
    val TYPE_KEYS: String = HealthRecordType.entries.joinToString("|") { it.key }

    /** The required `type`, one of [HealthRecordType]'s keys. */
    fun type(reader: ContactArgumentReader): HealthRecordType =
        HealthRecordType.fromKey(reader.requireString("type"))
            ?: ContactArgumentReader.invalid("type", "expected one of $TYPE_KEYS")

    /** The optional ISO-8601 date-time with offset [name], as an instant. */
    fun instant(
        reader: ContactArgumentReader,
        name: String,
    ): Instant? =
        reader.optionalString(name)?.let { text ->
            try {
                OffsetDateTime.parse(text).toInstant()
            } catch (_: DateTimeParseException) {
                ContactArgumentReader.invalid(name, "expected an ISO-8601 date-time with offset")
            }
        }

    /** The optional `YYYY-MM-DD` date [name]. */
    fun date(
        reader: ContactArgumentReader,
        name: String,
    ): LocalDate? =
        reader.optionalString(name)?.let { text ->
            try {
                LocalDate.parse(text)
            } catch (_: DateTimeParseException) {
                ContactArgumentReader.invalid(name, "expected a date as YYYY-MM-DD")
            }
        }

    /** The optional integer [name] within [range], [default] when absent. */
    fun boundedInt(
        reader: ContactArgumentReader,
        name: String,
        range: IntRange,
        default: Int,
    ): Int =
        reader.optionalInt(name, default).also {
            if (it !in range) ContactArgumentReader.invalid(name, "must be ${range.first} to ${range.last}")
        }

    /** The optional `page_token` a previous page returned: the decimal text of a number of 0 or more. */
    fun pageToken(reader: ContactArgumentReader): Long? =
        reader.optionalString("page_token")?.let { text ->
            text
                .takeIf { token -> token.isNotEmpty() && token.all { it.isDigit() } }
                ?.toLongOrNull()
                ?: ContactArgumentReader.invalid("page_token", "expected the next_page_token of a previous page")
        }
}
