package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.provider.CallLog.Calls
import com.danielealbano.androidremotecontrolmcp.data.model.CallLogFilter
import com.danielealbano.androidremotecontrolmcp.data.model.CallType
import com.danielealbano.androidremotecontrolmcp.services.telephony.NewCallLogRow
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private const val MAX_DURATION_SECONDS = 86_400
private const val MAX_DELETE = 1_000
private val FILTER_KEYS = listOf("number", "types", "from", "to")

private val TYPE_CODES =
    mapOf(
        CallType.INCOMING to Calls.INCOMING_TYPE,
        CallType.OUTGOING to Calls.OUTGOING_TYPE,
        CallType.MISSED to Calls.MISSED_TYPE,
        CallType.REJECTED to Calls.REJECTED_TYPE,
        CallType.BLOCKED to Calls.BLOCKED_TYPE,
        CallType.ANSWERED_ELSEWHERE to Calls.ANSWERED_EXTERNALLY_TYPE,
    )

/** `add_call_log_entry` (keyed) and `delete_call_log_entries` (by ids or by an explicit filter, with `confirm`). */
internal fun callLogWriteTools(context: TelephonyToolContext) = listOf(addTool(context), deleteTool(context))

private fun addTool(context: TelephonyToolContext) =
    CallTool(TelephonyToolNames.ADD_LOG_ENTRY, addDescription(), addSchema) { arguments ->
        context.calls.keyed(TelephonyToolNames.ADD_LOG_ENTRY, arguments) { values, markStarted ->
            val reader = ContactArgumentReader(values)
            val number = telephonyNumberOf(reader, "number")
            val type = telephonyCallTypeOf(values["type"] ?: ContactArgumentReader.invalid("type", "required"), "type")
            val date =
                reader.optionalString("date")?.let { telephonyMillisOf(it, "date") } ?: System.currentTimeMillis()
            val duration = reader.optionalInt("duration_seconds", 0)
            if (duration !in 0..MAX_DURATION_SECONDS) {
                ContactArgumentReader.invalid("duration_seconds", "must be 0 to $MAX_DURATION_SECONDS")
            }
            val sim = if ("account_id" in values) context.simFor(reader.requireId("account_id")) else null
            val read = reader.optionalBoolean("read") ?: true
            val row =
                NewCallLogRow(
                    number = number,
                    typeCode = TYPE_CODES.getValue(type),
                    dateMillis = date,
                    durationSeconds = duration.toLong(),
                    read = read,
                    handleId = sim?.handleId,
                    handleComponent = sim?.handleComponent,
                )
            if (!markStarted()) telephonyNotStarted("The call log entry was cancelled before it was written")
            val callId = context.deps.callLogWriter.insert(row)
            McpToolUtils.textResult(buildJsonObject { put("call_id", callId) }.toString())
        }
    }

private fun deleteTool(context: TelephonyToolContext) =
    CallTool(TelephonyToolNames.DELETE_LOG_ENTRIES, deleteDescription(), deleteSchema) { arguments ->
        val values = context.calls.strict(arguments)
        val reader = ContactArgumentReader(values)
        context.calls.requireConfirm(reader)
        val filtered = FILTER_KEYS.any { it in values }
        val result =
            when {
                "call_ids" in values && filtered -> ContactArgumentReader.invalid("call_ids", BOTH_MODES_RULE)
                "call_ids" in values -> deleteIds(context, idsOf(reader))
                filtered -> deleteMatching(context, filterOf(values, reader))
                else -> ContactArgumentReader.invalid("call_ids", NO_MODE_RULE)
            }
        McpToolUtils.textResult(result.toString())
    }

private const val BOTH_MODES_RULE = "give either call_ids or a filter (number, types, from, to), not both"
private const val NO_MODE_RULE =
    "give call_ids, or a filter with at least one of number, types, from and to (nothing is deleted by default)"

private fun idsOf(reader: ContactArgumentReader): List<Long> {
    val ids = reader.optionalIds("call_ids")
    if (ids.size !in 1..MAX_DELETE) ContactArgumentReader.invalid("call_ids", "must hold 1 to $MAX_DELETE ids")
    return ids.distinct()
}

private fun filterOf(
    values: JsonObject,
    reader: ContactArgumentReader,
): CallLogFilter {
    val number = if ("number" in values) telephonyNumberOf(reader, "number") else null
    val types =
        if ("types" in values) {
            val array = reader.optionalArray("types")
            if (array.isEmpty()) ContactArgumentReader.invalid("types", "must not be empty")
            array.mapIndexed { index, value -> telephonyCallTypeOf(value, "types[$index]") }.toSet()
        } else {
            null
        }
    val from = reader.optionalString("from")?.let { telephonyMillisOf(it, "from") }
    val to = reader.optionalString("to")?.let { telephonyMillisOf(it, "to") }
    if (from != null && to != null && to <= from) ContactArgumentReader.invalid("to", "must be after from")
    return CallLogFilter(number, types, from, to)
}

private suspend fun deleteIds(
    context: TelephonyToolContext,
    ids: List<Long>,
): JsonObject {
    val deleted = context.deps.callLogWriter.delete(ids)
    return buildJsonObject {
        put("deleted", deleted)
        put("has_more", false)
    }
}

/** Deletes up to [MAX_DELETE] rows the call log search matches; `has_more` tells that more rows match. */
private suspend fun deleteMatching(
    context: TelephonyToolContext,
    filter: CallLogFilter,
): JsonObject {
    val ids = ArrayList<Long>()
    var offset = 0
    var more = true
    while (more && ids.size < MAX_DELETE) {
        val page = context.calls.unwrap(context.calls.manager.searchCallLog(filter, TELEPHONY_MAX_LIMIT, offset))
        ids += page.calls.map { it.callId }
        offset += page.calls.size
        more = page.hasMore
    }
    val deleted = if (ids.isEmpty()) 0 else context.deps.callLogWriter.delete(ids)
    return buildJsonObject {
        put("deleted", deleted)
        put("has_more", more)
    }
}

private fun addDescription(): String =
    "Writes a call log entry: 'number', 'type' (incoming, outgoing, missed, rejected, blocked or " +
        "answered_elsewhere), 'date' (ISO-8601 with offset, default now), 'duration_seconds' (0 to 86400, " +
        "default 0), " +
        "'account_id' (the SIM), 'read' (default true). Returns call_id. Needs WRITE_CALL_LOG. " +
        "$CONTACT_CLEAR_TEXT_SENTENCE $CONTACT_KEY_SENTENCE"

private fun deleteDescription(): String =
    "Deletes call log entries, either 'call_ids' (1 to 1000) or every entry matching a filter of 'number' (any " +
        "format), 'types', 'from' (inclusive) and 'to' (exclusive) with at least one of them: nothing is deleted by " +
        "default. A filter deletes at most 1000 entries per call; has_more tells that more match. Returns deleted " +
        "and has_more. Needs WRITE_CALL_LOG. $CONTACT_CONFIRM_SENTENCE"

private val addSchema =
    ToolSchema(
        properties =
            buildJsonObject {
                telephonyProperty("number", "string", "The number of the call, as it should appear")
                telephonyCallTypes("type", "The call type", array = false)
                telephonyProperty("date", "string", "When the call happened, ISO-8601 with offset (default now)")
                telephonyProperty("duration_seconds", "integer", "Call length, 0 to 86400 (default 0)")
                telephonyAccount("The SIM of the call, an account_id of list_phone_accounts")
                telephonyProperty("read", "boolean", "Whether the entry is already seen (default true)")
                telephonyKey()
            },
        required = listOf("number", "type", "idempotency_key"),
    )

private val deleteSchema =
    ToolSchema(
        properties =
            buildJsonObject {
                putJsonObject("call_ids") {
                    put("type", "array")
                    put("minItems", 1)
                    put("maxItems", MAX_DELETE)
                    putJsonObject("items") {
                        put("type", "integer")
                        put("minimum", 1)
                    }
                    put("description", "The call_id of each entry to delete")
                }
                telephonyProperty("number", "string", "Filter: calls with this number, in any format")
                telephonyCallTypes("types", "Filter: calls of these types", array = true)
                telephonyProperty("from", "string", "Filter: calls from this ISO-8601 date-time with offset, included")
                telephonyProperty("to", "string", "Filter: calls before this ISO-8601 date-time with offset, excluded")
                telephonyConfirm(CONTACT_CONFIRM_SENTENCE)
            },
        required = listOf("confirm"),
    )
