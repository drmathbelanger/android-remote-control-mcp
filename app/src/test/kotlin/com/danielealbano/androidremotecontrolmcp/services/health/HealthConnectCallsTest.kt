package com.danielealbano.androidremotecontrolmcp.services.health

import android.health.connect.HealthConnectException
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

private typealias StringCall = HealthConnectCall<String>

@DisplayName("awaitHealthConnect")
class HealthConnectCallsTest {
    private suspend fun failureOf(call: StringCall) = runCatching { awaitHealthConnect(call) }.exceptionOrNull()

    private fun errorOf(code: Int): HealthConnectException = mockk { every { errorCode } returns code }

    @Test
    fun `returns what Health Connect delivers`() =
        runTest {
            val call: StringCall = { executor, receiver -> executor.execute { receiver.onResult("ok") } }

            val value = awaitHealthConnect(call)

            assertEquals("ok", value)
        }

    @Test
    fun `maps Health Connect errors by their code, without Health Connect's exception`() =
        runTest {
            val cases =
                listOf(
                    HealthConnectException.ERROR_SECURITY to HealthConnectFailure.PermissionDenied::class.java,
                    HealthConnectException.ERROR_RATE_LIMIT_EXCEEDED to HealthConnectFailure.RateLimited::class.java,
                    HealthConnectException.ERROR_IO to HealthConnectFailure.Failed::class.java,
                )
            cases.forEach { (code, expected) ->
                val error = errorOf(code)

                val failure = failureOf { _, receiver -> receiver.onError(error) }

                assertInstanceOf(expected, failure)
                // Debug-mode stack trace recovery may chain a copy of the failure, never Health Connect's exception
                assertFalse(generateSequence(failure) { it.cause }.any { it is HealthConnectException })
            }
            val io = failureOf { _, receiver -> receiver.onError(errorOf(HealthConnectException.ERROR_IO)) }
            val failed = assertInstanceOf(HealthConnectFailure.Failed::class.java, io)
            assertEquals(HealthConnectException.ERROR_IO, failed.code)
        }

    @Test
    fun `maps what the call throws before answering`() =
        runTest {
            val security = failureOf { _, _ -> throw SecurityException("READ_STEPS") }
            val invalid = failureOf { _, _ -> throw IllegalArgumentException("page size") }

            assertInstanceOf(HealthConnectFailure.PermissionDenied::class.java, security)
            val failed = assertInstanceOf(HealthConnectFailure.Failed::class.java, invalid)
            assertEquals(HealthConnectException.ERROR_INVALID_ARGUMENT, failed.code)
        }

    @Test
    fun `gives up when Health Connect never answers`() =
        runTest {
            val failure = failureOf { _, _ -> }

            assertInstanceOf(HealthConnectFailure.TimedOut::class.java, failure)
        }
}
