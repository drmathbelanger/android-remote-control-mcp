package com.danielealbano.androidremotecontrolmcp.services.device

/** The newest lines of a log dump that fit the limits, and how many older lines were left out. */
data class LogTail(
    val lines: List<String>,
    val droppedLines: Int,
) {
    val text: String get() = lines.joinToString("\n")
}

/** Runs `logcat` as the app user, which shows other apps' logs only with `READ_LOGS`. */
interface LogcatReader {
    /** The app's package name, for the adb command that grants it `READ_LOGS`. */
    val packageName: String

    /** True when the app holds `android.permission.READ_LOGS`. */
    fun hasReadLogs(): Boolean

    /** The uid of the installed package [packageName], or null when no such package is installed. */
    fun uidOf(packageName: String): Int?

    /**
     * Runs `logcat` with [args] (a dump: the args include `-d` or `-t`) and returns its newest lines within [maxLines]
     * and [maxBytes].
     *
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.ActionFailed logcat could not start or
     *   did not end in time
     */
    suspend fun dump(
        args: List<String>,
        maxLines: Int,
        maxBytes: Int,
    ): LogTail
}
