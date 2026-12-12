package com.danielealbano.androidremotecontrolmcp.services.mediaroute

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Output switcher requests")
class OutputSwitcherRequestsTest {
    @Test
    fun `the answer of the activity reaches the request it was started for`() =
        runTest {
            val first = OutputSwitcherRequests.register()
            val second = OutputSwitcherRequests.register()

            OutputSwitcherRequests.complete(second.id, shown = true)

            assertNotEquals(first.id, second.id)
            assertTrue(second.shown.await())
            assertFalse(first.shown.isCompleted)
            OutputSwitcherRequests.remove(first.id)
        }

    @Test
    fun `an answer after the tool stopped waiting is dropped`() {
        val request = OutputSwitcherRequests.register()

        OutputSwitcherRequests.remove(request.id)
        OutputSwitcherRequests.complete(request.id, shown = true)
        OutputSwitcherRequests.complete(OutputSwitcherRequests.NO_REQUEST, shown = true)

        assertFalse(request.shown.isCompleted)
    }

    @Test
    fun `the answer maps to the outcome, and no answer means the activity never came to the foreground`() {
        assertEquals(OutputSwitcherOutcome.SHOWN, outputSwitcherOutcome(true))
        assertEquals(OutputSwitcherOutcome.REFUSED, outputSwitcherOutcome(false))
        assertEquals(OutputSwitcherOutcome.NOT_STARTED, outputSwitcherOutcome(null))
    }
}
