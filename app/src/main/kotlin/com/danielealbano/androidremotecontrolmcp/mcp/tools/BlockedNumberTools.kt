package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.CallParty
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** `list_blocked_numbers` (numbers through the call parties, with the warning), `block_number`, `unblock_number`. */
internal fun blockedNumberTools(context: TelephonyToolContext): List<CallTool> =
    listOf(listBlockedTool(context), blockTool(context), unblockTool(context))

private fun listBlockedTool(context: TelephonyToolContext) =
    CallTool(TelephonyToolNames.LIST_BLOCKED, LIST_BLOCKED_DESCRIPTION, listBlockedSchema) { arguments ->
        val paging = telephonyPagingOf(ContactArgumentReader(context.calls.strict(arguments)))
        val rows = context.deps.blockedNumbers.list(paging.limit + 1, paging.offset)
        val page = rows.take(paging.limit)
        val resolver = context.deps.calls.callPartyResolver
        val parties = resolver.resolve(page.map { it.number } + page.map { it.e164Number }, omitModelNames = false)
        val result =
            buildJsonObject {
                putJsonArray("blocked_numbers") {
                    page.forEachIndexed { index, row ->
                        addJsonObject {
                            put("blocked_id", row.blockedId)
                            put("number", parties[index].number)
                            put("e164_number", parties[page.size + index].number)
                            put("contact", contactOf(parties[index]))
                        }
                    }
                }
                put("offset", paging.offset)
                put("has_more", rows.size > paging.limit)
            }
        McpToolUtils.untrustedTextResult(result.toString())
    }

private fun blockTool(context: TelephonyToolContext) =
    CallTool(TelephonyToolNames.BLOCK, BLOCK_DESCRIPTION, blockSchema) { arguments ->
        val number = telephonyPhoneNumberOf(ContactArgumentReader(context.calls.strict(arguments)), "number")
        val outcome = context.deps.blockedNumbers.block(number)
        val result =
            buildJsonObject {
                put("blocked_id", outcome.blockedId)
                put("already_blocked", outcome.alreadyBlocked)
            }
        McpToolUtils.textResult(result.toString())
    }

private fun unblockTool(context: TelephonyToolContext) =
    CallTool(TelephonyToolNames.UNBLOCK, UNBLOCK_DESCRIPTION, unblockSchema) { arguments ->
        val values = context.calls.strict(arguments)
        val reader = ContactArgumentReader(values)
        val store = context.deps.blockedNumbers
        val unblocked =
            when {
                "number" in values && "blocked_id" in values -> ContactArgumentReader.invalid("number", ONE_TARGET_RULE)
                "number" in values -> store.unblockNumber(telephonyPhoneNumberOf(reader, "number"))
                "blocked_id" in values -> store.unblockId(reader.requireId("blocked_id"))
                else -> ContactArgumentReader.invalid("number", ONE_TARGET_RULE)
            }
        McpToolUtils.textResult(buildJsonObject { put("unblocked", unblocked) }.toString())
    }

private const val ONE_TARGET_RULE = "give exactly one of number and blocked_id"

private fun contactOf(party: CallParty): JsonElement =
    party.contact?.let {
        buildJsonObject {
            put("contact_id", it.contactId)
            put("display_name", it.displayName)
        }
    } ?: JsonNull

private const val DENIED_SENTENCE =
    "Needs the default phone or SMS app, a carrier app, or the WRITE_SMS app op (adb); otherwise refused with how " +
        "to allow it."

private const val LIST_BLOCKED_DESCRIPTION =
    "Lists the blocked numbers: blocked_id, number, e164_number and contact (contact_id and display_name, null when " +
        "none), then offset and has_more; 'limit' 1 to 200 (default 50), 'offset' from 0. $DENIED_SENTENCE"

private const val BLOCK_DESCRIPTION =
    "Blocks calls and messages from 'number', a phone number (3 to 15 digits, + allowed first, spaces, dashes, " +
        "dots or parentheses). Returns blocked_id (null when it was already blocked in another " +
        "form) and already_blocked. $DENIED_SENTENCE $CONTACT_CLEAR_TEXT_SENTENCE"

private const val UNBLOCK_DESCRIPTION =
    "Unblocks 'number' (a phone number, every stored form of it) or the row 'blocked_id' (any entry, also one " +
        "that is not a phone number), exactly one of them. Returns unblocked, " +
        "the rows removed (0 when nothing matched). $DENIED_SENTENCE $CONTACT_CLEAR_TEXT_SENTENCE"

private val listBlockedSchema =
    ToolSchema(properties = buildJsonObject { telephonyPaging("Numbers") }, required = emptyList())

private val blockSchema =
    ToolSchema(
        properties = buildJsonObject { telephonyProperty("number", "string", "The number to block, in any format") },
        required = listOf("number"),
    )

private val unblockSchema =
    ToolSchema(
        properties =
            buildJsonObject {
                telephonyProperty("number", "string", "The number to unblock, in any format")
                putJsonObject("blocked_id") {
                    put("type", "integer")
                    put("minimum", 1)
                    put("description", "The blocked_id of the row to remove")
                }
            },
        required = emptyList(),
    )
