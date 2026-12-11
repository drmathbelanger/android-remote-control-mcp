package com.danielealbano.androidremotecontrolmcp.services.appadmin

import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs

/** Where the elevated shell copies an APK before `pm install` reads it: the adb install folder, owned by the shell. */
internal const val SHELL_INSTALL_DIR = "/data/local/tmp"

/**
 * The elevated command lines that change an app's package state. Every value is validated by the caller and quoted
 * here with [ShellArgs.quote], so no value can inject a command.
 */
internal object AppAdminCommands {
    /**
     * Copies [stagedApk] (readable by the shell) to [SHELL_INSTALL_DIR], installs it there with `pm install -r` and
     * deletes the copy whatever the outcome, exiting with the status of the copy or of the install.
     */
    fun install(stagedApk: String): String {
        val source = ShellArgs.quote(stagedApk)
        val target = ShellArgs.quote("$SHELL_INSTALL_DIR/${stagedApk.substringAfterLast('/')}")
        return "cp $source $target && pm install -r $target; status=\$?; rm -f $target; exit \$status"
    }

    fun uninstall(
        packageName: String,
        keepData: Boolean,
    ): String = "pm uninstall ${if (keepData) "-k " else ""}${ShellArgs.quote(packageName)}"

    fun clear(
        packageName: String,
        user: Int,
        cacheOnly: Boolean,
    ): String = "pm clear --user $user ${if (cacheOnly) "--cache-only " else ""}${ShellArgs.quote(packageName)}"

    fun setEnabled(
        packageName: String,
        user: Int,
        enabled: Boolean,
    ): String = "pm ${if (enabled) "enable" else "disable-user"} --user $user ${ShellArgs.quote(packageName)}"

    fun setHidden(
        packageName: String,
        user: Int,
        hidden: Boolean,
    ): String = "pm ${if (hidden) "hide" else "unhide"} --user $user ${ShellArgs.quote(packageName)}"

    fun setSuspended(
        packageName: String,
        user: Int,
        suspended: Boolean,
    ): String = "pm ${if (suspended) "suspend" else "unsuspend"} --user $user ${ShellArgs.quote(packageName)}"

    fun forceStop(
        packageName: String,
        user: Int,
    ): String = "am force-stop --user $user ${ShellArgs.quote(packageName)}"
}
