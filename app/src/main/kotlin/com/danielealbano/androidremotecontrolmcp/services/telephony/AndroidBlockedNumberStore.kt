package com.danielealbano.androidremotecontrolmcp.services.telephony

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.BlockedNumberContract
import android.provider.BlockedNumberContract.BlockedNumbers
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.contacts.long
import com.danielealbano.androidremotecontrolmcp.services.contacts.readRows
import com.danielealbano.androidremotecontrolmcp.services.contacts.string
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

private val PROJECTION =
    arrayOf(BlockedNumbers.COLUMN_ID, BlockedNumbers.COLUMN_ORIGINAL_NUMBER, BlockedNumbers.COLUMN_E164_NUMBER)
private const val ID_ORDER = "${BlockedNumbers.COLUMN_ID} ASC"
private const val BY_ORIGINAL = "${BlockedNumbers.COLUMN_ORIGINAL_NUMBER} = ?"

/**
 * Android lets only the default phone app, the default SMS app, carrier apps and apps allowed the `WRITE_SMS` app op
 * use the blocked numbers (the app op measured on Android 17, 2026-12-11).
 */
internal fun blockedNumbersDeniedMessage(packageName: String): String =
    "Android lets only the default phone app, the default SMS app, carrier apps and apps allowed to write SMS read " +
        "or change the blocked numbers. Allow this app once: " +
        "${TelephonyAccess.appOpCommand(packageName, WRITE_SMS_OP)} (it also lets the app write the SMS database)"

private const val WRITE_SMS_OP = "WRITE_SMS"

/** Android supports blocking numbers for one user at a time (the primary user). */
internal const val BLOCKING_UNSUPPORTED_MESSAGE = "This Android user cannot block numbers (only the primary user can)"

/** [BlockedNumberStore] over `BlockedNumberContract`; the paging is done on the cursor's rows. */
class AndroidBlockedNumberStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : BlockedNumberStore {
        private val resolver: ContentResolver get() = context.contentResolver

        override suspend fun list(
            limit: Int,
            offset: Int,
        ): List<BlockedNumberRow> =
            guarded {
                val rows = resolver.query(BlockedNumbers.CONTENT_URI, PROJECTION, null, null, ID_ORDER)?.use(::readRows)
                rows.orEmpty().drop(offset).take(limit).map { row ->
                    BlockedNumberRow(
                        blockedId = row.long(BlockedNumbers.COLUMN_ID) ?: 0L,
                        number = row.string(BlockedNumbers.COLUMN_ORIGINAL_NUMBER),
                        e164Number = row.string(BlockedNumbers.COLUMN_E164_NUMBER),
                    )
                }
            }

        override suspend fun block(number: String): BlockOutcome =
            guarded {
                if (BlockedNumberContract.isBlocked(context, number)) {
                    BlockOutcome(idOf(number), alreadyBlocked = true)
                } else {
                    val values = ContentValues().apply { put(BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number) }
                    val uri =
                        resolver.insert(BlockedNumbers.CONTENT_URI, values)
                            ?: throw McpToolException.ActionFailed("Android did not block the number")
                    BlockOutcome(ContentUris.parseId(uri), alreadyBlocked = false)
                }
            }

        override suspend fun unblockNumber(number: String): Int =
            guarded {
                BlockedNumberContract.unblock(context, number)
            }

        override suspend fun unblockId(blockedId: Long): Int =
            guarded {
                resolver.delete(ContentUris.withAppendedId(BlockedNumbers.CONTENT_URI, blockedId), null, null)
            }

        // The row stored with exactly this original number; null when it was blocked under another form
        private fun idOf(number: String): Long? {
            val cursor = resolver.query(BlockedNumbers.CONTENT_URI, PROJECTION, BY_ORIGINAL, arrayOf(number), null)
            return cursor?.use(::readRows)?.firstOrNull()?.long(BlockedNumbers.COLUMN_ID)
        }

        private suspend fun <T> guarded(block: () -> T): T =
            withContext(ioDispatcher) {
                try {
                    if (!BlockedNumberContract.canCurrentUserBlockNumbers(context)) {
                        throw McpToolException.ActionFailed(BLOCKING_UNSUPPORTED_MESSAGE)
                    }
                    block()
                } catch (e: SecurityException) {
                    throw McpToolException.PermissionDenied(blockedNumbersDeniedMessage(context.packageName), e)
                }
            }
    }
