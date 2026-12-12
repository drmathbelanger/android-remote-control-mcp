package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.keys.KeyCodeCatalog
import com.danielealbano.androidremotecontrolmcp.services.keys.KeyCodeInfo
import com.danielealbano.androidremotecontrolmcp.services.keys.MediaKeyDispatcher
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// ─────────────────────────────────────────────────────────────────────────────
// press_key_code
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `press_key_code`: presses any Android key, by `KEYCODE_*` name or by number.
 *
 * A media session key ([KeyCodeInfo.mediaSessionKey]) without `long_press` goes to the media session through
 * [MediaKeyDispatcher], without elevation; every other key, and a long press of any key, runs
 * `input keyevent [--longpress] <code>...` through the [ElevatedCommandRunner]. Only the validated key number enters
 * the command line.
 */
class PressKeyCodeHandler(
    private val catalog: KeyCodeCatalog,
    private val mediaKeys: MediaKeyDispatcher,
    private val elevated: ElevatedCommandRunner,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val key = resolveKey(arguments)
        val longPress = McpToolUtils.optionalBoolean(arguments, PARAM_LONG_PRESS, false)
        val presses =
            ShellArgs.boundedInt(McpToolUtils.optionalInt(arguments, PARAM_REPEAT, 1), 1..MAX_REPEAT, PARAM_REPEAT)
        return if (key.mediaSessionKey && !longPress) {
            pressMediaKey(key, presses)
        } else {
            pressWithShell(key, longPress, presses)
        }
    }

    private fun resolveKey(arguments: JsonObject?): KeyCodeInfo {
        val hasName = arguments?.containsKey(PARAM_KEY) == true
        if (hasName == (arguments?.containsKey(PARAM_KEY_CODE) == true)) {
            throw McpToolException.InvalidParams(
                "Give exactly one of '$PARAM_KEY' (a KEYCODE_* name) or '$PARAM_KEY_CODE' (its number)",
            )
        }
        return if (hasName) keyByName(McpToolUtils.requireString(arguments, PARAM_KEY)) else keyByCode(arguments)
    }

    private fun keyByName(name: String): KeyCodeInfo {
        ShellArgs.matching(name, KEY_NAME, "a key name such as 'KEYCODE_VOLUME_UP' or 'VOLUME_UP'", PARAM_KEY)
        return catalog.byName(name)
            ?: throw McpToolException.InvalidParams("Unknown key '$name': the list_key_codes tool lists the names")
    }

    private fun keyByCode(arguments: JsonObject?): KeyCodeInfo {
        val code = McpToolUtils.requireInt(arguments, PARAM_KEY_CODE)
        return catalog.byCode(code)
            ?: throw McpToolException.InvalidParams(
                "Unknown key code $code: the list_key_codes tool lists the codes this phone knows",
            )
    }

    private fun pressMediaKey(
        key: KeyCodeInfo,
        presses: Int,
    ): CallToolResult {
        if (!mediaKeys.press(key.code, presses)) {
            throw McpToolException.ActionFailed("Android's audio service is not available to send the media key")
        }
        return McpToolUtils.textResult("Pressed ${key.name}${timesText(presses)} as a media key (no elevation)")
    }

    private suspend fun pressWithShell(
        key: KeyCodeInfo,
        longPress: Boolean,
        presses: Int,
    ): CallToolResult {
        val flag = if (longPress) " --longpress" else ""
        val command = "input keyevent$flag ${List(presses) { key.code }.joinToString(" ")}"
        val pressed = "${if (longPress) "Long-pressed" else "Pressed"} ${key.name}${timesText(presses)}"
        val result = elevated.run(command, "$pressed as the agent asked")
        return if (result.exitCode == 0) {
            KeysElevatedResults.success("$pressed (elevated shell)", result)
        } else {
            KeysElevatedResults.failure("input keyevent failed for ${key.name}", result)
        }
    }

    private fun timesText(presses: Int): String = if (presses == 1) "" else " $presses times"

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Presses any Android key by KEYCODE_* name or number (volume, power, camera, media, D-pad...). " +
                    "Media keys go to the playing app without elevation; other keys and long presses need the " +
                    "elevated shell (Shizuku or root, Settings > Shell). On some phones the first presses of a " +
                    "burst of volume keys only open the volume panel.",
            inputSchema =
                ToolSchema(
                    properties =
                        buildJsonObject {
                            putKeysProperty(PARAM_KEY, "string", "Key name, e.g. 'KEYCODE_VOLUME_UP' or 'VOLUME_UP'")
                            putKeysProperty(PARAM_KEY_CODE, "integer", "Key number instead of 'key', e.g. 24")
                            putKeysProperty(PARAM_LONG_PRESS, "boolean", "Hold the key (elevated). Default false")
                            putJsonObject(PARAM_REPEAT) {
                                put("type", "integer")
                                put("minimum", 1)
                                put("maximum", MAX_REPEAT)
                                put("description", "Number of presses. Default 1")
                            }
                        },
                    required = listOf(),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "press_key_code"
        const val PARAM_KEY = "key"
        const val PARAM_KEY_CODE = "key_code"
        const val PARAM_LONG_PRESS = "long_press"
        const val PARAM_REPEAT = "repeat"
        const val MAX_REPEAT = 20
        private val KEY_NAME = Regex("[A-Za-z0-9_]{1,64}")
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// list_key_codes
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `list_key_codes`: the `KEYCODE_*` names this phone knows with their numbers, optionally only
 * those whose name contains `filter`, and which of them are media keys (pressed without elevation).
 */
class ListKeyCodesHandler(
    private val catalog: KeyCodeCatalog,
) {
    fun execute(arguments: JsonObject?): CallToolResult {
        val filter = McpToolUtils.optionalString(arguments, PARAM_FILTER, "").trim()
        if (filter.length > MAX_FILTER_LENGTH) {
            throw McpToolException.InvalidParams(
                "Parameter '$PARAM_FILTER' must be at most $MAX_FILTER_LENGTH characters",
            )
        }
        val keys = catalog.all().filter { it.name.contains(filter, ignoreCase = true) }
        val json =
            buildJsonObject {
                put("count", keys.size)
                putJsonObject("keys") { keys.forEach { put(it.name, it.code) } }
                putJsonArray("media_keys") { keys.filter { it.mediaSessionKey }.forEach { add(it.name) } }
            }
        return McpToolUtils.textResult(json.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Lists the key names press_key_code accepts on this phone, with their numbers; media_keys are " +
                    "pressed without elevation.",
            inputSchema =
                ToolSchema(
                    properties =
                        buildJsonObject {
                            putKeysProperty(PARAM_FILTER, "string", "Only names containing this text, e.g. 'VOLUME'")
                        },
                    required = listOf(),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "list_key_codes"
        const val PARAM_FILTER = "filter"
        const val MAX_FILTER_LENGTH = 64
    }
}
