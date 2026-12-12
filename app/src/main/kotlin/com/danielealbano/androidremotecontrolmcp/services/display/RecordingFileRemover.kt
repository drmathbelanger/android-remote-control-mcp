package com.danielealbano.androidremotecontrolmcp.services.display

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
import java.io.IOException
import javax.inject.Inject

/** Reads and removes the file of a screen recording, given by the URI `createFileUri` returned. */
interface RecordingFileRemover {
    /** Whether the file [uri] is empty (just created); false when it has content or its size cannot be read. */
    fun isEmpty(uri: Uri): Boolean

    /** Deletes the file [uri]; false when it could not be deleted. */
    fun remove(uri: Uri): Boolean
}

/** [RecordingFileRemover] over the Storage Access Framework, with the content resolver as a fallback. */
class DocumentRecordingFileRemover
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : RecordingFileRemover {
        override fun isEmpty(uri: Uri): Boolean =
            try {
                context.contentResolver.openFileDescriptor(uri, MODE_READ)?.use { it.statSize == 0L } == true
            } catch (e: IOException) {
                Log.w(TAG, "Could not read the size of the recording file", e)
                false
            } catch (e: SecurityException) {
                Log.w(TAG, "Not allowed to read the size of the recording file", e)
                false
            }

        override fun remove(uri: Uri): Boolean =
            try {
                if (DocumentsContract.isDocumentUri(context, uri)) {
                    DocumentsContract.deleteDocument(context.contentResolver, uri)
                } else {
                    context.contentResolver.delete(uri, null, null) > 0
                }
            } catch (e: FileNotFoundException) {
                Log.w(TAG, "The recording file to delete was not found", e)
                false
            } catch (e: SecurityException) {
                Log.w(TAG, "Not allowed to delete the recording file", e)
                false
            } catch (e: UnsupportedOperationException) {
                Log.w(TAG, "The storage provider cannot delete the recording file", e)
                false
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "The storage provider rejected the deletion of the recording file", e)
                false
            }

        private companion object {
            const val TAG = "MCP:RecordingFile"
            const val MODE_READ = "r"
        }
    }
