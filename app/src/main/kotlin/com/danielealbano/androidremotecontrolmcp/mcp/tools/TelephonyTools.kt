package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.SimAccount
import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.calls.CallsError
import com.danielealbano.androidremotecontrolmcp.services.mcp.PrivacyToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.TelephonyToolDeps
import com.danielealbano.androidremotecontrolmcp.services.telephony.InCallAudioController
import kotlinx.coroutines.CancellationException

internal object TelephonyToolNames {
    const val ADD_LOG_ENTRY = "add_call_log_entry"
    const val DELETE_LOG_ENTRIES = "delete_call_log_entries"
    const val SEND_USSD = "send_ussd"
    const val AUDIO_STATE = "get_call_audio_state"
    const val SPEAKERPHONE = "set_call_speakerphone"
    const val MUTED = "set_call_muted"
    const val SEND_DTMF = "send_dtmf"
    const val LIST_BLOCKED = "list_blocked_numbers"
    const val BLOCK = "block_number"
    const val UNBLOCK = "unblock_number"
    const val LIST_VOICEMAILS = "list_voicemails"
    const val GET_VOICEMAIL = "get_voicemail"
    const val DELETE_VOICEMAIL = "delete_voicemail"
    const val VOICEMAIL_NUMBER = "get_voicemail_number"
}

/**
 * What every advanced calls tool handler shares: the calls tools' [CallToolContext] (strict arguments, `confirm`, the
 * calls error mapping and the keyed runs), the telephony services, the Privacy Mode gate for carrier text and the
 * in-call audio logic.
 */
internal class TelephonyToolContext(
    val deps: TelephonyToolDeps,
    val privacy: PrivacyToolDeps,
    prefix: String,
) {
    val calls = CallToolContext(deps.calls, privacy, prefix)

    val audio = InCallAudioController(deps.inCallAudio, deps.callCompanion)

    val prefix: String get() = calls.prefix

    /** The SIM named by [accountId]; an unknown one is refused like in the calls tools. */
    suspend fun simFor(accountId: Long): SimAccount {
        val accounts = calls.unwrap(calls.manager.listAccounts())
        return accounts.firstOrNull { it.accountId.toLong() == accountId }
            ?: throw callToolError(CallsError.AccountNotFound(), prefix)
    }
}

/**
 * Registers every enabled advanced calls tool (category "Calls (advanced)"). The Android accesses each tool needs are
 * checked when it runs, and a missing one is refused with the way to grant it.
 */
fun registerTelephonyTools(
    registrar: LoggedToolRegistrar,
    telephony: TelephonyToolDeps,
    privacy: PrivacyToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    val context = TelephonyToolContext(telephony, privacy, toolNamePrefix)
    val tools =
        callLogWriteTools(context) + ussdTools(context) + inCallAudioTools(context) + blockedNumberTools(context) +
            voicemailTools(context)
    tools
        .filter { perms.isToolEnabled(it.name) }
        .forEach { tool ->
            registrar.addTool(tool.name, "$toolNamePrefix${tool.name}", tool.description, tool.schema) { request ->
                tool.execute(request.arguments)
            }
        }
}

/** Refuses the call: an access Android does not give this app. */
internal fun telephonyRefuse(message: String): Nothing = throw McpToolException.PermissionDenied(message)

/** Fails the call: Android did not do it. */
internal fun telephonyFail(message: String): Nothing = throw McpToolException.ActionFailed(message)

/** A keyed call whose `markStarted` returned false: nothing was done (see [CallToolContext.keyed]). */
internal fun telephonyNotStarted(what: String): Nothing =
    throw CancellationException("The $what cancelled before anything was done")
