package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppAccessCommands
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppOpChange
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppPermissionTarget
import com.danielealbano.androidremotecontrolmcp.services.mcp.AppAdminToolDeps
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject

private const val PARAM_PERMISSION = "permission"
private const val PARAM_OP = "op"
private const val PARAM_MODE = "mode"
private val PERMISSION_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
private val APP_OP_NAME = Regex("android:[a-z][a-z0-9_]*|[A-Z][A-Z0-9_]*|[0-9]{1,3}")
private val APP_OP_MODES = listOf("allow", "ignore", "deny", "default", "foreground")
private const val ACCESS_ELEVATION_NOTE =
    "Runs an elevated command (Shizuku or root): elevated commands must be allowed in the app's Shell settings and " +
        "may need the user's approval on the phone."
private const val OP_DESCRIPTION =
    "The app op: its name (e.g. 'GET_USAGE_STATS', 'RUN_IN_BACKGROUND'), its public name (e.g. " +
        "'android:get_usage_stats') or its number"

private fun permissionOf(arguments: JsonObject?): String =
    ShellArgs.matching(
        McpToolUtils.requireString(arguments, PARAM_PERMISSION),
        PERMISSION_NAME,
        "a permission name such as 'android.permission.CAMERA'",
        PARAM_PERMISSION,
    )

private fun opOf(value: String): String =
    ShellArgs.matching(
        value,
        APP_OP_NAME,
        "an app op name such as 'RUN_IN_BACKGROUND'",
        PARAM_OP,
    )

private fun permissionSchema(): ToolSchema =
    appAdminSchema(listOf(APP_ADMIN_PACKAGE_ID, PARAM_PERMISSION)) {
        appAdminPackageId()
        appAdminProperty(PARAM_PERMISSION, "string", "The permission, e.g. 'android.permission.CAMERA'")
    }

/** Grants or revokes a permission of another app with `pm grant` or `pm revoke`. */
private suspend fun changePermission(
    deps: AppAdminToolDeps,
    arguments: JsonObject?,
    granted: Boolean,
): CallToolResult {
    val target = AppPermissionTarget(AppAdmin.packageId(arguments), permissionOf(arguments))
    if (!granted) AppAdmin.refuseOwnPackage(deps, target.packageName, "revoking a permission of")
    val verb = if (granted) "grant" else "revoke"
    AppAdmin.run(
        deps,
        AppAccessCommands.setPermission(target, deps.packageInfo.userId, granted),
        "${verb.replaceFirstChar { it.uppercase() }} ${target.permission} to ${target.packageName}",
        "pm $verb",
    )
    val done = if (granted) "granted to" else "revoked from"
    return McpToolUtils.textResult("'${target.permission}' was $done '${target.packageName}'.")
}

/** MCP tool handler for `grant_app_permission`: `pm grant`. */
class GrantAppPermissionHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Grants a permission to an app (this app included): a runtime permission it requests, or a development " +
            "permission such as android.permission.WRITE_SECURE_SETTINGS. $ACCESS_ELEVATION_NOTE"

    override fun schema(): ToolSchema = permissionSchema()

    override suspend fun execute(arguments: JsonObject?): CallToolResult = changePermission(deps, arguments, true)

    companion object {
        const val TOOL_NAME = "grant_app_permission"
    }
}

/** MCP tool handler for `revoke_app_permission`: `pm revoke`. */
class RevokeAppPermissionHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Revokes a runtime or development permission from an app; Android stops the app when a runtime " +
            "permission is revoked. Refused for this app itself. $ACCESS_ELEVATION_NOTE"

    override fun schema(): ToolSchema = permissionSchema()

    override suspend fun execute(arguments: JsonObject?): CallToolResult = changePermission(deps, arguments, false)

    companion object {
        const val TOOL_NAME = "revoke_app_permission"
    }
}

/** MCP tool handler for `get_app_ops`: `appops get`. */
class GetAppOpsHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Lists the app ops of an app (special accesses such as usage access, running in the background, drawing " +
            "over other apps) with their mode and last use, as printed by 'appops get'; 'op' limits it to one. " +
            ACCESS_ELEVATION_NOTE

    override fun schema(): ToolSchema =
        appAdminSchema(listOf(APP_ADMIN_PACKAGE_ID)) {
            appAdminPackageId()
            appAdminProperty(PARAM_OP, "string", "$OP_DESCRIPTION (optional)")
        }

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val packageId = AppAdmin.packageId(arguments)
        val op = McpToolUtils.optionalString(arguments, PARAM_OP, "").ifEmpty { null }?.let { opOf(it) }
        val command = AppAccessCommands.getAppOps(packageId, deps.packageInfo.userId, op)
        val result = AppAdmin.run(deps, command, "Read the app ops of $packageId", "appops get")
        return McpToolUtils.untrustedTextResult(result.output.trim())
    }

    companion object {
        const val TOOL_NAME = "get_app_ops"
    }
}

/** MCP tool handler for `set_app_op`: `appops set`. */
class SetAppOpHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Sets the mode of an app op of an app (this app included), e.g. op 'GET_USAGE_STATS' mode 'allow' gives " +
            "usage access. Modes: allow, ignore (silently refused), deny, default, foreground. $ACCESS_ELEVATION_NOTE"

    override fun schema(): ToolSchema =
        appAdminSchema(listOf(APP_ADMIN_PACKAGE_ID, PARAM_OP, PARAM_MODE)) {
            appAdminPackageId()
            appAdminProperty(PARAM_OP, "string", OP_DESCRIPTION)
            appAdminEnum(PARAM_MODE, APP_OP_MODES, "The new mode")
        }

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val packageId = AppAdmin.packageId(arguments)
        val op = opOf(McpToolUtils.requireString(arguments, PARAM_OP))
        val mode = ShellArgs.keyword(McpToolUtils.requireString(arguments, PARAM_MODE), APP_OP_MODES.toSet(), "mode")
        val change = AppOpChange(packageId, op, mode)
        val command = AppAccessCommands.setAppOp(change, deps.packageInfo.userId)
        AppAdmin.run(deps, command, "Set the app op $op of $packageId to $mode", "appops set")
        return McpToolUtils.textResult("App op '$op' of '$packageId' is now '$mode'.")
    }

    companion object {
        const val TOOL_NAME = "set_app_op"
    }
}
