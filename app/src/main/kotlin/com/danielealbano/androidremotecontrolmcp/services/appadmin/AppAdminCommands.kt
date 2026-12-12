package com.danielealbano.androidremotecontrolmcp.services.appadmin

import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs

/** Where the elevated shell copies an APK before `pm install` reads it: the adb install folder, owned by the shell. */
internal const val SHELL_INSTALL_DIR = "/data/local/tmp"

/**
 * Seconds `pm clear --cache-only` may take before it is stopped. Android silently ignores the request from a caller
 * without `INTERNAL_DELETE_CACHE_FILES` (the adb shell has only `DELETE_CACHE_FILES`) and never calls back, so `pm`
 * would wait forever (AOSP `IPackageManagerImpl.deleteApplicationCacheFilesAsUser`).
 */
internal const val CLEAR_CACHE_TIMEOUT_SECONDS = 12

/** The exit code of toybox `timeout` when it stopped the command. */
internal const val TIMEOUT_EXIT_CODE = 124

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

    /** `pm clear`; with [cacheOnly], `pm clear --cache-only` under `timeout` (see [CLEAR_CACHE_TIMEOUT_SECONDS]). */
    fun clear(
        packageName: String,
        user: Int,
        cacheOnly: Boolean,
    ): String =
        if (cacheOnly) {
            "timeout $CLEAR_CACHE_TIMEOUT_SECONDS pm clear --user $user --cache-only ${ShellArgs.quote(packageName)}"
        } else {
            "pm clear --user $user ${ShellArgs.quote(packageName)}"
        }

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
