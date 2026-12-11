package com.danielealbano.androidremotecontrolmcp.services.reminders

import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import io.mockk.every
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

@DisplayName("ScheduledActionRunner")
class ScheduledActionRunnerTest {
    @TempDir
    lateinit var tempDir: File

    private var now = 1_767_225_600_000L
    private val clock = ReminderClock { now }
    private val repository by lazy { ScheduledActionRepositoryImpl({ File(tempDir, it) }, clock) }
    private val directory = ScheduledToolDirectory()
    private var serverRunning = true
    private var perms = ToolPermissionsConfig()
    private val calls = mutableListOf<CallToolRequest>()
    private val settings =
        mockk<SettingsRepository> {
            every { serverConfig } answers { flowOf(configWith(perms)) }
        }
    private val serverState =
        object : McpServerState {
            override suspend fun awaitRunning(timeoutMs: Long): Boolean = serverRunning
        }
    private val runner by lazy { ScheduledActionRunner(repository, directory, serverState, settings, clock) }

    private fun attach(handler: ScheduledToolHandler) {
        val recording: ScheduledToolHandler =
            { request ->
                calls += request
                handler(request)
            }
        directory.attach("android_") { name -> recording.takeIf { name == "tap" } }
    }

    private suspend fun scheduled(
        exact: Boolean = true,
        arguments: JsonObject = buildJsonObject { put("x", 1) },
    ): Long = requireNotNull(repository.add("tap", arguments, now, exact)).id

    private fun text(value: String) = CallToolResult(content = listOf(TextContent(text = value)))

    private suspend fun resultText(id: Long): String {
        val result = repository.get(id)?.result
        return result?.text.orEmpty()
    }

    private fun configWith(permissions: ToolPermissionsConfig): ServerConfig {
        val config = mockk<ServerConfig>()
        every { config.toolPermissionsConfig } returns permissions
        return config
    }

    @Test
    fun `a due action calls the tool's handler once and keeps its result`() =
        runTest {
            attach { text("Tap executed") }
            val id = scheduled()

            runner.runDue(id)
            runner.runDue(id)

            assertEquals(1, calls.size)
            assertEquals("android_tap", calls.single().name)
            assertEquals(buildJsonObject { put("x", 1) }, calls.single().arguments)
            val action = repository.get(id)!!
            assertEquals(ScheduledActionStatus.SUCCEEDED, action.status)
            assertEquals("Tap executed", action.result?.text)
        }

    @Test
    fun `an error result and a thrown tool error are failures with their message`() =
        runTest {
            attach { CallToolResult(content = listOf(TextContent(text = "bad")), isError = true) }
            val returned = scheduled()
            runner.runDue(returned)
            attach { throw McpToolException.PermissionDenied("Accessibility service not enabled") }
            val thrown = scheduled()
            runner.runDue(thrown)

            assertEquals(ScheduledActionStatus.FAILED, repository.get(returned)?.status)
            assertEquals("bad", repository.get(returned)?.result?.text)
            assertEquals(ScheduledActionStatus.FAILED, repository.get(thrown)?.status)
            assertEquals("Accessibility service not enabled", repository.get(thrown)?.result?.text)
        }

    @Test
    fun `a stopped server runs nothing and says so`() =
        runTest {
            attach { text("ok") }
            serverRunning = false
            val id = scheduled()

            runner.runDue(id)

            assertTrue(calls.isEmpty())
            assertEquals(ScheduledActionStatus.SKIPPED, repository.get(id)?.status)
            assertTrue(resultText(id).contains("not running"))
        }

    @Test
    fun `a tool turned off, the scheduling tool turned off or a parameter turned off run nothing`() =
        runTest {
            attach { text("ok") }
            listOf(
                ToolPermissionsConfig(disabledTools = setOf("tap")),
                ToolPermissionsConfig(disabledTools = setOf(SCHEDULE_ACTION_TOOL_NAME)),
                ToolPermissionsConfig(disabledParams = mapOf("tap" to setOf("x"))),
            ).forEach { config ->
                perms = config
                val id = scheduled()

                runner.runDue(id)

                assertEquals(ScheduledActionStatus.SKIPPED, repository.get(id)?.status)
                assertTrue(resultText(id).contains("turned off"))
            }
            assertTrue(calls.isEmpty())
        }

    @Test
    fun `a tool the running server lacks runs nothing`() =
        runTest {
            directory.attach("android_") { null }
            val id = scheduled()

            runner.runDue(id)

            assertEquals(ScheduledActionStatus.SKIPPED, repository.get(id)?.status)
        }

    @Test
    fun `a stale action is skipped, with more room for an inexact alarm`() =
        runTest {
            attach { text("ok") }
            val exact = scheduled(exact = true)
            val inexact = scheduled(exact = false)
            now += EXACT_LATENESS_LIMIT_MS + 1

            runner.runDue(exact)
            runner.runDue(inexact)

            assertEquals(ScheduledActionStatus.SKIPPED, repository.get(exact)?.status)
            assertEquals(ScheduledActionStatus.SUCCEEDED, repository.get(inexact)?.status)
        }

    @Test
    fun `a long result is cut and marked so`() =
        runTest {
            attach { text("a".repeat(MAX_RESULT_CHARS + 10)) }
            val id = scheduled()

            runner.runDue(id)

            val result = repository.get(id)?.result!!
            assertEquals(MAX_RESULT_CHARS, result.text.length)
            assertTrue(result.truncated)
        }

    @Test
    fun `a tool that does not end in time fails`() =
        runTest {
            attach { awaitCancellation() }
            val id = scheduled()

            runner.runDue(id)

            assertEquals(ScheduledActionStatus.FAILED, repository.get(id)?.status)
        }

    @Test
    fun `a run stopped by Android ends interrupted, never pending`() =
        runTest {
            val started = CompletableDeferred<Unit>()
            attach {
                started.complete(Unit)
                awaitCancellation()
            }
            val id = scheduled()

            val run = launch { runner.runDue(id) }
            started.await()
            run.cancel()
            run.join()

            assertEquals(ScheduledActionStatus.INTERRUPTED, repository.get(id)?.status)
        }

    @Test
    fun `a run request before the action's time does nothing and leaves it pending`() =
        runTest {
            attach { text("ok") }
            val id = requireNotNull(repository.add("tap", buildJsonObject {}, now + 10 * 60 * 1000L, true)).id

            runner.runDue(id)

            assertTrue(calls.isEmpty())
            assertEquals(ScheduledActionStatus.PENDING, repository.get(id)?.status)
        }

    @Test
    fun `a run stopped before its tool starts is skipped, never pending`() =
        runTest {
            attach { text("ok") }
            val waiting = CompletableDeferred<Unit>()
            val blockingState =
                object : McpServerState {
                    override suspend fun awaitRunning(timeoutMs: Long): Boolean {
                        waiting.complete(Unit)
                        awaitCancellation()
                    }
                }
            val blockingRunner = ScheduledActionRunner(repository, directory, blockingState, settings, clock)
            val id = scheduled()

            val run = launch { blockingRunner.runDue(id) }
            waiting.await()
            run.cancel()
            run.join()

            assertTrue(calls.isEmpty())
            assertEquals(ScheduledActionStatus.SKIPPED, repository.get(id)?.status)
        }

    @Test
    fun `a cancelled action does not run`() =
        runTest {
            attach { text("ok") }
            val id = scheduled()
            repository.cancel(id)

            runner.runDue(id)

            assertTrue(calls.isEmpty())
            assertEquals(ScheduledActionStatus.CANCELLED, repository.get(id)?.status)
        }
}
