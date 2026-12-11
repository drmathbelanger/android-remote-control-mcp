package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import kotlinx.serialization.json.JsonObject
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException

private const val MILLIS_PER_SECOND = 1000L
private const val MILLIS_PER_DAY = 24 * 60 * 60 * 1000L
private const val OUT_OF_RANGE = "'at' is out of range"

// Larger delays would overflow once in milliseconds; the limit of each tool is far below anyway
private const val MAX_DELAY_SECONDS = Long.MAX_VALUE / (2 * MILLIS_PER_SECOND)

/** The time of a reminder or a scheduled action: `at` (a date-time) or `in_seconds` (a delay), exactly one. */
internal object ReminderTimeParams {
    const val PARAM_AT = "at"
    const val PARAM_IN_SECONDS = "in_seconds"

    /** The description of `at` in the input schemas. */
    const val AT_DESCRIPTION =
        "When, as an ISO-8601 date-time: YYYY-MM-DDThh:mm:ss with an offset (+hh:mm, -hh:mm or Z), or without one " +
            "in the phone's time zone. Give this or in_seconds."

    /** The description of `in_seconds` in the input schemas. */
    const val IN_SECONDS_DESCRIPTION = "In how many seconds from now. Give this or at."

    /**
     * The time [arguments] give, in epoch milliseconds: after [nowMs] and at most [maxAheadMs] later.
     *
     * @throws McpToolException.InvalidParams when both or neither are given, or the time is malformed, past or too far
     */
    fun triggerAtMs(
        arguments: JsonObject?,
        nowMs: Long,
        maxAheadMs: Long,
    ): Long {
        val at = arguments?.get(PARAM_AT)?.let { McpToolUtils.requireString(arguments, PARAM_AT) }
        val inSeconds = arguments?.get(PARAM_IN_SECONDS)?.let { McpToolUtils.requireLong(arguments, PARAM_IN_SECONDS) }
        val triggerAt =
            when {
                at != null && inSeconds != null -> invalid("Give either '$PARAM_AT' or '$PARAM_IN_SECONDS', not both")
                at != null -> millisOf(at)
                inSeconds != null -> nowMs + positive(inSeconds) * MILLIS_PER_SECOND
                else -> invalid("Missing '$PARAM_AT' (an ISO-8601 date-time) or '$PARAM_IN_SECONDS'")
            }
        return when {
            triggerAt <= nowMs -> invalid("'$PARAM_AT' must be in the future")
            triggerAt - nowMs > maxAheadMs -> invalid("The time must be within ${maxAheadMs / MILLIS_PER_DAY} days")
            else -> triggerAt
        }
    }

    private fun millisOf(text: String): Long =
        try {
            OffsetDateTime.parse(text).toInstant().toEpochMilli()
        } catch (_: DateTimeParseException) {
            localMillisOf(text)
        } catch (_: ArithmeticException) {
            invalid(OUT_OF_RANGE)
        }

    // A date-time without an offset is a wall-clock time in the phone's time zone
    private fun localMillisOf(text: String): Long =
        try {
            LocalDateTime
                .parse(text)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        } catch (_: DateTimeException) {
            invalid("'$PARAM_AT' must be an ISO-8601 date-time, YYYY-MM-DDThh:mm:ss with or without an offset")
        } catch (_: ArithmeticException) {
            invalid(OUT_OF_RANGE)
        }

    private fun positive(seconds: Long): Long =
        if (seconds in 1..MAX_DELAY_SECONDS) seconds else invalid("'$PARAM_IN_SECONDS' must be a positive number")

    private fun invalid(message: String): Nothing = throw McpToolException.InvalidParams(message)
}
