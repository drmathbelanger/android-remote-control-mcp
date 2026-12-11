package com.danielealbano.androidremotecontrolmcp.services.printing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.pdf.PrintedPdfDocument
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.Executors

/**
 * Hands one file to Android's print screen: a PDF as it is, an image fitted on one page. Writing runs off the main
 * thread; [onFinished] runs when the print screen is done with the document, printed or cancelled.
 */
internal class FilePrintDocumentAdapter(
    private val context: Context,
    private val uri: Uri,
    private val jobName: String,
    private val kind: PrintKind,
    private val onFinished: () -> Unit,
) : PrintDocumentAdapter() {
    private val executor = Executors.newSingleThreadExecutor()

    @Volatile
    private var attributes: PrintAttributes? = null

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        attributes = newAttributes
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
        } else {
            val isPdf = kind == PrintKind.PDF
            val contentType =
                if (isPdf) PrintDocumentInfo.CONTENT_TYPE_DOCUMENT else PrintDocumentInfo.CONTENT_TYPE_PHOTO
            val pageCount = if (isPdf) PrintDocumentInfo.PAGE_COUNT_UNKNOWN else 1
            val info =
                PrintDocumentInfo
                    .Builder(jobName)
                    .setContentType(contentType)
                    .setPageCount(pageCount)
                    .build()
            callback.onLayoutFinished(info, newAttributes != oldAttributes)
        }
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        executor.execute {
            val failure = writeDocument(FileOutputStream(destination.fileDescriptor))
            when {
                cancellationSignal?.isCanceled == true -> callback.onWriteCancelled()
                failure == null -> callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                else -> callback.onWriteFailed(failure)
            }
        }
    }

    override fun onFinish() {
        executor.shutdown()
        onFinished()
    }

    /** Writes the document to [output] (the print screen owns and closes its descriptor); returns why it failed. */
    private fun writeDocument(output: OutputStream): String? =
        try {
            if (kind == PrintKind.PDF) copyPdf(output) else writeImagePage(output)
            output.flush()
            null
        } catch (e: IOException) {
            "Cannot print the file: ${e.message}"
        } catch (e: SecurityException) {
            "Android refused to read the file: ${e.message}"
        }

    private fun copyPdf(output: OutputStream) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("the file cannot be opened")
        input.use { it.copyTo(output) }
    }

    private fun writeImagePage(output: OutputStream) {
        val layout = attributes ?: throw IOException("the print layout is not ready")
        val bitmap = decodeImage()
        val document = PrintedPdfDocument(context, layout)
        try {
            val page = document.startPage(0)
            val content = page.info.contentRect
            val box =
                fitCentered(
                    PrintBox(
                        content.left.toFloat(),
                        content.top.toFloat(),
                        content.width().toFloat(),
                        content.height().toFloat(),
                    ),
                    bitmap.width,
                    bitmap.height,
                )
            val target = RectF(box.left, box.top, box.left + box.width, box.top + box.height)
            page.canvas.drawBitmap(bitmap, null, target, Paint(Paint.FILTER_BITMAP_FLAG))
            document.finishPage(page)
            document.writeTo(output)
        } finally {
            document.close()
            bitmap.recycle()
        }
    }

    private fun decodeImage(): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.setTargetSampleSize(printSampleSize(info.size.width, info.size.height))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
}
