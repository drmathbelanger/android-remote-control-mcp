package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.mcp.IDEMPOTENCY_KEY_ARGUMENT
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.mcp.PrivacyToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.SmsToolDeps
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsError
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject

/** One SMS tool: its un-prefixed name, description, input schema and handler. */
internal class SmsTool(
    val name: String,
    val description: String,
    val schema: ToolSchema,
    val execute: suspend (arguments: JsonObject?) -> CallToolResult,
)

/**
 * What every SMS tool handler shares: the strict arguments (refusing unresolved placeholders only with Privacy Mode
 * on), `confirm`, the error mapping, the keyed sends through the
 * [com.danielealbano.androidremotecontrolmcp.mcp.IdempotencyStore], and Privacy Mode for the results.
 */
internal class SmsToolContext(
    val sms: SmsToolDeps,
    val privacy: PrivacyToolDeps,
    val prefix: String,
) {
    /** The arguments with every known placeholder resolved; with Privacy Mode on, an unresolved one is refused. */
    suspend fun strict(arguments: JsonObject?): JsonObject =
        StrictArguments.substitute(
            arguments ?: JsonObject(emptyMap()),
            privacy.placeholderSubstitutor,
            refuseUnresolved = sms.privacyModeManager.currentConfig().enabled,
        )

    /** Privacy Mode as it applies to one result, read once per call. */
    suspend fun resultPrivacy(): SmsPrivacy =
        SmsPrivacy(sms.partyResolver, privacy.privacyToolGate, sms.privacyModeManager.currentConfig().enabled)

    /** Anything but the JSON boolean true refuses the action. */
    fun requireConfirm(arguments: ContactArgumentReader) {
        if (arguments.optionalBoolean("confirm") != true) {
            ContactArgumentReader.invalid("confirm", "must be true, set ONLY after the user explicitly asked for this")
        }
    }

    /** The service's value, or the tool error of its failure (never with a cause). */
    fun <T> unwrap(result: Result<T>): T = result.getOrElse { throw smsToolError(it, prefix) }

    /**
     * Runs a keyed tool: its `idempotency_key` (1 to 200 characters) and arguments as received go to the store, which
     * runs [block] once per key, so a retry gets the recorded result and never sends again.
     */
    suspend fun keyed(
        toolName: String,
        arguments: JsonObject?,
        block: suspend (arguments: JsonObject, markStarted: () -> Boolean) -> CallToolResult,
    ): CallToolResult {
        val received = arguments ?: JsonObject(emptyMap())
        val key = ContactArgumentReader(received).requireString(IDEMPOTENCY_KEY_ARGUMENT)
        if (key.length !in 1..CONTACT_KEY_MAX_LENGTH) {
            ContactArgumentReader.invalid(IDEMPOTENCY_KEY_ARGUMENT, "must be 1 to $CONTACT_KEY_MAX_LENGTH characters")
        }
        return sms.idempotencyStore.runOnce(toolName, key, received) { markStarted ->
            block(strict(received), markStarted)
        }
    }
}

/** The tool error of an SMS failure. It carries no cause: the SDK logs a tool exception with its cause chain. */
internal fun smsToolError(
    error: Throwable,
    prefix: String,
): Exception =
    when (error) {
        is SmsError.PermissionDenied -> {
            val permission = error.permission
            McpToolException.PermissionDenied(
                "$permission is not granted: allow it in Android Settings, Apps, Android Remote Control MCP, " +
                    "Permissions, or run adb shell pm grant ${error.packageName} android.permission.$permission",
            )
        }

        is SmsError.NotFound -> {
            McpToolException.ActionFailed("No message has this id")
        }

        is SmsError.NotDefaultSmsApp -> {
            McpToolException.ActionFailed(notDefaultMessage(error.defaultPackage))
        }

        is SmsError.SimNotFound -> {
            McpToolException.ActionFailed("account_id is not an active SIM: see ${prefix}${SmsToolNames.APP_STATUS}")
        }

        is SmsError.NoSim -> {
            McpToolException.ActionFailed("No active SIM can send messages")
        }

        is SmsError.SimChoiceNeeded -> {
            McpToolException.ActionFailed(
                "Several SIMs are active and none is the default for SMS: pass account_id (see " +
                    "${prefix}${SmsToolNames.APP_STATUS})",
            )
        }

        is SmsError.TooLarge -> {
            McpToolException.ActionFailed(
                "The MMS is ${error.sizeBytes} bytes, over the carrier limit of ${error.limitBytes} bytes: send " +
                    "smaller or fewer attachments",
            )
        }

        is SmsError.Unreadable -> {
            McpToolException.ActionFailed("The SMS provider could not be read")
        }

        else -> {
            McpToolException.ActionFailed("Android refused the SMS action")
        }
    }

private fun notDefaultMessage(defaultPackage: String?): String =
    "Android lets only the default SMS app (now ${defaultPackage ?: "none"}) mark messages read or delete them, " +
        "and this app is not it: do it in that app"

/** Registers every enabled SMS tool. */
fun registerSmsTools(
    registrar: LoggedToolRegistrar,
    sms: SmsToolDeps,
    privacy: PrivacyToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    val context = SmsToolContext(sms, privacy, toolNamePrefix)
    (smsReadTools(context) + smsActionTools(context))
        .filter { perms.isToolEnabled(it.name) }
        .forEach { tool ->
            registrar.addTool(tool.name, "$toolNamePrefix${tool.name}", tool.description, tool.schema) { request ->
                tool.execute(request.arguments)
            }
        }
}
