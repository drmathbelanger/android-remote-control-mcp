package com.danielealbano.androidremotecontrolmcp.services.printing

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Print layout")
class PrintLayoutTest {
    @Test
    fun `print kind follows the MIME type, then the extension`() {
        assertEquals(PrintKind.PDF, PrintKind.of("doc.bin", "application/pdf"))
        assertEquals(PrintKind.PDF, PrintKind.of("Report.PDF", null))
        assertEquals(PrintKind.IMAGE, PrintKind.of("photo.HEIC", null))
        assertEquals(PrintKind.IMAGE, PrintKind.of("noext", "image/png"))
        assertNull(PrintKind.of("movie.mp4", "video/mp4"))
        assertNull(PrintKind.of("notes.txt", "text/plain"))
    }

    @Test
    fun `sample size keeps every side within the limit`() {
        assertEquals(1, printSampleSize(4000, 3000))
        assertEquals(1, printSampleSize(MAX_PRINT_IMAGE_SIDE, 10))
        assertEquals(2, printSampleSize(MAX_PRINT_IMAGE_SIDE + 1, 10))
        assertEquals(4, printSampleSize(12_000, 9_000))
    }

    @Test
    fun `an image is fitted whole and centered`() {
        val wide = fitCentered(PrintBox(10f, 20f, 100f, 200f), imageWidth = 400, imageHeight = 200)
        val tall = fitCentered(PrintBox(0f, 0f, 100f, 100f), imageWidth = 50, imageHeight = 200)

        assertEquals(PrintBox(10f, 95f, 100f, 50f), wide)
        assertEquals(PrintBox(37.5f, 0f, 25f, 100f), tall)
    }
}
