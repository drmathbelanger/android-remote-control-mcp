package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppDetails
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppUsage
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
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

private const val PARAM_SINCE = "since"
private const val PARAM_UNTIL = "until"
private const val PARAM_LIMIT = "limit"
private const val DEFAULT_USAGE_LIMIT = 50
private const val MAX_USAGE_LIMIT = 500
private const val DEFAULT_USAGE_WINDOW_MS = 24L * 60L * 60L * 1000L
private const val USAGE_ACCESS_HINT =
    "Usage access is not granted to this app. Grant it with 'adb shell appops set <this app's package> " +
        "GET_USAGE_STATS allow', in Android settings (Special app access, Usage access), or with set_app_op."

private fun iso(millis: Long): String = Instant.ofEpochMilli(millis).toString()

private fun detailsJson(
    details: AppDetails,
    label: String?,
): JsonObject =
    buildJsonObject {
        put("package_id", details.packageName)
        put("name", label)
        put("version_name", details.versionName)
        put("version_code", details.versionCode)
        put("first_install_time", iso(details.firstInstallTime))
        put("last_update_time", iso(details.lastUpdateTime))
        put("installer", details.installer)
        put("enabled_setting", details.state.enabledSetting)
        put("enabled", details.state.enabled)
        put("system", details.state.system)
        put("suspended", details.state.suspended)
        put("stopped", details.state.stopped)
        put("uid", details.state.uid)
        put("target_sdk", details.targetSdk)
        put("min_sdk", details.minSdk)
        putJsonArray("granted_permissions") { details.permissions.filter { it.granted }.forEach { add(it.name) } }
        putJsonArray("denied_permissions") { details.permissions.filterNot { it.granted }.forEach { add(it.name) } }
        val sizes = details.sizes
        if (sizes == null) {
            put("sizes_unavailable", USAGE_ACCESS_HINT)
        } else {
            putJsonObject("sizes") {
                put("app_bytes", sizes.appBytes)
                put("data_bytes", sizes.dataBytes)
                put("cache_bytes", sizes.cacheBytes)
            }
        }
    }

/** MCP tool handler for `get_app_details`. */
class GetAppDetailsHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Returns the details of an installed app: version, install and update times, installer, state (enabled, " +
            "system, suspended, stopped), SDK levels, granted and denied permissions, and its app, data and cache " +
            "sizes (sizes need usage access for this app)."

    override fun schema(): ToolSchema = appAdminPackageSchema()

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val packageId = AppAdmin.packageId(arguments)
        val details =
            deps.packageInfo.details(packageId)
                ?: throw McpToolException.ActionFailed("Application '$packageId' is not installed")
        val label = deps.privacyToolGate.text(details.label, "app name")
        return McpToolUtils.untrustedTextResult(detailsJson(details, label).toString())
    }

    companion object {
        const val TOOL_NAME = "get_app_details"
    }
}

/** The period of `get_app_usage_stats`: `since` and `until` as epoch milliseconds, the last 24 hours by default. */
private fun usagePeriod(arguments: JsonObject?): Pair<Long, Long> {
    val until = timeOf(arguments, PARAM_UNTIL) ?: System.currentTimeMillis()
    val since = timeOf(arguments, PARAM_SINCE) ?: (until - DEFAULT_USAGE_WINDOW_MS)
    if (since >= until) throw McpToolException.InvalidParams("Parameter '$PARAM_SINCE' must be before '$PARAM_UNTIL'")
    return since to until
}

private fun timeOf(
    arguments: JsonObject?,
    name: String,
): Long? {
    val text = McpToolUtils.optionalString(arguments, name, "").ifEmpty { null } ?: return null
    return try {
        OffsetDateTime.parse(text).toInstant().toEpochMilli()
    } catch (_: DateTimeParseException) {
        throw McpToolException.InvalidParams(
            "Parameter '$name' must be an ISO-8601 date-time with offset, e.g. '2026-12-11T09:00:00-05:00'",
        )
    }
}

/** MCP tool handler for `get_app_usage_stats`. */
class GetAppUsageStatsHandler(
    deps: AppAdminToolDeps,
) : AppAdminHandler(deps) {
    override val toolName = TOOL_NAME

    override fun description(prefix: String): String =
        "Returns the time spent in each app over a period (foreground and visible time, last use), most used " +
            "first, from Android's usage statistics (aggregated by day, so the period is rounded). Needs usage " +
            "access for this app."

    override fun schema(): ToolSchema =
        appAdminSchema(emptyList()) {
            appAdminProperty(PARAM_SINCE, "string", "Start, ISO-8601 with offset (default: 24 hours before 'until')")
            appAdminProperty(PARAM_UNTIL, "string", "End, ISO-8601 with offset (default: now)")
            appAdminProperty(APP_ADMIN_PACKAGE_ID, "string", "Only this app (optional)")
            appAdminProperty(PARAM_LIMIT, "integer", "Maximum apps returned, 1-$MAX_USAGE_LIMIT (default 50)")
        }

    override suspend fun execute(arguments: JsonObject?): CallToolResult {
        val (since, until) = usagePeriod(arguments)
        val only =
            McpToolUtils
                .optionalString(arguments, APP_ADMIN_PACKAGE_ID, "")
                .ifEmpty { null }
                ?.let { ShellArgs.packageName(it, APP_ADMIN_PACKAGE_ID) }
        val limit = McpToolUtils.optionalInt(arguments, PARAM_LIMIT, DEFAULT_USAGE_LIMIT)
        if (limit !in 1..MAX_USAGE_LIMIT) {
            throw McpToolException.InvalidParams("Parameter '$PARAM_LIMIT' must be between 1 and $MAX_USAGE_LIMIT")
        }
        if (!deps.packageInfo.hasUsageAccess()) throw McpToolException.PermissionDenied(USAGE_ACCESS_HINT)
        val apps =
            deps.packageInfo
                .usage(since, until)
                .filter { if (only == null) it.foregroundMs > 0 || it.visibleMs > 0 else it.packageName == only }
                .sortedByDescending { it.foregroundMs }
                .take(limit)
        return McpToolUtils.untrustedTextResult(usageJson(since, until, apps).toString())
    }

    private suspend fun usageJson(
        since: Long,
        until: Long,
        apps: List<AppUsage>,
    ): JsonObject {
        val names = deps.privacyToolGate.texts(apps.map { deps.packageInfo.label(it.packageName) to "app name" })
        return buildJsonObject {
            put("since", iso(since))
            put("until", iso(until))
            putJsonArray("apps") {
                apps.forEachIndexed { index, app ->
                    add(
                        buildJsonObject {
                            put("package_id", app.packageName)
                            put("name", names[index])
                            put("foreground_ms", app.foregroundMs)
                            put("visible_ms", app.visibleMs)
                            put("last_used", iso(app.lastUsed))
                        },
                    )
                }
            }
        }
    }

    companion object {
        const val TOOL_NAME = "get_app_usage_stats"
    }
}
