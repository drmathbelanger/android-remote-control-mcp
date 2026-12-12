package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.privacy.PlaceholderSubstitutor
import com.danielealbano.androidremotecontrolmcp.privacy.PseudonymStore
import com.danielealbano.androidremotecontrolmcp.services.reminders.AgentNotification
import com.danielealbano.androidremotecontrolmcp.services.reminders.AgentNotificationPoster
import com.danielealbano.androidremotecontrolmcp.services.reminders.CreatedReminder
import com.danielealbano.androidremotecontrolmcp.services.reminders.Reminder
import com.danielealbano.androidremotecontrolmcp.services.reminders.ReminderManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Reminder tools")
class ReminderToolsTest {
    private val now = 1_767_225_600_000L // 2026-01-01T00:00:00Z
    private val reminders = mockk<ReminderManager>(relaxed = true)
    private val poster = mockk<AgentNotificationPoster>(relaxed = true)
    private val context = ReminderToolContext(reminders, poster, PlaceholderSubstitutor(PseudonymStore())) { now }

    private fun textOf(result: CallToolResult) = (result.content.single() as TextContent).text

    @Nested
    @DisplayName("create_reminder")
    inner class Create {
        private val handler = CreateReminderHandler(context)

        @Test
        fun `creates a reminder at the time given and says whether it is exact`() =
            runTest {
                every { poster.unavailableReason(any()) } returns null
                val notification = AgentNotification("Call back")
                coEvery { reminders.create(notification, now + 60_000) } returns
                    CreatedReminder(Reminder(9, notification, now + 60_000, now), exact = true)

                val arguments =
                    buildJsonObject {
                        put("title", "Call back")
                        put("in_seconds", 60)
                    }

                val answer = Json.parseToJsonElement(textOf(handler.execute(arguments))).jsonObject

                assertEquals(9L, answer["id"]!!.jsonPrimitive.long)
                assertTrue(answer["exact"]!!.jsonPrimitive.boolean)
                assertFalse(answer.containsKey("note"))
            }

        @Test
        fun `an inexact reminder carries a note on how to allow exact alarms`() =
            runTest {
                every { poster.unavailableReason(any()) } returns null
                coEvery { reminders.create(any(), any()) } answers {
                    CreatedReminder(Reminder(1, firstArg(), secondArg(), now), exact = false)
                }

                val text =
                    textOf(
                        handler.execute(
                            buildJsonObject {
                                put("title", "T")
                                put("at", "2026-01-01T08:00:00Z")
                            },
                        ),
                    )

                assertTrue(text.contains("SCHEDULE_EXACT_ALARM"))
            }

        @Test
        fun `a missing time is refused`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(buildJsonObject { put("title", "T") }) }
            }

        @Test
        fun `notifications that cannot show are a permission error`() =
            runTest {
                every { poster.unavailableReason(any()) } returns "off"

                assertThrows<McpToolException.PermissionDenied> {
                    handler.execute(
                        buildJsonObject {
                            put("title", "T")
                            put("in_seconds", 5)
                        },
                    )
                }
                coVerify(exactly = 0) { reminders.create(any(), any()) }
            }

        @Test
        fun `a full list of reminders is an action failure`() =
            runTest {
                every { poster.unavailableReason(any()) } returns null
                coEvery { reminders.create(any(), any()) } returns null

                assertThrows<McpToolException.ActionFailed> {
                    handler.execute(
                        buildJsonObject {
                            put("title", "T")
                            put("in_seconds", 5)
                        },
                    )
                }
            }
    }

    @Nested
    @DisplayName("list_reminders")
    inner class ListAll {
        @Test
        fun `lists the waiting reminders behind the untrusted content warning`() =
            runTest {
                coEvery { reminders.pending() } returns listOf(Reminder(3, AgentNotification("Pay rent"), now + 1, now))

                val text = textOf(ListRemindersHandler(reminders).execute())

                assertTrue(text.startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
                val listed = Json.parseToJsonElement(stripUntrustedWarning(text)).jsonObject["reminders"]!!.jsonArray
                val reminder = listed.single().jsonObject
                assertEquals("Pay rent", reminder["title"]!!.jsonPrimitive.content)
            }
    }

    @Nested
    @DisplayName("cancel_reminder")
    inner class Cancel {
        private val handler = CancelReminderHandler(reminders)

        @Test
        fun `cancels a waiting reminder`() =
            runTest {
                coEvery { reminders.cancel(3) } returns true

                assertEquals("Reminder 3 cancelled", textOf(handler.execute(buildJsonObject { put("id", 3) })))
            }

        @Test
        fun `a reminder that no longer waits is an action failure`() =
            runTest {
                coEvery { reminders.cancel(3) } returns false

                assertThrows<McpToolException.ActionFailed> { handler.execute(buildJsonObject { put("id", 3) }) }
            }

        @Test
        fun `a non positive id is refused`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(buildJsonObject { put("id", -1) }) }
            }
    }
}
