package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.health.HealthReadQuery
import com.danielealbano.androidremotecontrolmcp.services.health.HealthRecordType
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private const val DEFAULT_LIMIT = 50
private const val MAX_LIMIT = 1000
private const val DEFAULT_WINDOW_DAYS = 7L
private const val DEFAULT_PERIOD_DAYS = 7L
private const val MAX_PERIOD_DAYS = 366L
private const val GROUP_BY_DAY = "day"
private const val GROUP_BY_NONE = "none"

/** The calendar days of the phone an aggregation covers, both included, and the phone's time zone. */
internal data class AggregationPeriod(
    val firstDay: LocalDate,
    val lastDay: LocalDate,
    val zone: ZoneId,
)

private fun JsonObjectBuilder.putProperty(
    name: String,
    type: String,
    description: String,
) {
    putJsonObject(name) {
        put("type", type)
        put("description", description)
    }
}

private fun JsonObjectBuilder.putTypeProperty() {
    putJsonObject("type") {
        put("type", "string")
        putJsonArray("enum") { HealthRecordType.entries.forEach { add(it.key) } }
        put("description", "Record type, see list_health_record_types")
    }
}

/** `read_health_records`: one page of the records of a type over a period, newest first by default. */
internal class ReadHealthRecordsHandler(
    private val context: AccountsHealthToolContext,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val query = queryOf(context.strict(arguments))
        context.requireHealthConnect()
        context.requireGranted(query.type)
        val page = context.healthCall { context.health.readRecords(query) }
        val gate = context.privacy.privacyToolGate
        val json = AccountsHealthJson.records(query, page, context.clock.zone, gate, context.privacyEnabled())
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Reads Health Connect records of one type over a period (default: the last 7 days), one page at a time, " +
                "newest first. Times are ISO-8601 with the offset each record was written with.",
            SCHEMA,
        ) { request -> execute(request.arguments) }
    }

    private fun queryOf(reader: ContactArgumentReader): HealthReadQuery {
        val type = AccountsHealthArguments.type(reader)
        // Truncated to the second, so the end_time a page returns can be passed again as is
        val now = context.clock.instant().truncatedTo(ChronoUnit.SECONDS)
        val end = AccountsHealthArguments.instant(reader, "end_time") ?: now
        val start =
            AccountsHealthArguments.instant(reader, "start_time") ?: end.minus(Duration.ofDays(DEFAULT_WINDOW_DAYS))
        if (!start.isBefore(end)) ContactArgumentReader.invalid("end_time", "must be after start_time")
        val limit = AccountsHealthArguments.boundedInt(reader, "limit", 1..MAX_LIMIT, DEFAULT_LIMIT)
        val pageToken = AccountsHealthArguments.pageToken(reader)
        val ascending = reader.optionalBoolean("ascending") ?: false
        return HealthReadQuery(type, start, end, limit, pageToken, ascending)
    }

    companion object {
        const val TOOL_NAME = "read_health_records"

        private val SCHEMA =
            ToolSchema(
                properties =
                    buildJsonObject {
                        putTypeProperty()
                        putProperty("start_time", "string", "ISO-8601 date-time with offset, inclusive")
                        putProperty("end_time", "string", "ISO-8601 date-time with offset, exclusive; default now")
                        putProperty("limit", "integer", "Records per page, 1 to $MAX_LIMIT, default $DEFAULT_LIMIT")
                        putProperty("page_token", "string", "next_page_token of the previous page")
                        putProperty("ascending", "boolean", "Oldest first; default false; ignored with page_token")
                    },
                required = listOf("type"),
            )
    }
}

/** `aggregate_health_data`: totals, averages, minimums and maximums of a type per day or over a period. */
internal class AggregateHealthDataHandler(
    private val context: AccountsHealthToolContext,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val reader = context.strict(arguments)
        val type = AccountsHealthArguments.type(reader)
        if (type.metrics.isEmpty()) {
            ContactArgumentReader.invalid(
                "type",
                "Health Connect does not aggregate ${type.key}: read its records with " +
                    "${context.prefix}${ReadHealthRecordsHandler.TOOL_NAME}",
            )
        }
        val period = periodOf(reader)
        val byDay = groupByDay(reader)
        context.requireHealthConnect()
        context.requireGranted(type)
        val json = if (byDay) days(type, period) else totals(type, period)
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    private suspend fun days(
        type: HealthRecordType,
        period: AggregationPeriod,
    ): JsonObject {
        val days = context.healthCall { context.health.aggregateByDay(type, period.firstDay, period.lastDay) }
        return AccountsHealthJson.days(type, period, days)
    }

    private suspend fun totals(
        type: HealthRecordType,
        period: AggregationPeriod,
    ): JsonObject {
        val values = context.healthCall { context.health.aggregate(type, period.firstDay, period.lastDay) }
        return AccountsHealthJson.totals(type, period, values)
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Aggregates a Health Connect type (steps, distance, calories, sleep, heart rate...) per calendar day of " +
                "the phone or over the whole period (default: the last 7 days), without double counting between apps.",
            SCHEMA,
        ) { request -> execute(request.arguments) }
    }

    private fun periodOf(reader: ContactArgumentReader): AggregationPeriod {
        val lastDay = AccountsHealthArguments.date(reader, "end_date") ?: LocalDate.now(context.clock)
        val firstDay =
            AccountsHealthArguments.date(reader, "start_date") ?: lastDay.minusDays(DEFAULT_PERIOD_DAYS - 1)
        if (firstDay.isAfter(lastDay)) ContactArgumentReader.invalid("end_date", "must not be before start_date")
        if (ChronoUnit.DAYS.between(firstDay, lastDay) >= MAX_PERIOD_DAYS) {
            ContactArgumentReader.invalid("start_date", "the period must be at most $MAX_PERIOD_DAYS days")
        }
        return AggregationPeriod(firstDay, lastDay, context.clock.zone)
    }

    private fun groupByDay(reader: ContactArgumentReader): Boolean =
        when (reader.optionalString("group_by") ?: GROUP_BY_DAY) {
            GROUP_BY_DAY -> true
            GROUP_BY_NONE -> false
            else -> ContactArgumentReader.invalid("group_by", "expected $GROUP_BY_DAY|$GROUP_BY_NONE")
        }

    companion object {
        const val TOOL_NAME = "aggregate_health_data"

        private val SCHEMA =
            ToolSchema(
                properties =
                    buildJsonObject {
                        putTypeProperty()
                        putProperty(
                            "start_date",
                            "string",
                            "First day, YYYY-MM-DD, phone's time zone; default 6 days before end_date",
                        )
                        putProperty("end_date", "string", "Last day, YYYY-MM-DD, included; default today")
                        putProperty("group_by", "string", "day (default): one entry per day; none: one total")
                    },
                required = listOf("type"),
            )
    }
}
