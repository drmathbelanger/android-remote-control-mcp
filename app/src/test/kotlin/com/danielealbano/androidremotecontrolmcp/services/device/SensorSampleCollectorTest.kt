package com.danielealbano.androidremotecontrolmcp.services.device

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("collectSamples")
class SensorSampleCollectorTest {
    private fun sample(index: Int) = SensorSample(index.toLong(), 3, listOf(index.toFloat()))

    @Test
    fun `stops at the requested number of samples and unregisters`() =
        runTest {
            var unregistered = 0
            val batch =
                collectSamples(maxSamples = 2, durationMs = 5_000) { onSample ->
                    (1..5).forEach { onSample(sample(it)) }
                    SensorRegistration { unregistered++ }
                }

            assertEquals(listOf(sample(1), sample(2)), batch?.samples)
            assertFalse(batch!!.timedOut)
            assertEquals(1, unregistered)
        }

    @Test
    fun `returns what arrived when the duration passes`() =
        runTest {
            var unregistered = false
            var emit: ((SensorSample) -> Unit)? = null
            val read =
                async {
                    collectSamples(maxSamples = 10, durationMs = 1_000) { onSample ->
                        emit = onSample
                        SensorRegistration { unregistered = true }
                    }
                }
            runCurrent()
            emit?.invoke(sample(7))
            advanceTimeBy(1_001)
            val batch = read.await()

            assertEquals(listOf(sample(7)), batch?.samples)
            assertTrue(batch!!.timedOut)
            assertTrue(unregistered)
        }

    @Test
    fun `a refused listener returns null`() =
        runTest {
            assertNull(collectSamples(maxSamples = 1, durationMs = 1_000) { null })
        }

    @Test
    fun `a cancelled read still unregisters`() =
        runTest {
            var unregistered = false
            val read =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    collectSamples(maxSamples = 1, durationMs = 10_000) {
                        SensorRegistration { unregistered = true }
                    }
                }
            delay(100)
            read.cancel()
            read.join()

            assertTrue(unregistered)
        }
}
