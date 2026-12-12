package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.telephony.VoicemailRow
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Instant

/**
 * `list_voicemails`, `get_voicemail` (with the audio saved to a storage location), `delete_voicemail` (with `confirm`)
 * and `get_voicemail_number`. Numbers go through the call parties and transcriptions through the Privacy Mode gate.
 */
internal fun voicemailTools(context: TelephonyToolContext): List<CallTool> =
    listOf(listTool(context), getTool(context), deleteTool(context), numberTool(context))

private fun listTool(context: TelephonyToolContext) =
    CallTool(TelephonyToolNames.LIST_VOICEMAILS, LIST_DESCRIPTION, listSchema) { arguments ->
        val paging = telephonyPagingOf(ContactArgumentReader(context.calls.strict(arguments)))
        val rows = context.deps.voicemails.list(paging.limit + 1, paging.offset)
        val page = rows.take(paging.limit)
        val items = voicemailsJson(context, page)
        val result =
            buildJsonObject {
                putJsonArray("voicemails") { items.forEach { add(it) } }
                put("offset", paging.offset)
                put("has_more", rows.size > paging.limit)
            }
        McpToolUtils.untrustedTextResult(result.toString())
    }

private fun getTool(context: TelephonyToolContext) =
    CallTool(TelephonyToolNames.GET_VOICEMAIL, GET_DESCRIPTION, getSchema) { arguments ->
        val values = context.calls.strict(arguments)
        val reader = ContactArgumentReader(values)
        val id = reader.requireId("voicemail_id")
        val target = if ("location_id" in values || "path" in values) targetOf(reader) else null
        val row = context.deps.voicemails.get(id) ?: telephonyFail(NOT_FOUND_MESSAGE)
        val bytes = target?.let { (location, path) -> context.deps.voicemails.saveAudio(id, location, path) }
        val result =
            buildJsonObject {
                put("voicemail", voicemailsJson(context, listOf(row)).single())
                put("audio_bytes", bytes)
            }
        McpToolUtils.untrustedTextResult(result.toString())
    }

private fun deleteTool(context: TelephonyToolContext) =
    CallTool(TelephonyToolNames.DELETE_VOICEMAIL, DELETE_DESCRIPTION, deleteSchema) { arguments ->
        val reader = ContactArgumentReader(context.calls.strict(arguments))
        context.calls.requireConfirm(reader)
        val id = reader.requireId("voicemail_id")
        if (context.deps.voicemails.delete(id) == 0) telephonyFail(NOT_FOUND_MESSAGE)
        McpToolUtils.textResult(buildJsonObject { put("status", "deleted") }.toString())
    }

private fun numberTool(context: TelephonyToolContext) =
    CallTool(TelephonyToolNames.VOICEMAIL_NUMBER, NUMBER_DESCRIPTION, numberSchema) { arguments ->
        context.calls.strict(arguments)
        val sims = context.calls.unwrap(context.calls.manager.listAccounts())
        val numbers = sims.map { context.deps.voicemails.voicemailNumber(it.accountId) }
        val resolver = context.deps.calls.callPartyResolver
        val parties = resolver.resolve(numbers.map { it.number }, omitModelNames = false)
        val result =
            buildJsonObject {
                putJsonArray("sims") {
                    sims.forEachIndexed { index, sim ->
                        addJsonObject {
                            put("account_id", sim.accountId)
                            put("sim_slot", sim.simSlot)
                            put("number", parties[index].number)
                            put("alpha_tag", numbers[index].alphaTag)
                        }
                    }
                }
            }
        McpToolUtils.untrustedTextResult(result.toString())
    }

/** `location_id` and `path`, both required once either is given. */
private fun targetOf(reader: ContactArgumentReader): Pair<String, String> {
    val location = reader.requireString("location_id")
    val path = reader.requireString("path")
    if (path.isBlank()) ContactArgumentReader.invalid("path", "must not be blank")
    return location to path
}

/** Each row as JSON, its number through the call parties and its transcription through the Privacy Mode gate. */
private suspend fun voicemailsJson(
    context: TelephonyToolContext,
    rows: List<VoicemailRow>,
): List<JsonObject> {
    val resolver = context.deps.calls.callPartyResolver
    val parties = resolver.resolve(rows.map { it.number }, omitModelNames = false)
    val transcriptions =
        context.privacy.privacyToolGate.texts(rows.map { it.transcription to "voicemail_transcription" })
    return rows.mapIndexed { index, row ->
        buildJsonObject {
            put("voicemail_id", row.voicemailId)
            put("number", parties[index].number)
            contactOf(parties[index].contact?.contactId, parties[index].contact?.displayName)
            put("date", Instant.ofEpochMilli(row.dateMillis).toString())
            put("duration_seconds", row.durationSeconds)
            put("read", row.read)
            put("transcription", transcriptions[index])
            put("has_audio", row.hasAudio)
            put("mime_type", row.mimeType)
        }
    }
}

private fun JsonObjectBuilder.contactOf(
    contactId: Long?,
    displayName: String?,
) {
    if (contactId == null) {
        put("contact", JsonNull)
    } else {
        putJsonObject("contact") {
            put("contact_id", contactId)
            put("display_name", displayName)
        }
    }
}

private const val NOT_FOUND_MESSAGE = "voicemail_id not found"

private const val DENIED_SENTENCE =
    "Android allows this only to the default phone app and carrier apps; otherwise refused."

private const val LIST_DESCRIPTION =
    "Lists the voicemails, newest first: voicemail_id, number, contact, date, duration_seconds, read, transcription, " +
        "has_audio and mime_type, then offset and has_more; 'limit' 1 to 200 (default 50), 'offset' from 0. " +
        DENIED_SENTENCE

private const val GET_DESCRIPTION =
    "Returns one voicemail ('voicemail_id') and, with 'location_id' and 'path' (a storage location and a relative " +
        "file path, see list_storage_locations), saves its audio there and returns audio_bytes. $DENIED_SENTENCE"

private const val DELETE_DESCRIPTION =
    "Deletes the voicemail 'voicemail_id'. Returns status: deleted. $DENIED_SENTENCE $CONTACT_CONFIRM_SENTENCE"

private const val NUMBER_DESCRIPTION =
    "Returns each SIM's voicemail number: account_id, sim_slot, number and alpha_tag (the carrier's label), null " +
        "when the carrier does not provide them. Needs only the Calls permission."

private val listSchema =
    ToolSchema(properties = buildJsonObject { telephonyPaging("Voicemails") }, required = emptyList())

private val getSchema =
    ToolSchema(
        properties =
            buildJsonObject {
                voicemailId()
                telephonyProperty("location_id", "string", "Storage location to save the audio in")
                telephonyProperty("path", "string", "Relative file path for the audio (e.g., 'voicemail/1.amr')")
            },
        required = listOf("voicemail_id"),
    )

private val deleteSchema =
    ToolSchema(
        properties =
            buildJsonObject {
                voicemailId()
                telephonyConfirm(CONTACT_CONFIRM_SENTENCE)
            },
        required = listOf("voicemail_id", "confirm"),
    )

private val numberSchema = ToolSchema(properties = buildJsonObject { }, required = emptyList())

private fun JsonObjectBuilder.voicemailId() {
    putJsonObject("voicemail_id") {
        put("type", "integer")
        put("minimum", 1)
        put("description", "The voicemail_id of list_voicemails")
    }
}
