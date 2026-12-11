package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.mcp.ScheduledActionToolDeps
import com.danielealbano.androidremotecontrolmcp.services.reminders.RemindersRearmer
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledAction
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledActionManager
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledActionResult
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledActionStatus
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledToolDirectory
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledToolHandler
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Scheduled action tools")
class ScheduledActionToolsTest {
    private val now = 1_767_225_600_000L // 2026-01-01T00:00:00Z
    private val actions = mockk<ScheduledActionManager>(relaxed = true)
    private val handler: ScheduledToolHandler = { CallToolResult(content = listOf(TextContent(text = "ok"))) }
    private val registered = setOf("tap", "schedule_action", "shell_exec", "list_scheduled_actions")
    private val directory =
        ScheduledToolDirectory().also { it.attach("android_") { name -> handler.takeIf { name in registered } } }
    private val deps = ScheduledActionToolDeps(actions, directory, mockk<RemindersRearmer>(relaxed = true))

    private fun textOf(result: CallToolResult) = (result.content.single() as TextContent).text

    private fun action(
        status: ScheduledActionStatus = ScheduledActionStatus.PENDING,
        exact: Boolean = true,
    ): ScheduledAction =
        ScheduledAction(
            id = 5,
            toolName = "tap",
            arguments = buildJsonObject { put("x", 1) },
            runAtMs = now + 60_000,
            createdAtMs = now,
            exact = exact,
            status = status,
        )

    @Nested
    @DisplayName("schedule_action")
    inner class Schedule {
        private val scheduleHandler = ScheduleActionHandler(deps) { now }

        private fun arguments(
            tool: String,
            toolArguments: JsonObject = buildJsonObject { put("x", 1) },
        ): JsonObject =
            buildJsonObject {
                put("tool", tool)
                put("arguments", toolArguments)
                put("in_seconds", 60)
            }

        @Test
        fun `schedules a call of a registered tool, its prefix removed`() =
            runTest {
                coEvery { actions.schedule("tap", any(), now + 60_000) } returns action()

                val text = textOf(scheduleHandler.execute(arguments("android_tap")))
                val answer = Json.parseToJsonElement(text).jsonObject

                assertEquals("tap", answer["tool"]!!.jsonPrimitive.content)
                assertTrue(answer["exact"]!!.jsonPrimitive.boolean)
                assertFalse(answer.containsKey("note"))
                coVerify { actions.schedule("tap", buildJsonObject { put("x", 1) }, now + 60_000) }
            }

        @Test
        fun `an inexact action carries the note on exact alarms`() =
            runTest {
                coEvery { actions.schedule(any(), any(), any()) } returns action(exact = false)

                assertTrue(textOf(scheduleHandler.execute(arguments("tap"))).contains("SCHEDULE_EXACT_ALARM"))
            }

        @Test
        fun `the scheduling tools themselves are refused`() =
            runTest {
                listOf("schedule_action", "android_list_scheduled_actions").forEach { tool ->
                    val error =
                        assertThrows<McpToolException.InvalidParams> { scheduleHandler.execute(arguments(tool)) }
                    assertTrue(error.message.orEmpty().contains("cannot be scheduled"))
                }
                coVerify(exactly = 0) { actions.schedule(any(), any(), any()) }
            }

        @Test
        fun `a tool the server does not have is refused`() =
            runTest {
                val error = assertThrows<McpToolException.InvalidParams> { scheduleHandler.execute(arguments("fly")) }

                assertTrue(error.message.orEmpty().contains("no tool 'fly'"))
            }

        @Test
        fun `an elevated shell command is refused, a plain one is accepted`() =
            runTest {
                coEvery { actions.schedule(any(), any(), any()) } returns action()
                val elevated =
                    buildJsonObject {
                        put("command", "id")
                        put("elevated", true)
                    }

                assertThrows<McpToolException.PermissionDenied> {
                    scheduleHandler.execute(arguments("shell_exec", elevated))
                }
                scheduleHandler.execute(arguments("shell_exec", buildJsonObject { put("command", "id") }))

                coVerify(exactly = 1) { actions.schedule("shell_exec", any(), any()) }
            }

        @Test
        fun `arguments that are not an object or are too large are refused`() =
            runTest {
                val notObject =
                    buildJsonObject {
                        put("tool", "tap")
                        put("arguments", "x=1")
                        put("in_seconds", 60)
                    }
                val large = buildJsonObject { put("text", "a".repeat(20_000)) }

                assertThrows<McpToolException.InvalidParams> { scheduleHandler.execute(notObject) }
                assertThrows<McpToolException.InvalidParams> { scheduleHandler.execute(arguments("tap", large)) }
            }

        @Test
        fun `a time beyond 31 days is refused`() =
            runTest {
                val arguments =
                    buildJsonObject {
                        put("tool", "tap")
                        put("in_seconds", 32L * 24 * 60 * 60)
                    }

                assertThrows<McpToolException.InvalidParams> { scheduleHandler.execute(arguments) }
            }

        @Test
        fun `a full list of actions is an action failure`() =
            runTest {
                coEvery { actions.schedule(any(), any(), any()) } returns null

                assertThrows<McpToolException.ActionFailed> { scheduleHandler.execute(arguments("tap")) }
            }

        @Test
        fun `a missing tool is refused`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    scheduleHandler.execute(buildJsonObject { put("in_seconds", 60) })
                }
            }
    }

    @Nested
    @DisplayName("list_scheduled_actions")
    inner class ListAll {
        @Test
        fun `lists the actions, filtered by status`() =
            runTest {
                coEvery { actions.all() } returns
                    listOf(action(), action(ScheduledActionStatus.SUCCEEDED).copy(id = 6, finishedAtMs = now))
                val listHandler = ListScheduledActionsHandler(actions)

                val all = Json.parseToJsonElement(textOf(listHandler.execute(null))).jsonObject["actions"]!!.jsonArray
                val doneText = textOf(listHandler.execute(buildJsonObject { put("status", "succeeded") }))
                val done = Json.parseToJsonElement(doneText).jsonObject["actions"]!!.jsonArray

                assertEquals(2, all.size)
                assertEquals(1, done.size)
                val succeeded = done.single().jsonObject
                assertEquals("succeeded", succeeded["status"]!!.jsonPrimitive.content)
            }

        @Test
        fun `an unknown status is refused`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    ListScheduledActionsHandler(actions).execute(buildJsonObject { put("status", "done") })
                }
            }
    }

    @Nested
    @DisplayName("cancel_scheduled_action")
    inner class Cancel {
        private val cancelHandler = CancelScheduledActionHandler(actions)

        @Test
        fun `cancels a pending action`() =
            runTest {
                coEvery { actions.cancel(5) } returns action(ScheduledActionStatus.CANCELLED)

                val text = textOf(cancelHandler.execute(buildJsonObject { put("id", 5) }))
                assertEquals("Scheduled action 5 cancelled", text)
            }

        @Test
        fun `an action that already ran cannot be cancelled`() =
            runTest {
                coEvery { actions.cancel(5) } returns action(ScheduledActionStatus.SUCCEEDED)

                val arguments = buildJsonObject { put("id", 5) }
                val error = assertThrows<McpToolException.ActionFailed> { cancelHandler.execute(arguments) }
                assertTrue(error.message.orEmpty().contains("succeeded"))
            }

        @Test
        fun `an unknown action is an action failure`() =
            runTest {
                coEvery { actions.cancel(5) } returns null

                assertThrows<McpToolException.ActionFailed> { cancelHandler.execute(buildJsonObject { put("id", 5) }) }
            }
    }

    @Nested
    @DisplayName("get_scheduled_action_result")
    inner class GetResult {
        private val getHandler = GetScheduledActionResultHandler(actions)

        @Test
        fun `returns the action with its result behind the untrusted content warning`() =
            runTest {
                val finished =
                    action(ScheduledActionStatus.FAILED).copy(
                        finishedAtMs = now + 61_000,
                        result = ScheduledActionResult(isError = true, text = "Tap failed"),
                    )
                coEvery { actions.get(5) } returns finished

                val text = textOf(getHandler.execute(buildJsonObject { put("id", 5) }))

                assertTrue(text.startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
                val details = Json.parseToJsonElement(stripUntrustedWarning(text)).jsonObject
                assertEquals("Tap failed", details["result"]!!.jsonPrimitive.content)
                assertEquals("failed", details["status"]!!.jsonPrimitive.content)
                assertEquals(buildJsonObject { put("x", 1) }, details["arguments"])
            }

        @Test
        fun `an unknown action is an action failure`() =
            runTest {
                coEvery { actions.get(5) } returns null

                assertThrows<McpToolException.ActionFailed> { getHandler.execute(buildJsonObject { put("id", 5) }) }
            }
    }
}
