package com.danielealbano.androidremotecontrolmcp.services.printing

/** What a print job holds: a PDF passed as it is, or an image laid out on one page. */
enum class PrintKind {
    PDF,
    IMAGE,
    ;

    companion object {
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")

        /** The kind of the file named [fileName] or with the MIME type [mimeType], or null when it cannot print. */
        fun of(
            fileName: String,
            mimeType: String?,
        ): PrintKind? {
            val extension = fileName.substringAfterLast('.', "").lowercase()
            return when {
                mimeType == "application/pdf" || extension == "pdf" -> PDF
                mimeType?.startsWith("image/") == true || extension in IMAGE_EXTENSIONS -> IMAGE
                else -> null
            }
        }
    }
}

/**
 * A request to print.
 *
 * @property uri The `file://` or `content://` URI of what to print.
 * @property jobName The name of the print job, shown in Android's print screen.
 * @property kind A PDF or an image.
 */
data class PrintRequest(
    val uri: String,
    val jobName: String,
    val kind: PrintKind,
)

/** Opens Android's print screen; Android shows it every time, and the user picks the printer and prints. */
interface PrintLauncher {
    /** Whether the device supports printing at all. */
    fun isPrintingSupported(): Boolean

    /** Opens Android's print screen for [request]; returns once it is asked to open, not once anything prints. */
    fun launch(request: PrintRequest)
}
