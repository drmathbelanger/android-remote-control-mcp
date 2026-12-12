package com.danielealbano.androidremotecontrolmcp.services.telephony

/** A row of Android's blocked numbers list; both numbers as Android stored them. */
data class BlockedNumberRow(
    val blockedId: Long,
    val number: String?,
    val e164Number: String?,
)

/** What `block_number` did: [blockedId] is null when the number was already blocked under another form. */
data class BlockOutcome(
    val blockedId: Long?,
    val alreadyBlocked: Boolean,
)

/**
 * Android's blocked numbers (`BlockedNumberContract`), on the IO dispatcher. Android lets only the default phone app,
 * the default SMS app and carrier apps use them: for any other app every call throws
 * [com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.PermissionDenied] saying so.
 */
interface BlockedNumberStore {
    /** The rows by id, from [offset], at most [limit]. */
    suspend fun list(
        limit: Int,
        offset: Int,
    ): List<BlockedNumberRow>

    suspend fun block(number: String): BlockOutcome

    /** Unblocks every row matching [number] in any form; how many rows were removed. */
    suspend fun unblockNumber(number: String): Int

    /** Removes the row [blockedId]; 1, or 0 when there is none. */
    suspend fun unblockId(blockedId: Long): Int
}
