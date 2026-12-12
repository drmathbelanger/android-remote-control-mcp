package com.danielealbano.androidremotecontrolmcp.services.telephony

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException

/** The errors the telephony services raise when Android refuses an access, each naming how to get it. */
internal object TelephonyAccess {
    /** The app op that lets Telecom bind the call companion service (see [CallCompanionService]). */
    const val MANAGE_ONGOING_CALLS_OP = "MANAGE_ONGOING_CALLS"

    /** The `adb` command that grants [permission] (a full `android.permission.*` name) to [packageName]. */
    fun grantCommand(
        packageName: String,
        permission: String,
    ): String = "adb shell pm grant $packageName $permission"

    /** The `adb` command that allows the app op [op] for [packageName]. */
    fun appOpCommand(
        packageName: String,
        op: String,
    ): String = "adb shell appops set $packageName $op allow"

    /** [permission] is not granted: the error names it and the command that grants it. */
    fun missingPermission(
        packageName: String,
        permission: String,
        cause: Throwable? = null,
    ): McpToolException.PermissionDenied =
        McpToolException.PermissionDenied(
            "${permission.substringAfterLast('.')} is not granted: ${grantCommand(packageName, permission)}",
            cause,
        )
}
