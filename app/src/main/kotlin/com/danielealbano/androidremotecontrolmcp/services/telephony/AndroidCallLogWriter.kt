package com.danielealbano.androidremotecontrolmcp.services.telephony

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteException
import android.provider.CallLog.Calls
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * [CallLogWriter] over the call log provider. Deletes go to `Calls.CONTENT_URI` with an `_ID IN (...)` list of the
 * validated ids written as literals: the provider refuses deletes through its filter URI.
 */
class AndroidCallLogWriter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : CallLogWriter {
        override suspend fun insert(row: NewCallLogRow): Long =
            withContext(ioDispatcher) {
                requireWrite()
                val values =
                    ContentValues().apply {
                        put(Calls.NUMBER, row.number)
                        put(Calls.TYPE, row.typeCode)
                        put(Calls.DATE, row.dateMillis)
                        put(Calls.DURATION, row.durationSeconds)
                        put(Calls.NUMBER_PRESENTATION, Calls.PRESENTATION_ALLOWED)
                        put(Calls.NEW, if (row.read) 0 else 1)
                        put(Calls.IS_READ, if (row.read) 1 else 0)
                        row.handleId?.let { put(Calls.PHONE_ACCOUNT_ID, it) }
                        row.handleComponent?.let { put(Calls.PHONE_ACCOUNT_COMPONENT_NAME, it) }
                    }
                val uri =
                    written { context.contentResolver.insert(Calls.CONTENT_URI, values) }
                        ?: throw McpToolException.ActionFailed("Android did not write the call log entry")
                ContentUris.parseId(uri)
            }

        override suspend fun delete(ids: List<Long>): Int =
            withContext(ioDispatcher) {
                requireWrite()
                val selection = "${Calls._ID} IN (${ids.joinToString(",")})"
                written { context.contentResolver.delete(Calls.CONTENT_URI, selection, null) }
            }

        private fun requireWrite() {
            val granted = context.checkSelfPermission(Manifest.permission.WRITE_CALL_LOG)
            if (granted != PackageManager.PERMISSION_GRANTED) {
                throw TelephonyAccess.missingPermission(context.packageName, Manifest.permission.WRITE_CALL_LOG)
            }
        }

        private inline fun <T> written(block: () -> T): T =
            try {
                block()
            } catch (e: SecurityException) {
                throw TelephonyAccess.missingPermission(context.packageName, Manifest.permission.WRITE_CALL_LOG, e)
            } catch (e: SQLiteException) {
                throw McpToolException.ActionFailed("Android refused the call log change", e)
            }
    }
