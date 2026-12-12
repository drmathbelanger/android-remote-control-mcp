package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppAccessCommands
import com.danielealbano.androidremotecontrolmcp.services.mcp.AppAdminToolDeps
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val PARAM_ROLE = "role"
private const val ROLE_PREFIX = "android.app.role."
private val SHORT_ROLE = Regex("[a-z][a-z_]*")
private val FULL_ROLE = Regex("android\\.app\\.role\\.[A-Z][A-Z0-9_]*")
private val ELEVATED_ROLE_EXAMPLES = listOf("assistant", "call_redirection", "call_screening", "emergency", "notes")
private const val ROLE_DESCRIPTION =
    "The role: a short name (browser, dialer, sms, home, assistant, call_screening, call_redirection, emergency, " +
        "notes...) or a full role name such as 'android.app.role.BROWSER'"

/** The full role name of a short (`browser`) or full (`android.app.role.BROWSER`) role. */
private fun roleOf(value: String): String {
    val full = if (SHORT_ROLE.matches(value)) ROLE_PREFIX + value.uppercase() else value
    return ShellArgs.matching(full, FULL_ROLE, "a role such as 'browser' or 'android.app.role.BROWSER'", PARAM_ROLE)
}

/** The short name of the full role [role] (`android.app.role.BROWSER` is `browser`). */
private fun shortRoleOf(role: String): String = role.removePrefix(ROLE_PREFIX).lowercase()

/** The packages, one per line, that `cmd role get-role-holders` printed. */
private fun holdersOf(output: String): List<String> = output.lines().map { it.trim() }.filter { it.isNotEmpty() }

/** MCP tool handler for `get_default_apps`. */
class GetDefaultAppsHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Returns the default apps. Without 'role': the browser, dialer, SMS and home apps, read without elevation. " +
            "With 'role': the holders of that role; a role other than those four is read with an elevated command " +
            "(Shizuku or root, allowed in the app's Shell settings, may need the user's approval on the phone)."

    override fun schema(): ToolSchema =
        appAdminSchema(emptyList()) { appAdminProperty(PARAM_ROLE, "string", "$ROLE_DESCRIPTION (optional)") }

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val role = McpToolUtils.optionalString(arguments, PARAM_ROLE, "").ifEmpty { null }?.let { roleOf(it) }
        val publicRoles = deps.packageInfo.publicDefaultApps()
        val json = if (role == null) allPublic(publicRoles) else oneRole(role, publicRoles)
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    private fun allPublic(publicRoles: Map<String, String?>): JsonObject =
        buildJsonObject {
            putJsonObject("default_apps") { publicRoles.forEach { (role, holder) -> put(role, holder) } }
            putJsonArray("other_roles") { ELEVATED_ROLE_EXAMPLES.forEach { add(it) } }
            put("note", "Pass 'role' to read another role (elevated).")
        }

    private suspend fun oneRole(
        role: String,
        publicRoles: Map<String, String?>,
    ): JsonObject {
        val short = shortRoleOf(role)
        val holders =
            if (short in publicRoles) {
                listOfNotNull(publicRoles[short])
            } else {
                val command = AppAccessCommands.getRoleHolders(role, deps.packageInfo.userId)
                holdersOf(AppAdmin.run(deps, command, "Read which app holds the role $short", "cmd role").output)
            }
        return buildJsonObject {
            put("role", role)
            putJsonArray("holders") { holders.forEach { add(it) } }
        }
    }

    companion object {
        const val TOOL_NAME = "get_default_apps"
    }
}

/** MCP tool handler for `set_default_app`: `cmd role add-role-holder`. */
class SetDefaultAppHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Makes an app the default for a role (browser, dialer, sms, home, assistant...), replacing the previous " +
            "holder of a role that only one app can hold. The app must qualify for the role (e.g. a browser for " +
            "browser). Runs an elevated command (Shizuku or root): elevated commands must be allowed in the app's " +
            "Shell settings and may need the user's approval on the phone."

    override fun schema(): ToolSchema =
        appAdminSchema(listOf(PARAM_ROLE, APP_ADMIN_PACKAGE_ID)) {
            appAdminProperty(PARAM_ROLE, "string", ROLE_DESCRIPTION)
            appAdminPackageId()
        }

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val role = roleOf(McpToolUtils.requireString(arguments, PARAM_ROLE))
        val packageId = AppAdmin.packageId(arguments)
        val short = shortRoleOf(role)
        val command = AppAccessCommands.addRoleHolder(role, packageId, deps.packageInfo.userId)
        AppAdmin.run(deps, command, "Make $packageId the default app for $short", "cmd role add-role-holder")
        val publicRoles = deps.packageInfo.publicDefaultApps()
        val check =
            when {
                short !in publicRoles -> ""
                publicRoles[short] == packageId -> " Verified: it is now the default."
                else -> " Warning: Android still reports '${publicRoles[short]}' as the default."
            }
        return McpToolUtils.untrustedTextResult("'$packageId' was added as holder of the role '$role'.$check")
    }

    companion object {
        const val TOOL_NAME = "set_default_app"
    }
}
