package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.accounts.DeviceAccount
import com.danielealbano.androidremotecontrolmcp.services.accounts.DumpsysAccountParser
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Reads every account of the phone from `dumpsys account`, through the elevated shell. */
internal object HiddenAccounts {
    const val COMMAND = "dumpsys account"

    private const val JUSTIFICATION = "List every account of the phone, including those Android hides from this app"

    /** How much of a failed dump's output the error quotes. */
    private const val ERROR_OUTPUT_CHARS = 500

    /**
     * The accounts the dump lists. A non-zero exit fails the call; its error quotes the start of the output only with
     * Privacy Mode off ([privacyEnabled] false), since the output can hold account names the gate would not see.
     */
    suspend fun read(
        runner: ElevatedCommandRunner,
        privacyEnabled: Boolean,
    ): ElevatedAccounts {
        val result = runner.run(COMMAND, JUSTIFICATION)
        if (result.exitCode != 0) {
            val output = if (privacyEnabled) "" else ": ${result.output.take(ERROR_OUTPUT_CHARS)}"
            throw McpToolException.ActionFailed("'$COMMAND' failed with exit code ${result.exitCode}$output")
        }
        return ElevatedAccounts(DumpsysAccountParser.parse(result.output), result.truncated)
    }
}

/** `list_accounts`: the accounts Android shows this app, and with `include_hidden` every account of the phone. */
internal class ListAccountsHandler(
    private val context: AccountsHealthToolContext,
    private val includeHiddenEnabled: Boolean,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val reader = context.strict(arguments)
        // A disabled parameter is ignored, as get_location ignores a disabled fresh_fix
        val includeHidden = includeHiddenEnabled && (reader.optionalBoolean(PARAM_INCLUDE_HIDDEN) ?: false)
        val privacyEnabled = context.privacyEnabled()
        val visible = visibleAccounts()
        val elevated = if (includeHidden) HiddenAccounts.read(context.deps.elevated, privacyEnabled) else null
        val json = AccountsHealthJson.accounts(visible, elevated, context.privacy.privacyToolGate, privacyEnabled)
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(TOOL_NAME, "$toolNamePrefix$TOOL_NAME", description(), schema()) { request ->
            execute(request.arguments)
        }
    }

    private suspend fun visibleAccounts(): List<DeviceAccount> =
        try {
            context.deps.accountsReader.visibleAccounts()
        } catch (_: SecurityException) {
            throw McpToolException.PermissionDenied("Android refused the account list to this app")
        }

    private fun description(): String {
        val base =
            "Lists the phone's accounts (type, name). Android 8+ returns to an app only the accounts made visible to " +
                "it, so some are missing."
        return if (includeHiddenEnabled) {
            "$base include_hidden=true adds every account of every Android user from 'dumpsys account' through the " +
                "elevated shell (Shizuku or root, the user may have to approve), with visible_to_app and user_id."
        } else {
            base
        }
    }

    private fun schema(): ToolSchema =
        ToolSchema(
            properties =
                buildJsonObject {
                    if (includeHiddenEnabled) {
                        putJsonObject(PARAM_INCLUDE_HIDDEN) {
                            put("type", "boolean")
                            put("description", "Also list the accounts Android hides, via the elevated shell")
                        }
                    }
                },
            required = emptyList(),
        )

    companion object {
        const val TOOL_NAME = "list_accounts"
        const val PARAM_INCLUDE_HIDDEN = "include_hidden"
    }
}
