package com.danielealbano.androidremotecontrolmcp.services.sms

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

private const val PDU_DIRECTORY = "mms_pdu"
private const val AUTHORITY_SUFFIX = ".mmspdu"
private const val PDU_TYPE = "application/vnd.wap.mms-message"
private val PDU_NAME = Regex("[A-Za-z0-9-]+\\.pdu")

/**
 * Serves the MMS PDUs this app writes before `SmsManager.sendMultimediaMessage`, read-only, to the phone process the
 * system grants the URI to. Not exported: only a URI grant opens a file, and only a `.pdu` file of its directory.
 */
class MmsPduProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(
        uri: Uri,
        mode: String,
    ): ParcelFileDescriptor {
        val name = uri.lastPathSegment
        if (mode != "r" || name == null || !PDU_NAME.matches(name)) throw FileNotFoundException("No such MMS PDU")
        return ParcelFileDescriptor.open(File(directoryOf(requireContext()), name), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = PDU_TYPE

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        /** The directory of the PDUs waiting to be sent, in the app's cache. */
        fun directoryOf(context: Context): File = File(context.cacheDir, PDU_DIRECTORY)

        /** The content URI of the PDU file [name]. */
        fun uriOf(
            context: Context,
            name: String,
        ): Uri =
            Uri
                .Builder()
                .scheme("content")
                .authority(context.packageName + AUTHORITY_SUFFIX)
                .appendPath(name)
                .build()
    }
}
