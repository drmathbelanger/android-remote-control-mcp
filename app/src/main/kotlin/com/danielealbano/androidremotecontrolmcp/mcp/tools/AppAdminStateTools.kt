package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppAdminCommands
import com.danielealbano.androidremotecontrolmcp.services.mcp.AppAdminToolDeps
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject

private const val ELEVATION_NOTE =
    "Runs an elevated command (Shizuku or root): elevated commands must be allowed in the app's Shell settings and " +
        "may need the user's approval on the phone."

/** The schema of a tool taking `package_id` and the required boolean [name]. */
private fun packageAndFlagSchema(
    name: String,
    description: String,
): ToolSchema =
    appAdminSchema(listOf(APP_ADMIN_PACKAGE_ID, name)) {
        appAdminPackageId()
        appAdminProperty(name, "boolean", description)
    }

/** MCP tool handler for `clear_app_data`: `pm clear`, which also stops the app. */
class ClearAppDataHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Deletes all data of an app (files, databases, accounts, settings, cache), as 'Clear storage' in Android " +
            "settings, and stops it. Cannot be undone. Refused for this app itself. $ELEVATION_NOTE"

    override fun schema(): ToolSchema = appAdminPackageSchema()

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val packageId = AppAdmin.packageId(arguments)
        AppAdmin.refuseOwnPackage(deps, packageId, "clearing the data of")
        val command = AppAdminCommands.clear(packageId, deps.packageInfo.userId, cacheOnly = false)
        val result = AppAdmin.run(deps, command, "Delete all data of $packageId", "pm clear")
        AppAdmin.requireOutput(result, "Success", "pm clear")
        return McpToolUtils.textResult("All data of '$packageId' was deleted.")
    }

    companion object {
        const val TOOL_NAME = "clear_app_data"
    }
}

/** MCP tool handler for `clear_app_cache`: `pm clear --cache-only`. */
class ClearAppCacheHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Deletes the cache of an app, as 'Clear cache' in Android settings; its data stays. $ELEVATION_NOTE"

    override fun schema(): ToolSchema = appAdminPackageSchema()

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val packageId = AppAdmin.packageId(arguments)
        val command = AppAdminCommands.clear(packageId, deps.packageInfo.userId, cacheOnly = true)
        val result = AppAdmin.run(deps, command, "Delete the cache of $packageId", "pm clear --cache-only")
        AppAdmin.requireOutput(result, "Success", "pm clear --cache-only")
        return McpToolUtils.textResult("The cache of '$packageId' was deleted.")
    }

    companion object {
        const val TOOL_NAME = "clear_app_cache"
    }
}

/** MCP tool handler for `set_app_enabled`: `pm enable` or `pm disable-user`. */
class SetAppEnabledHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Enables or disables an app for the current user (disabled: it cannot run and its icon disappears; system " +
            "apps can be disabled too). Disabling this app itself is refused. $ELEVATION_NOTE"

    override fun schema(): ToolSchema = packageAndFlagSchema(PARAM, "true to enable the app, false to disable it")

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val packageId = AppAdmin.packageId(arguments)
        val enabled = AppAdmin.requireBoolean(arguments, PARAM)
        if (!enabled) AppAdmin.refuseOwnPackage(deps, packageId, "disabling")
        val command = AppAdminCommands.setEnabled(packageId, deps.packageInfo.userId, enabled)
        val verb = if (enabled) "Enable" else "Disable"
        val result = AppAdmin.run(deps, command, "$verb the app $packageId", "pm ${verb.lowercase()}")
        AppAdmin.requireOutput(result, if (enabled) "new state: enabled" else "new state: disabled-user", "pm")
        return McpToolUtils.textResult("'$packageId' is now ${if (enabled) "enabled" else "disabled"}.")
    }

    companion object {
        const val TOOL_NAME = "set_app_enabled"
        private const val PARAM = "enabled"
    }
}

/** MCP tool handler for `set_app_hidden`: `pm hide` or `pm unhide`. */
class SetAppHiddenHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Hides or unhides an app for the current user (hidden: as if uninstalled, data kept). Android allows this " +
            "only to root: with Shizuku running as the adb shell it is refused, use ${prefix}set_app_suspended or " +
            "${prefix}set_app_enabled instead. Hiding this app itself is refused. $ELEVATION_NOTE"

    override fun schema(): ToolSchema = packageAndFlagSchema(PARAM, "true to hide the app, false to unhide it")

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val packageId = AppAdmin.packageId(arguments)
        val hidden = AppAdmin.requireBoolean(arguments, PARAM)
        if (hidden) AppAdmin.refuseOwnPackage(deps, packageId, "hiding")
        val command = AppAdminCommands.setHidden(packageId, deps.packageInfo.userId, hidden)
        val label = if (hidden) "pm hide" else "pm unhide"
        val result = AppAdmin.run(deps, command, "${if (hidden) "Hide" else "Unhide"} the app $packageId", label)
        AppAdmin.requireOutput(result, "new hidden state: $hidden", label)
        return McpToolUtils.textResult("'$packageId' is now ${if (hidden) "hidden" else "visible"}.")
    }

    companion object {
        const val TOOL_NAME = "set_app_hidden"
        private const val PARAM = "hidden"
    }
}

/** MCP tool handler for `set_app_suspended`: `pm suspend` or `pm unsuspend`. */
class SetAppSuspendedHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Suspends or unsuspends an app for the current user (suspended: its icon is greyed out, it cannot be opened " +
            "and its notifications are hidden; data kept). Works with Shizuku. Suspending this app itself is " +
            "refused. $ELEVATION_NOTE"

    override fun schema(): ToolSchema = packageAndFlagSchema(PARAM, "true to suspend the app, false to unsuspend it")

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val packageId = AppAdmin.packageId(arguments)
        val suspended = AppAdmin.requireBoolean(arguments, PARAM)
        if (suspended) AppAdmin.refuseOwnPackage(deps, packageId, "suspending")
        val command = AppAdminCommands.setSuspended(packageId, deps.packageInfo.userId, suspended)
        val label = if (suspended) "pm suspend" else "pm unsuspend"
        val verb = if (suspended) "Suspend" else "Unsuspend"
        val result = AppAdmin.run(deps, command, "$verb the app $packageId", label)
        AppAdmin.requireOutput(result, "new suspended state: $suspended", label)
        return McpToolUtils.textResult("'$packageId' is now ${if (suspended) "suspended" else "not suspended"}.")
    }

    companion object {
        const val TOOL_NAME = "set_app_suspended"
        private const val PARAM = "suspended"
    }
}

/** MCP tool handler for `force_stop_app`: `am force-stop`. */
class ForceStopAppHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Force-stops an app, foreground or background, as 'Force stop' in Android settings: its processes, services " +
            "and alarms stop until it is opened again. Refused for this app itself. $ELEVATION_NOTE"

    override fun schema(): ToolSchema = appAdminPackageSchema()

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val packageId = AppAdmin.packageId(arguments)
        AppAdmin.refuseOwnPackage(deps, packageId, "force-stopping")
        val command = AppAdminCommands.forceStop(packageId, deps.packageInfo.userId)
        AppAdmin.run(deps, command, "Force-stop the app $packageId", "am force-stop")
        return McpToolUtils.textResult("'$packageId' was force-stopped.")
    }

    companion object {
        const val TOOL_NAME = "force_stop_app"
    }
}
