package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.telephony.TelephonyManager
import com.danielealbano.androidremotecontrolmcp.mcp.IdempotencyStore.RecordedFailure
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.telephony.USSD_TIMEOUT_MS
import com.danielealbano.androidremotecontrolmcp.services.telephony.UssdReply
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val MS_PER_SECOND = 1_000L

/** A USSD code: starts with `*` or `#`, ends with `#`, digits `*` and `#` only, 2 to 64 characters. */
private val USSD_CODE = Regex("^[*#][0-9*#]{0,62}#$")

/** A code's procedure prefix and service code (3GPP TS 22.030): `**`, `*#`, `##`, `*` or `#`, then 2 or 3 digits. */
private val SERVICE_CODE = Regex("^(?:\\*\\*|\\*#|##|\\*|#)(\\d{2,3})(?:[*#].*)?$")

/**
 * The supplementary service codes `send_ussd` refuses, since Android would run them as call settings rather than send
 * them to the network: forwarding, barring, waiting, caller id, and the network password, PIN and PUK changes (with
 * the codes Android's IMS stack runs over UT: forwarding with a timer 22, barring of numbers 156 and of anonymous
 * calls 157).
 */
private val SUPPLEMENTARY_SERVICE_CODES =
    setOf(
        "21",
        "22",
        "61",
        "62",
        "67",
        "002",
        "004",
        "33",
        "35",
        "330",
        "331",
        "332",
        "333",
        "351",
        "353",
        "156",
        "157",
        "43",
        "30",
        "31",
        "76",
        "77",
        "03",
        "04",
        "042",
        "05",
        "052",
    )

/** `send_ussd`: keyed, with `confirm`; the answer is carrier text, returned with the warning. */
internal fun ussdTools(context: TelephonyToolContext): List<CallTool> = listOf(sendUssdTool(context))

private fun sendUssdTool(context: TelephonyToolContext) =
    CallTool(TelephonyToolNames.SEND_USSD, ussdDescription(), ussdSchema) { arguments ->
        context.calls.keyed(TelephonyToolNames.SEND_USSD, arguments) { values, markStarted ->
            val reader = ContactArgumentReader(values)
            context.calls.requireConfirm(reader)
            val code = ussdCodeOf(reader)
            val sim = if ("account_id" in values) context.simFor(reader.requireId("account_id")) else null
            if (!markStarted()) telephonyNotStarted("The USSD request was cancelled before it was sent")
            replyResult(context, context.deps.ussdSender.send(code, sim?.accountId))
        }
    }

private fun ussdCodeOf(reader: ContactArgumentReader): String {
    val code = reader.requireString("code")
    if (!USSD_CODE.matches(code)) {
        ContactArgumentReader.invalid("code", "expected a USSD code: * or # first, # last, only digits, * and #")
    }
    val serviceCode = SERVICE_CODE.matchEntire(code)?.groupValues?.get(1)
    if (serviceCode in SUPPLEMENTARY_SERVICE_CODES) ContactArgumentReader.invalid("code", SUPPLEMENTARY_RULE)
    return code
}

private const val SUPPLEMENTARY_RULE =
    "supplementary service codes (call forwarding, barring, waiting, caller id, password, PIN and PUK) are refused: " +
        "change those settings in the phone app"

/** The answer as untrusted carrier text; a failure after sending is recorded, so a retry never sends again. */
private suspend fun replyResult(
    context: TelephonyToolContext,
    reply: UssdReply,
): CallToolResult =
    when (reply) {
        is UssdReply.Answer -> answerResult(context, reply.text)
        is UssdReply.Failed -> recordedFailure(failureMessage(reply.code))
        UssdReply.TimedOut -> recordedFailure(TIMEOUT_MESSAGE)
    }

private fun recordedFailure(message: String): Nothing = throw RecordedFailure(McpToolException.ActionFailed(message))

private suspend fun answerResult(
    context: TelephonyToolContext,
    text: String,
): CallToolResult {
    // The code was sent: a Privacy Mode failure is recorded too, so a retry never sends it again
    val response =
        try {
            context.privacy.privacyToolGate.text(text, "ussd_response")
        } catch (e: McpToolException) {
            throw RecordedFailure(e)
        }
    return McpToolUtils.untrustedTextResult(buildJsonObject { put("response", response) }.toString())
}

private val TIMEOUT_MESSAGE =
    "No USSD answer within ${USSD_TIMEOUT_MS / MS_PER_SECOND} s: the network may still have processed the request"

private fun failureMessage(code: Int): String =
    when (code) {
        TelephonyManager.USSD_ERROR_SERVICE_UNAVAIL -> {
            "The phone's telephony service is unavailable: the USSD request was not sent"
        }

        TelephonyManager.USSD_RETURN_FAILURE -> {
            "The USSD request failed: the network did not complete it, or Android refused it (for example another " +
                "request in progress, or a carrier that does not allow USSD from apps)"
        }

        else -> {
            "Android refused the USSD request (code $code)"
        }
    }

private fun ussdDescription(): String =
    "Sends a USSD code (for example *100# for the balance) and returns the network's answer as response. 'code': " +
        "* or # first, # last, digits * and # only; supplementary service codes (forwarding, barring, waiting, " +
        "caller id, PIN) are refused. 'account_id' picks the SIM (default SIM without it). Waits up to 30 s. " +
        "$CALL_CONFIRM_SENTENCE $CONTACT_KEY_SENTENCE"

private val ussdSchema =
    ToolSchema(
        properties =
            buildJsonObject {
                telephonyProperty("code", "string", "The USSD code, for example *100#")
                telephonyAccount("The SIM to send from, an account_id of list_phone_accounts")
                telephonyKey()
                telephonyConfirm(CALL_CONFIRM_SENTENCE)
            },
        required = listOf("code", "idempotency_key", "confirm"),
    )
