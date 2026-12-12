package com.danielealbano.androidremotecontrolmcp.services.inputmethods

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("InputMethodPickerSignal")
class InputMethodPickerSignalTest {
    private val focused = PickerActivityReport(gotFocus = true, requests = 2)

    @Test
    @DisplayName("completes the pending request with its screen's report, once")
    fun firstReportWins() =
        runTest {
            val request = InputMethodPickerSignal.begin()

            InputMethodPickerSignal.report(request.id, focused)
            InputMethodPickerSignal.report(request.id, PickerActivityReport(gotFocus = false, requests = 0))

            assertEquals(focused, request.result.await())
        }

    @Test
    @DisplayName("ignores the report of another request's screen")
    fun ignoresOtherScreen() =
        runTest {
            val request = InputMethodPickerSignal.begin()

            InputMethodPickerSignal.report(request.id + 1, focused)

            assertFalse(request.result.isCompleted)
            InputMethodPickerSignal.report(request.id, focused)
            assertEquals(focused, request.result.await())
        }

    @Test
    @DisplayName("a new request completes the unanswered one with no report")
    fun newRequestReplacesOld() =
        runTest {
            val first = InputMethodPickerSignal.begin()
            val second = InputMethodPickerSignal.begin()

            assertNull(first.result.await())
            assertFalse(second.result.isCompleted)
            InputMethodPickerSignal.report(first.id, focused)
            assertFalse(second.result.isCompleted)
            InputMethodPickerSignal.report(second.id, focused)
            assertEquals(focused, second.result.await())
        }
}
