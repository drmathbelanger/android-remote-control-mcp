package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.mcp.AppAdminToolDeps
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject

internal const val APP_ADMIN_PACKAGE_ID = "package_id"
private const val MAX_ERROR_OUTPUT_CHARS = 500

/** One app administration tool: its un-prefixed name, description, input schema and handler. */
abstract class AppAdminHandler(
    protected val deps: AppAdminToolDeps,
) {
    abstract val toolName: String

    abstract fun description(prefix: String): String

    abstract fun schema(): ToolSchema

    abstract suspend fun execute(arguments: JsonObject?): CallToolResult

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(toolName, "$toolNamePrefix$toolName", description(toolNamePrefix), schema()) { request ->
            execute(request.arguments)
        }
    }
}

/** The argument reads and the elevated runs the app administration tools share. */
internal object AppAdmin {
    /** The required `package_id`, a valid package name. */
    fun packageId(arguments: JsonObject?): String =
        ShellArgs.packageName(McpToolUtils.requireString(arguments, APP_ADMIN_PACKAGE_ID), APP_ADMIN_PACKAGE_ID)

    /** A required JSON boolean. */
    fun requireBoolean(
        arguments: JsonObject?,
        name: String,
    ): Boolean {
        if (arguments?.get(name) == null) throw McpToolException.InvalidParams("Missing required parameter: '$name'")
        return McpToolUtils.optionalBoolean(arguments, name, false)
    }

    /** Refuses [action] on this app itself: it would stop the MCP server and cut remote access to the phone. */
    fun refuseOwnPackage(
        deps: AppAdminToolDeps,
        packageId: String,
        action: String,
    ) {
        if (packageId == deps.packageInfo.ownPackageName) {
            throw McpToolException.PermissionDenied(
                "Refused: $action this app would stop the MCP server and cut remote access to the phone. " +
                    "Do it on the phone itself.",
            )
        }
    }

    /** Runs [command] elevated; a non-zero exit fails with [label] and the start of the command's output. */
    suspend fun run(
        deps: AppAdminToolDeps,
        command: String,
        justification: String,
        label: String,
    ): ElevatedCommandResult {
        val result = deps.elevated.run(command, justification)
        requireExitZero(result, label)
        return result
    }

    /** Fails with [label] and the start of the command's output unless [result] exited with 0. */
    fun requireExitZero(
        result: ElevatedCommandResult,
        label: String,
    ) {
        if (result.exitCode != 0) throw failure(label, result)
    }

    /** Fails with [label] unless the output of [result] holds [marker] (the state the command reports). */
    fun requireOutput(
        result: ElevatedCommandResult,
        marker: String,
        label: String,
    ) {
        if (!result.output.contains(marker)) throw failure(label, result)
    }

    private fun failure(
        label: String,
        result: ElevatedCommandResult,
    ): McpToolException =
        McpToolException.ActionFailed(
            "$label failed (exit ${result.exitCode}): ${result.output.trim().take(MAX_ERROR_OUTPUT_CHARS)}",
        )
}

/** Every app administration tool, in the order Settings lists them. */
internal fun appAdminHandlers(deps: AppAdminToolDeps): List<AppAdminHandler> =
    listOf(
        InstallAppHandler(deps),
        UninstallAppHandler(deps),
        GetAppDetailsHandler(deps),
        ClearAppDataHandler(deps),
        ClearAppCacheHandler(deps),
        SetAppEnabledHandler(deps),
        SetAppHiddenHandler(deps),
        SetAppSuspendedHandler(deps),
        ForceStopAppHandler(deps),
        GrantAppPermissionHandler(deps),
        RevokeAppPermissionHandler(deps),
        GetAppOpsHandler(deps),
        SetAppOpHandler(deps),
        GetAppUsageStatsHandler(deps),
        GetDefaultAppsHandler(deps),
        SetDefaultAppHandler(deps),
        ListAppShortcutsHandler(deps),
        LaunchAppShortcutHandler(deps),
    )

/** Registers every enabled app administration tool. */
fun registerAppAdminTools(
    registrar: LoggedToolRegistrar,
    deps: AppAdminToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    appAdminHandlers(deps)
        .filter { perms.isToolEnabled(it.toolName) }
        .forEach { it.register(registrar, toolNamePrefix) }
}
