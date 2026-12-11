package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppAccessCommands
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppShortcut
import com.danielealbano.androidremotecontrolmcp.services.mcp.AppAdminToolDeps
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val PARAM_SHORTCUT_ID = "shortcut_id"
private const val MAX_SHORTCUT_ID_CHARS = 1000
private const val NOT_HOST =
    "Android lets only the default home app start another app's shortcuts, and no shell command starts one: " +
        "this app is not the home app. Open the shortcut from the launcher instead (long-press the app icon)."

private fun shortcutIdOf(arguments: JsonObject?): String {
    val id = McpToolUtils.requireString(arguments, PARAM_SHORTCUT_ID)
    if (id.isEmpty() || id.length > MAX_SHORTCUT_ID_CHARS) {
        throw McpToolException.InvalidParams(
            "Parameter '$PARAM_SHORTCUT_ID' must be 1 to $MAX_SHORTCUT_ID_CHARS characters",
        )
    }
    return id
}

/** MCP tool handler for `list_app_shortcuts`. */
class ListAppShortcutsHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Lists the shortcuts of an app (those shown on a long-press of its icon, and pinned ones). When this app is " +
            "the default home app they come from Android's launcher API as JSON; otherwise from an elevated " +
            "'cmd shortcut get-shortcuts' (Shizuku or root, allowed in the app's Shell settings, may need the " +
            "user's approval), as Android prints them."

    override fun schema(): ToolSchema = appAdminPackageSchema()

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val packageId = AppAdmin.packageId(arguments)
        val text = if (deps.shortcuts.isHost()) fromLauncher(packageId) else fromShell(packageId)
        return McpToolUtils.untrustedTextResult(text)
    }

    private suspend fun fromLauncher(packageId: String): String {
        val shortcuts = deps.shortcuts.list(packageId)
        val labels =
            deps.privacyToolGate.texts(
                shortcuts.flatMap { listOf(it.shortLabel to "shortcut label", it.longLabel to "shortcut label") },
            )
        val json =
            buildJsonArray {
                shortcuts.forEachIndexed { index, shortcut -> add(shortcutJson(shortcut, labels, index)) }
            }
        return json.toString()
    }

    private fun shortcutJson(
        shortcut: AppShortcut,
        labels: List<String?>,
        index: Int,
    ): JsonObject =
        buildJsonObject {
            put("shortcut_id", shortcut.id)
            put("short_label", labels[2 * index])
            put("long_label", labels[2 * index + 1])
            put("enabled", shortcut.enabled)
            put("dynamic", shortcut.dynamic)
            put("pinned", shortcut.pinned)
            put("declared_in_manifest", shortcut.declared)
        }

    private suspend fun fromShell(packageId: String): String {
        val command = AppAccessCommands.getShortcuts(packageId, deps.packageInfo.userId)
        val result = AppAdmin.run(deps, command, "List the shortcuts of $packageId", "cmd shortcut get-shortcuts")
        return deps.privacyToolGate.text(result.output.trim(), "shortcut list").orEmpty()
    }

    companion object {
        const val TOOL_NAME = "list_app_shortcuts"
    }
}

/** MCP tool handler for `launch_app_shortcut`. */
class LaunchAppShortcutHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Starts a shortcut of an app by its shortcut_id (from ${prefix}list_app_shortcuts). Android allows this " +
            "only when this app is the default home app; otherwise it fails and says so."

    override fun schema(): ToolSchema =
        appAdminSchema(listOf(APP_ADMIN_PACKAGE_ID, PARAM_SHORTCUT_ID)) {
            appAdminPackageId()
            appAdminProperty(PARAM_SHORTCUT_ID, "string", "The shortcut_id")
        }

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val packageId = AppAdmin.packageId(arguments)
        val shortcutId = shortcutIdOf(arguments)
        if (!deps.shortcuts.isHost()) throw McpToolException.ActionFailed(NOT_HOST)
        if (!deps.shortcuts.start(packageId, shortcutId)) {
            throw McpToolException.ActionFailed(
                "Android could not start the shortcut (unknown, disabled, or the user is locked)",
            )
        }
        return McpToolUtils.textResult("Shortcut started.")
    }

    companion object {
        const val TOOL_NAME = "launch_app_shortcut"
    }
}
