package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.Manifest
import com.danielealbano.androidremotecontrolmcp.data.model.ShellLimit
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.device.DevicePermissions
import com.danielealbano.androidremotecontrolmcp.services.device.LogTail
import com.danielealbano.androidremotecontrolmcp.services.device.LogTails
import com.danielealbano.androidremotecontrolmcp.services.device.LogcatReader
import com.danielealbano.androidremotecontrolmcp.services.shell.BYTES_PER_KIB
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** The most a `read_logcat` answer holds; through the elevated shell, also less than the Shell's output per call. */
internal const val MAX_LOG_BYTES = 48 * 1024

/** The elevated command of `list_dumpsys_services`. */
internal const val LIST_SERVICES_COMMAND = "dumpsys -l"

private const val SOURCE_READ_LOGS = "read_logs"
private const val SOURCE_ELEVATED = "elevated"
private const val SCOPE_APP_ONLY_IN_BACKGROUND = "app_only_in_background"
private const val SCOPE_ALL = "all"
private const val ELEVATION_NOTE = "elevated: through Shizuku or root, approved on the phone unless allowed"

private fun logJson(
    source: String,
    scope: String,
    tail: LogTail,
    truncated: Boolean,
    exitCode: Int? = null,
): JsonObject =
    buildJsonObject {
        put("source", source)
        put("scope", scope)
        if (exitCode != null) put("exit_code", exitCode)
        put("line_count", tail.lines.size)
        put("dropped_lines", tail.droppedLines)
        put("truncated", truncated)
        put("log", tail.text)
    }

/** `read_logcat`: the newest system log lines, filtered, as the app with READ_LOGS or through the elevated shell. */
class ReadLogcatHandler(
    private val logcat: LogcatReader,
    private val elevated: ElevatedCommandRunner,
    private val settings: SettingsRepository,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val query = LogcatParams.parse(arguments)
        val uid = query.packageName?.let { uidOf(it) }
        val args = LogcatParams.args(query, uid)
        val hasReadLogs = logcat.hasReadLogs()
        val json = if (query.elevated ?: !hasReadLogs) readElevated(args, query) else readDirect(args, query)
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Returns the newest system log lines (logcat, threadtime format) filtered by priority, tag, app and " +
                    "time, at most 'lines' lines and 48 KiB (older lines dropped first). As the app with READ_LOGS " +
                    "(adb shell pm grant <app package> android.permission.READ_LOGS), Android 13+ shows only this " +
                    "app's logs while it is in the background (scope app_only_in_background); elevated: true, or no " +
                    "READ_LOGS, reads every app's logs ($ELEVATION_NOTE). Outside Privacy Mode.",
            inputSchema = DeviceStatusToolSchemas.readLogcat,
        ) { request -> execute(request.arguments) }
    }

    private fun uidOf(packageName: String): Int =
        logcat.uidOf(packageName)
            ?: throw McpToolException.InvalidParams("Parameter 'package_name': no installed app '$packageName'")

    private suspend fun readDirect(
        args: List<String>,
        query: LogcatQuery,
    ): JsonObject {
        if (!logcat.hasReadLogs()) throw DevicePermissions.denied(Manifest.permission.READ_LOGS, logcat.packageName)
        val tail = logcat.dump(args, query.lines, MAX_LOG_BYTES)
        return logJson(SOURCE_READ_LOGS, SCOPE_APP_ONLY_IN_BACKGROUND, tail, tail.droppedLines > 0)
    }

    // The newest lines must fit the runner's answer, which is the start of the output: tail keeps them within it,
    // and pipefail gives logcat's exit code rather than tail's
    private suspend fun readElevated(
        args: List<String>,
        query: LogcatQuery,
    ): JsonObject {
        val perCall = settings.getServerConfig().shellConfig.limit(ShellLimit.OUTPUT_PER_CALL_KIB) * BYTES_PER_KIB
        val budget = minOf(MAX_LOG_BYTES, perCall - 1)
        val logcatCommand = args.joinToString(" ", prefix = "logcat ") { ShellArgs.quote(it) }
        val result = runElevated("set -o pipefail; $logcatCommand | tail -c ${budget + 1}")
        val tail = LogTails.ofTailOutput(result.output, query.lines, budget)
        return logJson(SOURCE_ELEVATED, SCOPE_ALL, tail, result.truncated || tail.droppedLines > 0, result.exitCode)
    }

    private suspend fun runElevated(command: String): ElevatedCommandResult =
        try {
            elevated.run(command, "Read the system log (logcat), as the MCP client asked")
        } catch (e: McpToolException.PermissionDenied) {
            throw McpToolException.PermissionDenied(
                "${e.message} Without elevation, grant READ_LOGS once with adb shell pm grant " +
                    "${logcat.packageName} ${Manifest.permission.READ_LOGS} (Android 13+ then shows only this " +
                    "app's logs while it is in the background).",
                e,
            )
        }

    companion object {
        const val TOOL_NAME = "read_logcat"
    }
}

/** `dumpsys`: the state of one system service, through the elevated shell, part by part. */
class DumpsysHandler(
    private val elevated: ElevatedCommandRunner,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val request = DumpsysParams.parse(arguments)
        val result =
            elevated.run(
                DumpsysParams.command(request),
                "Read the state of the system service '${request.service}' (dumpsys), as the MCP client asked",
            )
        val nextOffset = request.offset + result.output.toByteArray(Charsets.UTF_8).size
        val json =
            buildJsonObject {
                put("service", request.service)
                put("exit_code", result.exitCode)
                put("offset", request.offset)
                put("truncated", result.truncated)
                put("next_offset", if (result.truncated) nextOffset else null)
                put("output", result.output)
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
            description =
                "Runs 'dumpsys <service> [args]' ($ELEVATION_NOTE) and returns its output, at most the Shell " +
                    "output-per-call setting (64 KiB by default). When truncated, call again with offset = " +
                    "next_offset for the next part (dumpsys runs again, so the state may have changed). Names: " +
                    "${toolNamePrefix}list_dumpsys_services. Some services change state with some arguments " +
                    "(battery set, deviceidle force-idle). Outside Privacy Mode.",
            inputSchema = DeviceStatusToolSchemas.dumpsys,
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "dumpsys"
    }
}

/** `list_dumpsys_services`: the names `dumpsys` accepts. */
class ListDumpsysServicesHandler(
    private val elevated: ElevatedCommandRunner,
) {
    suspend fun execute(): CallToolResult {
        val result = elevated.run(LIST_SERVICES_COMMAND, "List the system services, as the MCP client asked")
        if (result.exitCode != 0) {
            throw McpToolException.ActionFailed(
                "'$LIST_SERVICES_COMMAND' failed (exit ${result.exitCode}): shell_list and shell_output show why",
            )
        }
        val services =
            result.output
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.endsWith(":") }
                .toList()
        val json =
            buildJsonObject {
                put("count", services.size)
                put("truncated", result.truncated)
                putJsonArray("services") { services.forEach { add(it) } }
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
            description =
                "Lists the system service names ${toolNamePrefix}dumpsys accepts ('dumpsys -l', $ELEVATION_NOTE).",
            inputSchema = DeviceStatusToolSchemas.empty,
        ) { _ -> execute() }
    }

    companion object {
        const val TOOL_NAME = "list_dumpsys_services"
    }
}
