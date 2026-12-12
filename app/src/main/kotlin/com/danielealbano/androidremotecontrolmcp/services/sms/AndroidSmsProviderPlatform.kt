package com.danielealbano.androidremotecontrolmcp.services.sms

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.Telephony
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val PART_ORDER = "_id ASC"
private const val CANONICAL_ADDRESSES = "canonical-addresses"

/**
 * [SmsProviderPlatform] over the SMS, MMS and conversation providers, on the IO dispatcher. The conversation provider
 * ignores paging parameters, so every query pages by moving its cursor.
 */
class AndroidSmsProviderPlatform
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : SmsProviderPlatform {
        private val resolver: ContentResolver get() = context.contentResolver

        override suspend fun rows(
            query: SmsQuery,
            offset: Int,
            limit: Int,
        ): List<SmsRow> =
            withContext(ioDispatcher) {
                val cursor =
                    resolver.query(
                        uriOf(query.table),
                        query.projection.toTypedArray(),
                        query.selection,
                        query.args.toTypedArray(),
                        query.sortOrder,
                    )
                checkNotNull(cursor) { "The SMS provider returned no cursor" }.use { pageOf(it, offset, limit) }
            }

        override suspend fun mmsParts(mmsId: Long): List<SmsRow> =
            withContext(ioDispatcher) {
                val uri = Uri.withAppendedPath(Telephony.Mms.CONTENT_URI, "$mmsId/part")
                val cursor = resolver.query(uri, null, null, null, PART_ORDER)
                checkNotNull(cursor) { "The MMS provider returned no cursor" }.use { pageOf(it, 0, Int.MAX_VALUE) }
            }

        override suspend fun mmsAddresses(mmsId: Long): List<SmsRow> =
            withContext(ioDispatcher) {
                val uri = Telephony.Mms.Addr.getAddrUriForMessage(mmsId.toString())
                val cursor = resolver.query(uri, null, null, null, null)
                checkNotNull(cursor) { "The MMS provider returned no cursor" }.use { pageOf(it, 0, Int.MAX_VALUE) }
            }

        override suspend fun copyPart(
            partId: Long,
            target: Uri,
        ): Long =
            withContext(ioDispatcher) {
                val source = Uri.withAppendedPath(Telephony.Mms.CONTENT_URI, "part/$partId")
                val input = checkNotNull(resolver.openInputStream(source)) { "The MMS part could not be opened" }
                input.use { from ->
                    val output = checkNotNull(resolver.openOutputStream(target, "wt")) { "No file to write to" }
                    output.use { to -> from.copyTo(to) }
                }
            }

        override suspend fun markRead(
            table: SmsTable,
            id: Long,
        ): Int =
            withContext(ioDispatcher) {
                val values =
                    ContentValues().apply {
                        put(Telephony.Sms.READ, 1)
                        put(Telephony.Sms.SEEN, 1)
                    }
                resolver.update(ContentUris.withAppendedId(uriOf(table), id), values, null, null)
            }

        override suspend fun delete(
            table: SmsTable,
            id: Long,
        ): Int = withContext(ioDispatcher) { resolver.delete(ContentUris.withAppendedId(uriOf(table), id), null, null) }

        private fun uriOf(table: SmsTable): Uri =
            when (table) {
                SmsTable.SMS -> Telephony.Sms.CONTENT_URI
                SmsTable.MMS -> Telephony.Mms.CONTENT_URI
                SmsTable.THREADS -> threadsUri()
                SmsTable.CANONICAL_ADDRESSES -> Uri.withAppendedPath(Telephony.MmsSms.CONTENT_URI, CANONICAL_ADDRESSES)
            }

        // The conversations themselves (the threads table), not their last messages
        private fun threadsUri(): Uri {
            val conversations = Telephony.Threads.CONTENT_URI
            return conversations
                .buildUpon()
                .appendQueryParameter("simple", "true")
                .build()
        }

        private fun pageOf(
            cursor: Cursor,
            offset: Int,
            limit: Int,
        ): List<SmsRow> {
            val names = cursor.columnNames
            val rows = ArrayList<SmsRow>()
            var more = limit > 0 && cursor.moveToPosition(offset)
            while (more) {
                rows += names.indices.associate { index -> names[index] to valueAt(cursor, index) }
                more = rows.size < limit && cursor.moveToNext()
            }
            return rows
        }

        private fun valueAt(
            cursor: Cursor,
            index: Int,
        ): Any? =
            when (cursor.getType(index)) {
                Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index)
                Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(index)
                Cursor.FIELD_TYPE_STRING -> cursor.getString(index)
                else -> null
            }
    }
