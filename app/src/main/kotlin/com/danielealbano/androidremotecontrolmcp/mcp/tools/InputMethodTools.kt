package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.inputmethods.InputMethodController
import com.danielealbano.androidremotecontrolmcp.services.inputmethods.InputMethodControllerImpl
import com.danielealbano.androidremotecontrolmcp.services.inputmethods.InputMethodEntry
import com.danielealbano.androidremotecontrolmcp.services.inputmethods.PickerOutcome
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val PARAM_ID = "id"
private const val PARAM_ENABLED = "enabled"
private const val ID_DESCRIPTION = "Input method id from list_input_methods, e.g. 'com.example.ime/.ImeService'"

/**
 * The installed input method the `id` argument names: validated as a component (`package/class`), then looked up among
 * the installed input methods, so only an id Android reported enters a command line.
 */
private fun requireInstalledInputMethod(
    controller: InputMethodController,
    arguments: JsonObject?,
): InputMethodEntry {
    val id = ShellArgs.component(McpToolUtils.requireString(arguments, PARAM_ID), PARAM_ID)
    return controller.list().firstOrNull { it.id == id }
        ?: throw McpToolException.InvalidParams(
            "No installed input method has the id '$id': the list_input_methods tool lists them",
        )
}

// ─────────────────────────────────────────────────────────────────────────────
// list_input_methods
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `list_input_methods`: the installed keyboards, which are enabled, and the current one. */
class ListInputMethodsHandler(
    private val controller: InputMethodController,
) {
    @Suppress("UnusedParameter")
    fun execute(arguments: JsonObject?): CallToolResult {
        val entries = controller.list()
        val json =
            buildJsonObject {
                put("current", entries.firstOrNull { it.current }?.id ?: controller.currentId())
                putJsonArray("input_methods") {
                    entries.forEach { entry ->
                        addJsonObject {
                            put("id", entry.id)
                            put("package_name", entry.packageName)
                            put("label", entry.label)
                            put("enabled", entry.enabled)
                            put("current", entry.current)
                            put("system", entry.system)
                        }
                    }
                }
            }
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description = "Lists the installed keyboards (input methods): id, label, enabled, current.",
            inputSchema = ToolSchema(properties = buildJsonObject {}, required = listOf()),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "list_input_methods"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// set_input_method
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `set_input_method`: switches the keyboard to an enabled input method, through the
 * accessibility service's soft keyboard controller first (no elevation), else with `ime set` in the elevated shell,
 * then checks the keyboard in use.
 */
class SetInputMethodHandler(
    private val controller: InputMethodController,
    private val elevated: ElevatedCommandRunner,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val entry = requireInstalledInputMethod(controller, arguments)
        if (!entry.current && !entry.enabled) {
            throw McpToolException.ActionFailed(
                "${entry.id} is not enabled: enable it first with the set_input_method_enabled tool",
            )
        }
        return when {
            entry.current -> {
                McpToolUtils.textResult("${entry.id} is already the current input method")
            }

            controller.switchWithAccessibility(entry.id) -> {
                McpToolUtils.textResult("Input method set to ${entry.id} (accessibility service)")
            }

            else -> {
                switchWithShell(entry)
            }
        }
    }

    private suspend fun switchWithShell(entry: InputMethodEntry): CallToolResult {
        val result = elevated.run("ime set ${ShellArgs.quote(entry.id)}", "Switch the keyboard to ${entry.id}")
        return if (controller.currentId() == entry.id) {
            KeysElevatedResults.success("Input method set to ${entry.id} (elevated shell)", result)
        } else {
            KeysElevatedResults.failure("ime set did not switch the keyboard to ${entry.id}", result)
        }
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Switches the keyboard to an enabled input method. Uses the accessibility service, else the " +
                    "elevated shell (ime set).",
            inputSchema =
                ToolSchema(
                    properties = buildJsonObject { putKeysProperty(PARAM_ID, "string", ID_DESCRIPTION) },
                    required = listOf(PARAM_ID),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "set_input_method"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// set_input_method_enabled
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `set_input_method_enabled`: enables or disables an installed input method with
 * `ime enable|disable` in the elevated shell, then checks the enabled list.
 */
class SetInputMethodEnabledHandler(
    private val controller: InputMethodController,
    private val elevated: ElevatedCommandRunner,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val entry = requireInstalledInputMethod(controller, arguments)
        if (arguments?.containsKey(PARAM_ENABLED) != true) {
            throw McpToolException.InvalidParams("Missing required parameter: '$PARAM_ENABLED'")
        }
        val enable = McpToolUtils.optionalBoolean(arguments, PARAM_ENABLED, false)
        val state = if (enable) "enabled" else "disabled"
        if (entry.enabled == enable) return McpToolUtils.textResult("${entry.id} is already $state")
        val verb = if (enable) "enable" else "disable"
        val result =
            elevated.run("ime $verb ${ShellArgs.quote(entry.id)}", "${verb.titleCase()} the keyboard ${entry.id}")
        val now = controller.list().firstOrNull { it.id == entry.id }?.enabled
        return if (now == enable) {
            KeysElevatedResults.success("Input method ${entry.id} $state (elevated shell)", result)
        } else {
            KeysElevatedResults.failure("ime $verb did not change ${entry.id}", result)
        }
    }

    private fun String.titleCase(): String = replaceFirstChar { it.uppercaseChar() }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description = "Enables or disables an installed keyboard (input method). Needs the elevated shell.",
            inputSchema =
                ToolSchema(
                    properties =
                        buildJsonObject {
                            putKeysProperty(PARAM_ID, "string", ID_DESCRIPTION)
                            putKeysProperty(PARAM_ENABLED, "boolean", "true to enable, false to disable")
                        },
                    required = listOf(PARAM_ID, PARAM_ENABLED),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "set_input_method_enabled"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// show_input_method_picker
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `show_input_method_picker`: opens Android's keyboard picker on the phone, and answers that it is
 * open only once the accessibility service saw the picker's window ([PickerOutcome.SHOWN]).
 */
class ShowInputMethodPickerHandler(
    private val controller: InputMethodController,
) {
    @Suppress("UnusedParameter")
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val outcome = controller.showPicker()
        if (outcome != PickerOutcome.SHOWN) throw pickerError(outcome)
        return McpToolUtils.textResult("The keyboard picker is open on the phone (its window was seen on the screen)")
    }

    private fun pickerError(outcome: PickerOutcome): McpToolException =
        when (outcome) {
            PickerOutcome.NO_ACCESSIBILITY -> {
                McpToolException.PermissionDenied(
                    "Accessibility service not enabled: the app needs it to open its picker screen from the " +
                        "background and to see the picker. Enable it in Android Settings > Accessibility.",
                )
            }

            PickerOutcome.NOT_STARTED -> {
                McpToolException.ActionFailed("Android did not start the app's keyboard picker screen")
            }

            PickerOutcome.NO_FOCUS -> {
                McpToolException.ActionFailed(
                    "The keyboard picker did not appear: the app's picker screen never got the focus. The screen " +
                        "must be on and unlocked, with no other window holding the focus.",
                )
            }

            PickerOutcome.IGNORED, PickerOutcome.SHOWN -> {
                McpToolException.ActionFailed(
                    "The keyboard picker did not appear: Android ignored the request, no picker window was seen " +
                        "within ${InputMethodControllerImpl.PICKER_TIMEOUT_MS / MILLIS_PER_SECOND} seconds.",
                )
            }
        }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description = "Opens Android's keyboard picker on the phone, where a keyboard is chosen by touch.",
            inputSchema = ToolSchema(properties = buildJsonObject {}, required = listOf()),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "show_input_method_picker"
        private const val MILLIS_PER_SECOND = 1_000L
    }
}
