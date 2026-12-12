package com.danielealbano.androidremotecontrolmcp.services.clipboard

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("ClipboardReadSignal")
class ClipboardReadSignalTest {
    private val read = ClipboardRead.Text("copied text")

    @Test
    @DisplayName("completes the pending request with its screen's read, once")
    fun firstReadWins() =
        runTest {
            val request = ClipboardReadSignal.begin()

            ClipboardReadSignal.report(request.id, read)
            ClipboardReadSignal.report(request.id, ClipboardRead.Text(null))

            assertEquals(read, request.result.await())
        }

    @Test
    @DisplayName("ignores another request's read, and a new request completes the old one with no read")
    fun requestsStayApart() =
        runTest {
            val first = ClipboardReadSignal.begin()
            val second = ClipboardReadSignal.begin()

            assertNull(first.result.await())
            ClipboardReadSignal.report(first.id, read)
            assertFalse(second.result.isCompleted)
            ClipboardReadSignal.report(second.id, read)
            assertEquals(read, second.result.await())
        }
}
