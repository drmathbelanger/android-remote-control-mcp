package com.danielealbano.androidremotecontrolmcp.services.inputmethods

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("InputMethodPickerSignal")
class InputMethodPickerSignalTest {
    @Test
    @DisplayName("completes the pending request with the first report only")
    fun firstReportWins() =
        runTest {
            val request = InputMethodPickerSignal.begin()

            InputMethodPickerSignal.report(true)
            InputMethodPickerSignal.report(false)

            assertTrue(request.await())
        }

    @Test
    @DisplayName("a new request answers the unanswered one as not shown")
    fun newRequestReplacesOld() =
        runTest {
            val first = InputMethodPickerSignal.begin()
            val second = InputMethodPickerSignal.begin()

            assertFalse(first.await())
            assertFalse(second.isCompleted)
            InputMethodPickerSignal.report(true)
            assertTrue(second.await())
        }
}
