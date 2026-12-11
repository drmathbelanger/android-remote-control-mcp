package com.danielealbano.androidremotecontrolmcp.services.shell

import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.model.ServerLogEntry
import com.danielealbano.androidremotecontrolmcp.data.model.ShellConfig
import com.danielealbano.androidremotecontrolmcp.data.model.ShellLimit
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.shell.approval.ElevationApprovalCoordinator
import com.danielealbano.androidremotecontrolmcp.services.shell.approval.ElevationApprovalNotifier
import com.danielealbano.androidremotecontrolmcp.services.shell.approval.ElevationVerdict
import com.danielealbano.androidremotecontrolmcp.testutil.RecordingServerLogRepository
import io.mockk.CapturingSlot
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

private const val COMMAND = "svc wifi enable"
private const val JUSTIFICATION = "Turn Wi-Fi on"
private const val BUDGET_MS = 90_000L
private const val PER_CALL_BYTES = 65_536
private const val APPROVAL_TIMEOUT_MS = 60_000L
private const val KILL_SETTLE_MS = 2_000L

@DisplayName("ElevatedCommandRunnerImpl")
class ElevatedCommandRunnerTest {
    private val approvals = mockk<ElevationApprovalCoordinator>()
    private val notifier = mockk<ElevationApprovalNotifier> { every { canNotify() } returns true }
    private val log = RecordingServerLogRepository()
    private val authorizer = ShellCommandAuthorizerImpl(approvals, notifier, log)
    private val processManager = mockk<ShellProcessManager>()
    private var config = ShellConfig(elevationEnabled = true)
    private val settingsRepository =
        mockk<SettingsRepository> { coEvery { getServerConfig() } answers { ServerConfig(shellConfig = config) } }

    private fun TestScope.runner(): ElevatedCommandRunner =
        ElevatedCommandRunnerImpl(authorizer, processManager, settingsRepository, testScheduler.timeSource)

    private fun page(
        state: ShellProcessState = ShellProcessState.EXITED,
        exitCode: Int? = 0,
        chunk: ShellOutputChunk = ShellOutputChunk("ok\n", 0, 3, 0, 3),
        failure: String? = null,
    ): ShellProcessPage =
        ShellProcessPage(
            ShellProcessSnapshot(
                id = 7,
                command = COMMAND,
                backend = ShellBackendKind.SHIZUKU,
                elevated = true,
                uid = 2000,
                state = state,
                exitCode = exitCode,
                failure = failure,
                startedAtMs = 1,
                endedAtMs = 2,
                totalBytes = chunk.totalBytes,
            ),
            chunk,
        )

    private fun startReturns(page: ShellProcessPage): CapturingSlot<ShellLaunch> {
        val launch = slot<ShellLaunch>()
        coEvery { processManager.startAndAwait(capture(launch), any(), any(), any()) } returns page
        return launch
    }

    private suspend fun ElevatedCommandRunner.failure(
        command: String = COMMAND,
        justification: String = JUSTIFICATION,
    ): Throwable? = runCatching { this.run(command, justification) }.exceptionOrNull()

    private fun assertNothingStarted() {
        coVerify(exactly = 0) { processManager.startAndAwait(any(), any(), any(), any()) }
    }

    private fun shellLog(): List<String> = log.ofType(ServerLogEntry.Type.SHELL).map { it.message }

    @Test
    fun `elevation disabled in the settings is refused, logged, and starts nothing`() =
        runTest {
            config = ShellConfig()

            val error = assertInstanceOf(McpToolException.PermissionDenied::class.java, runner().failure())

            assertTrue(error.message.orEmpty().contains("disabled"), error.message)
            assertTrue(shellLog().single().contains("command: $COMMAND"), shellLog().toString())
            assertNothingStarted()
        }

    @Test
    fun `blocklisted command is refused even when elevation is auto-allowed`() =
        runTest {
            config = config.copy(autoAllowElevation = true, blocklist = listOf("*wifi*"))

            val error = assertInstanceOf(McpToolException.PermissionDenied::class.java, runner().failure())

            assertTrue(error.message.orEmpty().contains("'*wifi*'"), error.message)
            assertNothingStarted()
        }

    @Test
    fun `auto-allowed command runs elevated from the root directory within the budget`() =
        runTest {
            config = config.copy(autoAllowElevation = true)
            val launch = startReturns(page())

            val result = runner().run(COMMAND, "  $JUSTIFICATION  ")

            assertEquals(ElevatedCommandResult(exitCode = 0, output = "ok\n", truncated = false), result)
            assertEquals(COMMAND, launch.captured.command)
            assertEquals("/", launch.captured.workdir)
            assertTrue(launch.captured.envs.isEmpty())
            assertEquals(ShellElevation(JUSTIFICATION, ElevationGrant.AUTO_ALLOWED), launch.captured.elevation)
            assertEquals(config.backgroundTimeoutDefaultMinutes, launch.captured.timeoutMinutes)
            coVerify(exactly = 1) { processManager.startAndAwait(any(), config, BUDGET_MS, PER_CALL_BYTES) }
            coVerify(exactly = 0) { approvals.request(any(), any(), any()) }
        }

    @Test
    fun `allowlisted command runs without asking the user`() =
        runTest {
            config = config.copy(allowlist = listOf("svc wifi *"))
            val launch = startReturns(page())

            runner().run(COMMAND, JUSTIFICATION)

            assertEquals(ElevationGrant.ALLOWLISTED, launch.captured.elevation?.grant)
            coVerify(exactly = 0) { approvals.request(any(), any(), any()) }
        }

    @Test
    fun `approved command runs with the user's grant`() =
        runTest {
            coEvery { approvals.request(COMMAND, JUSTIFICATION, APPROVAL_TIMEOUT_MS) } returns ElevationVerdict.APPROVED
            val launch = startReturns(page())

            runner().run(COMMAND, JUSTIFICATION)

            assertEquals(ElevationGrant.APPROVED, launch.captured.elevation?.grant)
        }

    @Test
    fun `denied command is refused and starts nothing`() =
        runTest {
            coEvery { approvals.request(any(), any(), any()) } returns ElevationVerdict.DENIED

            val error = assertInstanceOf(McpToolException.PermissionDenied::class.java, runner().failure())

            assertTrue(error.message.orEmpty().contains("denied"), error.message)
            assertNothingStarted()
        }

    @Test
    fun `unanswered approval is refused and starts nothing`() =
        runTest {
            coEvery { approvals.request(any(), any(), any()) } returns ElevationVerdict.TIMED_OUT

            val error = assertInstanceOf(McpToolException.PermissionDenied::class.java, runner().failure())

            assertTrue(error.message.orEmpty().contains("did not answer"), error.message)
            assertNothingStarted()
        }

    @Test
    fun `approval time is taken from the wait budget`() =
        runTest {
            coEvery { approvals.request(any(), any(), any()) } coAnswers {
                delay(5_000)
                ElevationVerdict.APPROVED
            }
            startReturns(page())

            runner().run(COMMAND, JUSTIFICATION)

            coVerify(exactly = 1) { processManager.startAndAwait(any(), any(), BUDGET_MS - 5_000, PER_CALL_BYTES) }
        }

    @Test
    fun `approval that uses the whole budget starts nothing`() =
        runTest {
            config = config.copy(limits = mapOf(ShellLimit.FOREGROUND_WAIT_SECONDS to 10))
            coEvery { approvals.request(any(), any(), 10_000) } coAnswers {
                delay(10_000)
                ElevationVerdict.APPROVED
            }

            val error = assertInstanceOf(McpToolException.Timeout::class.java, runner().failure())

            assertTrue(error.message.orEmpty().contains("10-second"), error.message)
            assertNothingStarted()
        }

    @Test
    fun `command still running at the end of the budget is killed`() =
        runTest {
            config = config.copy(autoAllowElevation = true)
            startReturns(page(state = ShellProcessState.RUNNING, exitCode = null))
            coEvery { processManager.killAndAwait(7, KILL_SETTLE_MS) } returns page(ShellProcessState.KILLED).snapshot

            val error = assertInstanceOf(McpToolException.Timeout::class.java, runner().failure())

            assertTrue(error.message.orEmpty().contains("90-second"), error.message)
            coVerify(exactly = 1) { processManager.killAndAwait(7, KILL_SETTLE_MS) }
        }

    @Test
    fun `command that leaves the process table before it is stopped is still a timeout`() =
        runTest {
            config = config.copy(autoAllowElevation = true)
            startReturns(page(state = ShellProcessState.RUNNING, exitCode = null))
            coEvery { processManager.killAndAwait(7, KILL_SETTLE_MS) } throws McpToolException.InvalidParams("gone")

            assertInstanceOf(McpToolException.Timeout::class.java, runner().failure())
        }

    @Test
    fun `command stopped by its own timeout is reported as a timeout`() =
        runTest {
            config = config.copy(autoAllowElevation = true)
            startReturns(page(state = ShellProcessState.TIMED_OUT, exitCode = null))

            assertInstanceOf(McpToolException.Timeout::class.java, runner().failure())
            coVerify(exactly = 0) { processManager.killAndAwait(any(), any()) }
        }

    @Test
    fun `non-zero exit code is returned, not thrown`() =
        runTest {
            config = config.copy(autoAllowElevation = true)
            startReturns(page(exitCode = 3, chunk = ShellOutputChunk("boom\n", 0, 5, 0, 5)))

            assertEquals(ElevatedCommandResult(3, "boom\n", truncated = false), runner().run(COMMAND, JUSTIFICATION))
        }

    @Test
    fun `output beyond the per-call limit is marked truncated`() =
        runTest {
            config = config.copy(autoAllowElevation = true)
            startReturns(page(chunk = ShellOutputChunk("x".repeat(10), 0, 10, 0, 100_000)))

            val result = runner().run(COMMAND, JUSTIFICATION)

            assertTrue(result.truncated)
            assertEquals("x".repeat(10), result.output)
        }

    @Test
    fun `process that ended without an exit code fails with its reason`() =
        runTest {
            config = config.copy(autoAllowElevation = true)
            startReturns(page(state = ShellProcessState.FAILED, exitCode = null, failure = "the pipe broke"))

            val error = assertInstanceOf(McpToolException.ActionFailed::class.java, runner().failure())

            assertTrue(error.message.orEmpty().contains("the pipe broke"), error.message)
        }

    @Test
    fun `missing elevated backend is reported as the process manager reports it`() =
        runTest {
            config = config.copy(autoAllowElevation = true)
            val message = "Elevated commands cannot run: Shizuku is not running, and su was not found."
            val noBackend = McpToolException.PermissionDenied(message)
            coEvery { processManager.startAndAwait(any(), any(), any(), any()) } throws noBackend

            val error = assertInstanceOf(McpToolException.PermissionDenied::class.java, runner().failure())

            assertTrue(error.message.orEmpty().contains("su was not found"), error.message)
        }

    @Test
    fun `command that cannot start fails`() =
        runTest {
            config = config.copy(autoAllowElevation = true)
            val notStarted = McpToolException.ActionFailed("The command could not start through shizuku: binder died")
            coEvery { processManager.startAndAwait(any(), any(), any(), any()) } throws notStarted

            assertInstanceOf(McpToolException.ActionFailed::class.java, runner().failure())
        }

    @Test
    fun `invalid command or justification is rejected before any authorization`() =
        runTest {
            config = config.copy(autoAllowElevation = true)
            val invalid =
                listOf(
                    "   " to JUSTIFICATION,
                    "id\u0000" to JUSTIFICATION,
                    "x".repeat(100_001) to JUSTIFICATION,
                    COMMAND to "   ",
                    COMMAND to "j".repeat(1_001),
                )

            invalid.forEach { (command, justification) ->
                assertInstanceOf(McpToolException.InvalidParams::class.java, runner().failure(command, justification))
            }
            assertNothingStarted()
            assertTrue(shellLog().isEmpty())
        }
}
