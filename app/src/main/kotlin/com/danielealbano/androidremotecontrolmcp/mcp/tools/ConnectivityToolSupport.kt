package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** A connectivity tool: its un-prefixed name, how it runs, and how it registers. */
abstract class ConnectivityToolHandler(
    val toolName: String,
) {
    abstract suspend fun execute(arguments: JsonObject?): CallToolResult

    protected abstract fun description(toolNamePrefix: String): String

    protected abstract fun inputSchema(): ToolSchema

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(toolName, "$toolNamePrefix$toolName", description(toolNamePrefix), inputSchema()) { request ->
            execute(request.arguments)
        }
    }
}

/** The input schemas of the connectivity tools. */
internal object ConnectivitySchemas {
    fun of(
        vararg properties: Pair<String, JsonObject>,
        required: List<String> = emptyList(),
    ): ToolSchema = ToolSchema(properties = JsonObject(properties.toMap()), required = required)

    fun boolean(description: String): JsonObject = typed("boolean", description)

    fun string(description: String): JsonObject = typed("string", description)

    fun integer(
        description: String,
        range: LongRange,
    ): JsonObject =
        buildJsonObject {
            put("type", "integer")
            put("description", description)
            put("minimum", range.first)
            put("maximum", range.last)
        }

    fun enum(
        description: String,
        values: List<String>,
    ): JsonObject =
        buildJsonObject {
            put("type", "string")
            put("description", description)
            putJsonArray("enum") { values.forEach { add(it) } }
        }

    private fun typed(
        type: String,
        description: String,
    ): JsonObject =
        buildJsonObject {
            put("type", type)
            put("description", description)
        }
}

/** The PermissionDenied errors of runtime permissions, naming the adb command that grants each. */
internal object ConnectivityPermissions {
    fun denied(
        permissions: List<String>,
        packageName: String,
    ): McpToolException.PermissionDenied =
        McpToolException.PermissionDenied(
            "Missing permission ${permissions.joinToString()}. Grant it in the app's permission settings, or with " +
                permissions.joinToString("; ") { "adb shell pm grant $packageName $it" },
        )
}

/** One elevated command and its result. */
internal class ElevatedRun(
    val command: String,
    val result: ElevatedCommandResult,
)

/**
 * How the connectivity tools run elevated commands and read their outcome. Android's shell commands often exit 0 when
 * they fail (`cmd wifi forget-network` prints "Forget failed"), so the output is read as well as the exit code.
 */
internal object ConnectivityShell {
    private const val OUTPUT_SNIPPET_CHARS = 600
    private const val POLL_INTERVAL_MS = 250L
    private const val ROOT_ONLY_MARKER = "does not have access to"
    private const val SIGNAL_EXIT_BASE = 128
    private const val MAX_SIGNAL = 64

    /** What `cmd` prints, with exit code 0, for a service that has no shell command (Binder.onShellCommand). */
    private const val NO_SHELL_COMMAND = "No shell command implementation"
    private val MISSING_MARKERS = listOf("Unknown command", "Can't find service", "not found")
    private val FAILURE_MARKERS = listOf("exception", "failed")

    /** Whether the command does not exist on this Android version: unknown command, service, shell command, binary. */
    fun isMissing(result: ElevatedCommandResult): Boolean {
        val unknown = result.exitCode != 0 && MISSING_MARKERS.any { result.output.contains(it, ignoreCase = true) }
        return unknown || result.output.contains(NO_SHELL_COMMAND)
    }

    fun isRootOnly(result: ElevatedCommandResult): Boolean = result.output.contains(ROOT_ONLY_MARKER)

    fun reportsFailure(result: ElevatedCommandResult): Boolean =
        result.exitCode != 0 || FAILURE_MARKERS.any { result.output.contains(it, ignoreCase = true) }

    /** Throws the error of [run] when its exit code or its output says it failed. */
    fun requireSucceeded(
        action: String,
        run: ElevatedRun,
    ) {
        if (reportsFailure(run.result)) throw failure(action, run)
    }

    /** The error of a failed [run]: PermissionDenied when Android keeps the command for root, else ActionFailed. */
    fun failure(
        action: String,
        run: ElevatedRun,
    ): McpToolException =
        if (isRootOnly(run.result)) {
            McpToolException.PermissionDenied(
                "$action needs root: this Android version refuses '${run.command}' to the shell user that Shizuku " +
                    "runs as. Set up the root (su) backend for the elevated shell, or do it in the Settings app",
            )
        } else {
            McpToolException.ActionFailed(
                withOutput("$action failed: '${run.command}' ${exitText(run.result)}.", listOf(run)),
            )
        }

    /** How the command ended: "exited 2", or "was killed (signal 9, exit 137)" when a signal stopped it. */
    fun exitText(result: ElevatedCommandResult): String {
        val signal = result.exitCode - SIGNAL_EXIT_BASE
        return when {
            signal in 1..MAX_SIGNAL -> "was killed (signal $signal, exit ${result.exitCode})"
            result.exitCode == 0 -> "exited 0 without succeeding"
            else -> "exited ${result.exitCode}"
        }
    }

    /**
     * [message] followed by the output of each of [runs], cut short. When there is output, the untrusted-content
     * warning comes first, as the project's anti-prompt-injection rule asks.
     */
    fun withOutput(
        message: String,
        runs: List<ElevatedRun>,
    ): String {
        val outputs =
            runs.mapNotNull { run ->
                val output = run.result.output
                val text = output.trim().take(OUTPUT_SNIPPET_CHARS)
                if (text.isEmpty()) null else "Output of '${run.command}':\n$text"
            }
        return if (outputs.isEmpty()) {
            "$message Nothing was printed."
        } else {
            "${McpToolUtils.UNTRUSTED_CONTENT_WARNING}\n$message\n${outputs.joinToString("\n")}"
        }
    }

    /** Reads [read] until it returns [expected], returns null, or [timeoutMs] passed; returns the last value read. */
    suspend fun awaitState(
        expected: Boolean,
        timeoutMs: Long,
        read: () -> Boolean?,
    ): Boolean? {
        var state = read()
        var waitedMs = 0L
        while (state != null && state != expected && waitedMs < timeoutMs) {
            delay(POLL_INTERVAL_MS)
            waitedMs += POLL_INTERVAL_MS
            state = read()
        }
        return state
    }
}

/** The checks of the connectivity tools' arguments; an error never repeats a password. */
internal object ConnectivityArgs {
    const val PARAM_ENABLED = "enabled"
    private const val MAX_SSID_BYTES = 32
    private const val MIN_PASSPHRASE_CHARS = 8
    private const val MAX_PASSPHRASE_CHARS = 63
    private val MAC_ADDRESS = Regex("[0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2}){5}")

    /** The required boolean [name]. */
    fun requireBoolean(
        arguments: JsonObject?,
        name: String,
    ): Boolean {
        if (arguments?.get(name) == null) throw McpToolException.InvalidParams("Missing required parameter: '$name'")
        return McpToolUtils.optionalBoolean(arguments, name, false)
    }

    /** A Wi-Fi network name: 1 to 32 bytes in UTF-8, without control characters. */
    fun ssid(
        value: String,
        param: String,
    ): String {
        val bytes = value.toByteArray(Charsets.UTF_8).size
        if (bytes !in 1..MAX_SSID_BYTES || value.any { it.isISOControl() }) {
            throw McpToolException.InvalidParams(
                "Parameter '$param' must be a network name of 1 to $MAX_SSID_BYTES bytes without control characters",
            )
        }
        return value
    }

    /** The string [name], or null when absent. Unlike [McpToolUtils.requireString], errors never repeat the value. */
    fun optionalSecret(
        arguments: JsonObject?,
        name: String,
    ): String? {
        val element = arguments?.get(name) ?: return null
        val primitive = element as? JsonPrimitive
        if (primitive == null || !primitive.isString) {
            throw McpToolException.InvalidParams("Parameter '$name' must be a string")
        }
        return primitive.content
    }

    /** A WPA2/WPA3 passphrase: 8 to 63 printable ASCII characters. The error never repeats the value. */
    fun passphrase(
        value: String,
        param: String,
    ): String {
        val valid = value.length in MIN_PASSPHRASE_CHARS..MAX_PASSPHRASE_CHARS && value.all { it in ' '..'~' }
        if (!valid) {
            throw McpToolException.InvalidParams(
                "Parameter '$param' must be $MIN_PASSPHRASE_CHARS to $MAX_PASSPHRASE_CHARS printable ASCII characters",
            )
        }
        return value
    }

    /** A MAC address, upper-cased: `AA:BB:CC:DD:EE:FF`. */
    fun macAddress(
        value: String,
        param: String,
    ): String = ShellArgs.matching(value, MAC_ADDRESS, "a MAC address such as 'AA:BB:CC:DD:EE:FF'", param).uppercase()

    fun onOff(enabled: Boolean): String = if (enabled) "on" else "off"
}
