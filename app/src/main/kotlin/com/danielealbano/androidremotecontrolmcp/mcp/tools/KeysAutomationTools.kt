package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.services.mcp.KeysAutomationToolDeps
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Registers the keys and input methods tools (Settings, MCP Tools category "Keys & input methods") and the automation
 * tools (category "Automation"), each one only when [perms] enables it.
 */
fun registerKeysAutomationTools(
    registrar: LoggedToolRegistrar,
    deps: KeysAutomationToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    registerKeyAndInputMethodTools(registrar, deps, toolNamePrefix, perms)
    registerAutomationTools(registrar, deps, toolNamePrefix, perms)
}

private fun registerKeyAndInputMethodTools(
    registrar: LoggedToolRegistrar,
    deps: KeysAutomationToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    val ime = deps.inputMethodController
    if (perms.isToolEnabled(PressKeyCodeHandler.TOOL_NAME)) {
        PressKeyCodeHandler(deps.keyCodeCatalog, deps.mediaKeyDispatcher, deps.elevated)
            .register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ListKeyCodesHandler.TOOL_NAME)) {
        ListKeyCodesHandler(deps.keyCodeCatalog).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ListInputMethodsHandler.TOOL_NAME)) {
        ListInputMethodsHandler(ime).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(SetInputMethodHandler.TOOL_NAME)) {
        SetInputMethodHandler(ime, deps.elevated).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(SetInputMethodEnabledHandler.TOOL_NAME)) {
        SetInputMethodEnabledHandler(ime, deps.elevated).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ShowInputMethodPickerHandler.TOOL_NAME)) {
        ShowInputMethodPickerHandler(ime).register(registrar, toolNamePrefix)
    }
}

private fun registerAutomationTools(
    registrar: LoggedToolRegistrar,
    deps: KeysAutomationToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    if (perms.isToolEnabled(RunTaskerTaskHandler.TOOL_NAME)) {
        RunTaskerTaskHandler(deps.taskerClient).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ListTaskerTasksHandler.TOOL_NAME)) {
        ListTaskerTasksHandler(deps.taskerClient).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(StartVoiceAssistantHandler.TOOL_NAME)) {
        StartVoiceAssistantHandler(deps.intentDispatcher, deps.assistantResolver).register(registrar, toolNamePrefix)
    }
}

/** The results of the family's elevated commands, whose output is text from outside the server. */
internal object KeysElevatedResults {
    /** [summary] alone when the command printed nothing, else followed by its output, marked untrusted. */
    fun success(
        summary: String,
        result: ElevatedCommandResult,
    ): CallToolResult =
        if (result.output.isBlank()) {
            McpToolUtils.textResult(summary)
        } else {
            McpToolUtils.untrustedTextResult("$summary\n${outputSection(result)}")
        }

    /** An error result: [summary], then the command's exit code and output, marked untrusted. */
    fun failure(
        summary: String,
        result: ElevatedCommandResult,
    ): CallToolResult =
        CallToolResult(
            content =
                listOf(
                    TextContent(
                        text =
                            "${McpToolUtils.UNTRUSTED_CONTENT_WARNING}\n$summary (exit code ${result.exitCode})\n" +
                                outputSection(result),
                    ),
                ),
            isError = true,
        )

    private fun outputSection(result: ElevatedCommandResult): String {
        val cut = if (result.truncated) " (truncated)" else ""
        return "Command output$cut:\n${result.output.trimEnd()}"
    }
}

/** Adds the property [name] of JSON [type] with [description] to a tool's input schema. */
internal fun JsonObjectBuilder.putKeysProperty(
    name: String,
    type: String,
    description: String,
) = putJsonObject(name) {
    put("type", type)
    put("description", description)
}
