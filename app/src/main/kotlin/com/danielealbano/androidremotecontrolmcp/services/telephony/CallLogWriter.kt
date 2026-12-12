package com.danielealbano.androidremotecontrolmcp.services.telephony

/** A call log row to write: [typeCode] is a `CallLog.Calls.*_TYPE`, and the handle names the SIM when known. */
data class NewCallLogRow(
    val number: String,
    val typeCode: Int,
    val dateMillis: Long,
    val durationSeconds: Long,
    val read: Boolean,
    val handleId: String?,
    val handleComponent: String?,
)

/**
 * Writes and deletes call log rows, on the IO dispatcher. Both need `WRITE_CALL_LOG`: without it they throw
 * [com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.PermissionDenied] naming the `adb` command that
 * grants it.
 */
interface CallLogWriter {
    /** Inserts [row] and returns its call log id. */
    suspend fun insert(row: NewCallLogRow): Long

    /** Deletes the rows with [ids] (validated positive numbers) and returns how many Android deleted. */
    suspend fun delete(ids: List<Long>): Int
}
