package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.services.mcp.AccountsHealthToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.PrivacyToolDeps

/**
 * Registers every enabled accounts & health tool. They are listed whatever the permissions: each refuses the call
 * with what to grant when its access is missing, and the Health Connect tools explain Android 13 below API 34.
 */
fun registerAccountsHealthTools(
    registrar: LoggedToolRegistrar,
    deps: AccountsHealthToolDeps,
    privacy: PrivacyToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    val context = AccountsHealthToolContext(deps, privacy, toolNamePrefix)
    if (perms.isToolEnabled(ListAccountsHandler.TOOL_NAME)) {
        val includeHidden =
            perms.isParamEnabled(ListAccountsHandler.TOOL_NAME, ListAccountsHandler.PARAM_INCLUDE_HIDDEN)
        ListAccountsHandler(context, includeHidden).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(GetHealthConnectStatusHandler.TOOL_NAME)) {
        GetHealthConnectStatusHandler(context).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ListHealthRecordTypesHandler.TOOL_NAME)) {
        ListHealthRecordTypesHandler(context).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ReadHealthRecordsHandler.TOOL_NAME)) {
        ReadHealthRecordsHandler(context).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(AggregateHealthDataHandler.TOOL_NAME)) {
        AggregateHealthDataHandler(context).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(OpenHealthPermissionsHandler.TOOL_NAME)) {
        OpenHealthPermissionsHandler(context).register(registrar, toolNamePrefix)
    }
}
