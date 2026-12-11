package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.mcp.DisplayToolDeps
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** How much of a failed elevated command's output an error message quotes. */
private const val MAX_QUOTED_OUTPUT = 300

/** The elevated command that turns the screen on. */
internal const val WAKE_UP_COMMAND = "input keyevent KEYCODE_WAKEUP"

/** The elevated command that turns the screen off. */
internal const val SLEEP_COMMAND = "input keyevent KEYCODE_SLEEP"

/** The error of a tool that needs the accessibility service. */
internal const val ACCESSIBILITY_NOT_ENABLED =
    "Accessibility service not enabled. Please enable it in Android Settings > Accessibility."

/**
 * Runs [command] through the elevated shell (Shizuku or root, with the elevated shell rules and approval) and returns
 * its result; a non-zero exit fails with the start of its output.
 */
internal suspend fun runElevatedOrFail(
    elevated: ElevatedCommandRunner,
    command: String,
    justification: String,
): ElevatedCommandResult {
    val result = elevated.run(command, justification)
    if (result.exitCode != 0) {
        throw McpToolException.ActionFailed(
            "'$command' failed (exit ${result.exitCode}): ${result.output.take(MAX_QUOTED_OUTPUT)}",
        )
    }
    return result
}

/**
 * Turns the screen on: with a wake lock first, then with the elevated wake-up key when Android ignores the wake lock.
 *
 * @return how the screen was turned on, for the tool's answer.
 */
internal suspend fun turnScreenOn(deps: DisplayToolDeps): String =
    when {
        deps.power.state().interactive -> {
            "The screen was already on"
        }

        deps.power.wakeUp() -> {
            "Screen turned on"
        }

        else -> {
            runElevatedOrFail(deps.elevated, WAKE_UP_COMMAND, "Turn the screen on as the agent asked")
            "Screen turned on with the elevated wake-up key (Android ignored the app's wake lock)"
        }
    }

/** An input schema with no parameters. */
internal fun noParamsSchema(): ToolSchema = ToolSchema(properties = buildJsonObject {}, required = listOf())

/** Adds an integer property [name] described by [description] to a schema's properties. */
internal fun JsonObjectBuilder.integerProperty(
    name: String,
    description: String,
) {
    putJsonObject(name) {
        put("type", "integer")
        put("description", description)
    }
}

/** Adds a boolean property [name] described by [description] to a schema's properties. */
internal fun JsonObjectBuilder.booleanProperty(
    name: String,
    description: String,
) {
    putJsonObject(name) {
        put("type", "boolean")
        put("description", description)
    }
}

/** Adds a string property [name] described by [description], limited to [values] when given, to a schema. */
internal fun JsonObjectBuilder.stringProperty(
    name: String,
    description: String,
    values: List<String> = emptyList(),
) {
    putJsonObject(name) {
        put("type", "string")
        put("description", description)
        if (values.isNotEmpty()) putJsonArray("enum") { values.forEach { add(it) } }
    }
}

/**
 * Registers the display and power tools (screen power, lock screen, display settings, screen capture) with
 * [registrar], each one only when enabled in [perms].
 */
fun registerDisplayTools(
    registrar: LoggedToolRegistrar,
    deps: DisplayToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    val handlers =
        displayPowerHandlers(deps) + displaySettingsHandlers(deps) + displayCaptureHandlers(deps)
    handlers
        .filter { perms.isToolEnabled(it.toolName) }
        .forEach { it.register(registrar, toolNamePrefix) }
}

/** A display tool handler as [registerDisplayTools] registers it. */
interface DisplayToolHandler {
    /** The tool name, without prefix. */
    val toolName: String

    /** Registers the tool on [registrar] under [toolNamePrefix] + [toolName]. */
    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    )
}
