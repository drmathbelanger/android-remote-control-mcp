package com.danielealbano.androidremotecontrolmcp.services.device

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("DevicePowerControllerImpl")
class DevicePowerControllerImplTest {
    private val runner = mockk<ElevatedCommandRunner>()

    // A plain supervisor, as in production: a failed run stays in its Deferred (backgroundScope would report it)
    private fun TestScope.supervisedScope(): CoroutineScope {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return CoroutineScope(SupervisorJob() + dispatcher)
    }

    @Test
    fun `the command waits two seconds before the power action`() {
        assertEquals("sleep 2; svc power reboot", DevicePowerControllerImpl.commandOf(PowerAction.REBOOT))
        assertEquals("sleep 2; svc power shutdown", DevicePowerControllerImpl.commandOf(PowerAction.SHUTDOWN))
    }

    @Test
    fun `a command still running after the window is pending and keeps running`() =
        runTest {
            var finished = false
            coEvery { runner.run(any(), any()) } coAnswers {
                delay(60_000)
                finished = true
                ElevatedCommandResult(0, "", false)
            }
            val controller = DevicePowerControllerImpl(runner, supervisedScope(), 1_500L)

            val outcome = controller.request(PowerAction.REBOOT)

            assertEquals(PowerOutcome.Pending, outcome)
            advanceUntilIdle()
            assertEquals(true, finished)
            coVerify(exactly = 1) { runner.run("sleep 2; svc power reboot", PowerAction.REBOOT.justification) }
        }

    @Test
    fun `a refusal within the window is thrown`() =
        runTest {
            coEvery { runner.run(any(), any()) } throws McpToolException.PermissionDenied("Refused: elevation is off.")
            val controller = DevicePowerControllerImpl(runner, supervisedScope(), 1_500L)

            assertThrows<McpToolException.PermissionDenied> { controller.request(PowerAction.SHUTDOWN) }
        }

    @Test
    fun `a command that ended within the window is returned`() =
        runTest {
            val result = ElevatedCommandResult(1, "svc: failed", false)
            coEvery { runner.run(any(), any()) } returns result
            val controller = DevicePowerControllerImpl(runner, supervisedScope(), 1_500L)

            assertEquals(PowerOutcome.Ended(result), controller.request(PowerAction.REBOOT))
        }
}
