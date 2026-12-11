package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.content.pm.PackageInstaller
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppAdminCommands
import com.danielealbano.androidremotecontrolmcp.services.appadmin.DialogOutcome
import com.danielealbano.androidremotecontrolmcp.services.appadmin.StagedApk
import com.danielealbano.androidremotecontrolmcp.services.mcp.AppAdminToolDeps
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val PARAM_URL = "url"
private const val PARAM_LOCATION_ID = "location_id"
private const val PARAM_PATH = "path"
private const val PARAM_METHOD = "method"
private const val PARAM_KEEP_DATA = "keep_data"
private const val PARAM_TIMEOUT = "timeout_seconds"
private const val METHOD_ELEVATED = "elevated"
private const val METHOD_DIALOG = "system_dialog"
private val METHODS = listOf(METHOD_ELEVATED, METHOD_DIALOG)
private const val DEFAULT_TIMEOUT_SECONDS = 120
private val TIMEOUT_SECONDS_RANGE = 10..600
private const val MILLIS_PER_SECOND = 1000L
private const val SOURCE_RULE = "Give either 'url', or both 'location_id' and 'path'"
private const val UNKNOWN_SOURCES_HINT =
    "This app is not allowed to install apps. Allow it in Android settings (Install unknown apps), or with " +
        "'adb shell appops set <this app's package> REQUEST_INSTALL_PACKAGES allow', or use method 'elevated'."
private const val METHOD_DESCRIPTION =
    "'elevated' (default): an elevated pm command (Shizuku or root), no prompt on the phone unless elevated " +
        "commands need the user's approval. 'system_dialog': no elevation; Android shows its confirmation on the " +
        "screen and someone must accept it on the phone."

private fun methodOf(arguments: JsonObject?): String {
    val method = McpToolUtils.optionalString(arguments, PARAM_METHOD, METHOD_ELEVATED)
    return ShellArgs.keyword(method, METHODS.toSet(), PARAM_METHOD)
}

private fun timeoutMsOf(arguments: JsonObject?): Long {
    val seconds = McpToolUtils.optionalInt(arguments, PARAM_TIMEOUT, DEFAULT_TIMEOUT_SECONDS)
    return ShellArgs.boundedInt(seconds, TIMEOUT_SECONDS_RANGE, PARAM_TIMEOUT) * MILLIS_PER_SECOND
}

private fun JsonObjectBuilder.methodProperties() {
    appAdminEnum(PARAM_METHOD, METHODS, METHOD_DESCRIPTION)
    appAdminProperty(
        PARAM_TIMEOUT,
        "integer",
        "With 'system_dialog': seconds to wait for the confirmation, " +
            "${TIMEOUT_SECONDS_RANGE.first}-${TIMEOUT_SECONDS_RANGE.last} (default $DEFAULT_TIMEOUT_SECONDS)",
    )
}

/** The tool error of an install or uninstall Android did not complete through its confirmation. */
private fun dialogFailure(
    outcome: DialogOutcome,
    action: String,
    timeoutMs: Long,
): McpToolException =
    when (outcome) {
        is DialogOutcome.Failed -> {
            val cancelled = if (outcome.status == PackageInstaller.STATUS_FAILURE_ABORTED) " (cancelled)" else ""
            McpToolException.ActionFailed(
                "Android did not $action the app$cancelled: status ${outcome.status}, ${outcome.message}",
            )
        }

        else -> {
            McpToolException.Timeout(
                "Nobody accepted Android's confirmation to $action the app within ${timeoutMs / MILLIS_PER_SECOND} " +
                    "seconds; the request was abandoned",
            )
        }
    }

/** MCP tool handler for `install_app`. */
class InstallAppHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Installs or updates an app from an APK, downloaded from 'url' (same settings and size limit as " +
            "${prefix}download_from_url) or read from an authorized storage location ('location_id' and 'path'). " +
            "Split APKs (.apks, .xapk) are not supported. Updating this app itself restarts the MCP server, so the " +
            "call does not return."

    override fun schema(): ToolSchema =
        appAdminSchema(emptyList()) {
            appAdminProperty(PARAM_URL, "string", "HTTP(S) URL of the APK")
            appAdminProperty(PARAM_LOCATION_ID, "string", "The authorized storage location holding the APK")
            appAdminProperty(PARAM_PATH, "string", "Relative path of the APK in that location")
            methodProperties()
        }

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val method = methodOf(arguments)
        val timeoutMs = timeoutMsOf(arguments)
        if (method == METHOD_DIALOG && !deps.packageDialogs.canRequestInstalls()) {
            throw McpToolException.PermissionDenied(UNKNOWN_SOURCES_HINT)
        }
        val apk = stage(arguments)
        try {
            if (method == METHOD_ELEVATED) installElevated(apk) else installWithDialog(apk, timeoutMs)
        } finally {
            deps.apkStager.discard(apk)
        }
        return McpToolUtils.untrustedTextResult(installedJson(apk, method).toString())
    }

    private suspend fun stage(arguments: JsonObject?): StagedApk {
        val url = McpToolUtils.optionalString(arguments, PARAM_URL, "").ifEmpty { null }
        val location = McpToolUtils.optionalString(arguments, PARAM_LOCATION_ID, "").ifEmpty { null }
        val path = McpToolUtils.optionalString(arguments, PARAM_PATH, "").ifEmpty { null }
        return when {
            url != null && location == null && path == null -> deps.apkStager.stageFromUrl(url)
            url == null && location != null && path != null -> deps.apkStager.stageFromLocation(location, path)
            else -> throw McpToolException.InvalidParams(SOURCE_RULE)
        }
    }

    private suspend fun installElevated(apk: StagedApk) {
        if (!apk.shellReadable) {
            throw McpToolException.ActionFailed(
                "The device has no shared storage the elevated shell can read the APK from; use method " +
                    "'$METHOD_DIALOG'",
            )
        }
        val command = AppAdminCommands.install(apk.file.absolutePath)
        val result = AppAdmin.run(deps, command, "Install or update ${apk.packageName} from an APK", "pm install")
        AppAdmin.requireOutput(result, "Success", "pm install")
    }

    private suspend fun installWithDialog(
        apk: StagedApk,
        timeoutMs: Long,
    ) {
        val outcome = deps.packageDialogs.install(apk.file, timeoutMs)
        if (outcome != DialogOutcome.Succeeded) throw dialogFailure(outcome, "install", timeoutMs)
    }

    private fun installedJson(
        apk: StagedApk,
        method: String,
    ): JsonObject =
        buildJsonObject {
            put("installed", apk.packageName)
            put("version_name", apk.versionName)
            put("version_code", apk.versionCode)
            put("size_bytes", apk.sizeBytes)
            put("method", method)
        }

    companion object {
        const val TOOL_NAME = "install_app"
    }
}

/** MCP tool handler for `uninstall_app`. */
class UninstallAppHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Uninstalls an app (for all users). 'keep_data' keeps its data and cache for a later reinstall (elevated " +
            "only). System apps cannot be uninstalled: use ${prefix}set_app_enabled to disable them. Refused for " +
            "this app itself."

    override fun schema(): ToolSchema =
        appAdminSchema(listOf(APP_ADMIN_PACKAGE_ID)) {
            appAdminPackageId()
            appAdminProperty(PARAM_KEEP_DATA, "boolean", "Keep the app's data and cache (default false)")
            methodProperties()
        }

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val packageId = AppAdmin.packageId(arguments)
        AppAdmin.refuseOwnPackage(deps, packageId, "uninstalling")
        val keepData = McpToolUtils.optionalBoolean(arguments, PARAM_KEEP_DATA, false)
        val method = methodOf(arguments)
        val timeoutMs = timeoutMsOf(arguments)
        if (method == METHOD_DIALOG && keepData) {
            throw McpToolException.InvalidParams("'$PARAM_KEEP_DATA' is only available with method '$METHOD_ELEVATED'")
        }
        if (method == METHOD_ELEVATED) {
            uninstallElevated(packageId, keepData)
        } else {
            uninstallWithDialog(packageId, timeoutMs)
        }
        val kept = if (keepData) " Its data was kept." else ""
        return McpToolUtils.textResult("'$packageId' was uninstalled.$kept")
    }

    private suspend fun uninstallElevated(
        packageId: String,
        keepData: Boolean,
    ) {
        val command = AppAdminCommands.uninstall(packageId, keepData)
        val result = AppAdmin.run(deps, command, "Uninstall the app $packageId", "pm uninstall")
        AppAdmin.requireOutput(result, "Success", "pm uninstall")
    }

    private suspend fun uninstallWithDialog(
        packageId: String,
        timeoutMs: Long,
    ) {
        val outcome = deps.packageDialogs.uninstall(packageId, timeoutMs)
        if (outcome != DialogOutcome.Succeeded) throw dialogFailure(outcome, "uninstall", timeoutMs)
    }

    companion object {
        const val TOOL_NAME = "uninstall_app"
    }
}
