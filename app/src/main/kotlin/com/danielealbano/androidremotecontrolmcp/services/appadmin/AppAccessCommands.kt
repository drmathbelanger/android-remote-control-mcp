package com.danielealbano.androidremotecontrolmcp.services.appadmin

import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs

/** The `cmd shortcut` match flags: dynamic (1), pinned (2), manifest (8) and cached (16) shortcuts. */
private const val SHORTCUT_MATCH_ALL_FLAGS = 27

/** A runtime permission of an app, both validated. */
internal data class AppPermissionTarget(
    val packageName: String,
    val permission: String,
)

/** A new mode for an app op of an app, all validated. */
internal data class AppOpChange(
    val packageName: String,
    val op: String,
    val mode: String,
)

/**
 * The elevated command lines that read or change what an app may do: permissions, app ops, roles and shortcuts.
 * Every value is validated by the caller and quoted here with [ShellArgs.quote].
 */
internal object AppAccessCommands {
    fun setPermission(
        target: AppPermissionTarget,
        user: Int,
        granted: Boolean,
    ): String {
        val verb = if (granted) "grant" else "revoke"
        return "pm $verb --user $user ${ShellArgs.quote(target.packageName)} ${ShellArgs.quote(target.permission)}"
    }

    fun getAppOps(
        packageName: String,
        user: Int,
        op: String?,
    ): String {
        val command = "appops get --user $user ${ShellArgs.quote(packageName)}"
        return if (op == null) command else "$command ${ShellArgs.quote(op)}"
    }

    fun setAppOp(
        change: AppOpChange,
        user: Int,
    ): String =
        "appops set --user $user ${ShellArgs.quote(change.packageName)} ${ShellArgs.quote(change.op)} " +
            ShellArgs.quote(change.mode)

    fun getRoleHolders(
        role: String,
        user: Int,
    ): String = "cmd role get-role-holders --user $user ${ShellArgs.quote(role)}"

    fun addRoleHolder(
        role: String,
        packageName: String,
        user: Int,
    ): String = "cmd role add-role-holder --user $user ${ShellArgs.quote(role)} ${ShellArgs.quote(packageName)}"

    fun getShortcuts(
        packageName: String,
        user: Int,
    ): String =
        "cmd shortcut get-shortcuts --user $user --flags $SHORTCUT_MATCH_ALL_FLAGS " +
            ShellArgs.quote(packageName)
}
