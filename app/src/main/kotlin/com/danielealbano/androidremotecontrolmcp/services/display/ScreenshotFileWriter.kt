package com.danielealbano.androidremotecontrolmcp.services.display

import android.content.Context
import android.graphics.Bitmap
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.storage.FileOperationProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject

/** The image formats `save_screenshot` writes. */
enum class ScreenshotFileFormat(
    val mimeType: String,
) {
    PNG("image/png"),
    JPEG("image/jpeg"),
}

/** Writes a screenshot to a file of an authorized storage location. */
interface ScreenshotFileWriter {
    /**
     * Encodes [bitmap] as [format] ([quality] 1 to 100 applies to JPEG) and writes it to [path] of the storage
     * location [locationId], replacing the file when it exists.
     *
     * @return the size of the file in bytes.
     * @throws McpToolException from the storage location checks, or ActionFailed when encoding or writing fails.
     */
    suspend fun write(
        locationId: String,
        path: String,
        bitmap: Bitmap,
        format: ScreenshotFileFormat,
        quality: Int,
    ): Long
}

/** [ScreenshotFileWriter] over [FileOperationProvider.createFileUri] and the content resolver. */
class ScreenshotFileWriterImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val fileOperationProvider: FileOperationProvider,
    ) : ScreenshotFileWriter {
        override suspend fun write(
            locationId: String,
            path: String,
            bitmap: Bitmap,
            format: ScreenshotFileFormat,
            quality: Int,
        ): Long {
            val bytes = encode(bitmap, format, quality)
            val uri = fileOperationProvider.createFileUri(locationId, path, format.mimeType)
            try {
                val stream =
                    context.contentResolver.openOutputStream(uri, WRITE_TRUNCATE)
                        ?: throw IOException("The storage provider returned no output stream")
                stream.use { it.write(bytes) }
            } catch (e: IOException) {
                throw McpToolException.ActionFailed("Writing the screenshot to '$path' failed: ${e.message}", e)
            }
            return bytes.size.toLong()
        }

        private fun encode(
            bitmap: Bitmap,
            format: ScreenshotFileFormat,
            quality: Int,
        ): ByteArray {
            val encoded = ByteArrayOutputStream()
            val compressFormat =
                when (format) {
                    ScreenshotFileFormat.PNG -> Bitmap.CompressFormat.PNG
                    ScreenshotFileFormat.JPEG -> Bitmap.CompressFormat.JPEG
                }
            if (!bitmap.compress(compressFormat, quality, encoded)) {
                throw McpToolException.ActionFailed("Encoding the screenshot as ${format.name} failed")
            }
            return encoded.toByteArray()
        }

        private companion object {
            const val WRITE_TRUNCATE = "wt"
        }
    }
