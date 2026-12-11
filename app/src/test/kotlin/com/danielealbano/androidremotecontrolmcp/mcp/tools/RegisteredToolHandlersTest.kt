package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ServerLogEntry
import com.danielealbano.androidremotecontrolmcp.mcp.InFlightToolCalls
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledToolDirectory
import com.danielealbano.androidremotecontrolmcp.testutil.RecordingServerLogRepository
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** The registered handlers a scheduled action calls by name: the same tool, logged like a client's call. */
@DisplayName("Registered tool handlers")
class RegisteredToolHandlersTest {
    private val sdk =
        Server(
            Implementation(name = "test", version = "1"),
            ServerOptions(capabilities = ServerCapabilities(tools = ServerCapabilities.Tools(listChanged = false))),
        )
    private val serverLog = RecordingServerLogRepository()
    private val registrar =
        LoggedToolRegistrar(sdk, serverLog, ToolCallIndicator.NONE, InFlightToolCalls(), ToolUsageRecorder.NONE) {
            null
        }
    private val request = CallToolRequest(CallToolRequestParams("android_tap"))
    private val ok = CallToolResult(content = listOf(TextContent(text = "ok")))

    private fun loggedMarkers() = serverLog.ofType(ServerLogEntry.Type.TOOL_CALL).map { it.message }

    @Test
    fun `a registered tool is found by its un-prefixed name and its calls are logged`() =
        runTest {
            registrar.addTool("tap", "android_tap", "taps", ToolSchema()) { ok }

            val handler = registrar.registeredHandler("tap")!!

            assertEquals(ok, handler(request))
            assertEquals(listOf("tap"), serverLog.ofType(ServerLogEntry.Type.TOOL_CALL).map { it.toolName })
        }

    @Test
    fun `a failing call through the registered handler is logged as failed and throws as the tool did`() =
        runTest {
            registrar.addTool("tap", "android_tap", "taps", ToolSchema()) { error("boom") }

            assertThrows<IllegalStateException> { registrar.registeredHandler("tap")!!(request) }

            assertEquals(listOf("failed"), loggedMarkers())
        }

    @Test
    fun `a tool that was not registered has no handler`() {
        assertNull(registrar.registeredHandler("tap"))
    }

    @Test
    fun `the directory reaches the attached server's tools and handles the prefix`() =
        runTest {
            registrar.addTool("tap", "android_tap", "taps", ToolSchema()) { ok }
            val directory = ScheduledToolDirectory()

            assertNull(directory.handlerOf("tap"))
            directory.attach("android_", registrar::registeredHandler)

            assertEquals(ok, directory.handlerOf("tap")!!(request))
            assertNull(directory.handlerOf("swipe"))
            assertEquals("tap", directory.unprefixed("android_tap"))
            assertEquals("tap", directory.unprefixed("tap"))
            assertEquals("android_tap", directory.prefixed("tap"))
        }
}
