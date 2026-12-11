package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.privacy.PlaceholderSubstitutor
import com.danielealbano.androidremotecontrolmcp.privacy.PseudonymStore
import com.danielealbano.androidremotecontrolmcp.services.reminders.AgentNotification
import com.danielealbano.androidremotecontrolmcp.services.reminders.AgentNotificationPoster
import com.danielealbano.androidremotecontrolmcp.services.reminders.NotificationImportance
import com.danielealbano.androidremotecontrolmcp.services.reminders.PostedNotification
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Posted notification tools")
class PostedNotificationToolsTest {
    private val poster = mockk<AgentNotificationPoster>(relaxed = true)
    private val substitutor = PlaceholderSubstitutor(PseudonymStore())

    private fun textOf(result: CallToolResult) = (result.content.single() as TextContent).text

    @Nested
    @DisplayName("post_notification")
    inner class Post {
        private val handler = PostNotificationHandler(poster, substitutor)

        @Test
        fun `posts the notification and returns its id`() {
            every { poster.unavailableReason(any()) } returns null
            every { poster.post(any(), null) } returns 4
            val arguments =
                buildJsonObject {
                    put("title", "Meeting")
                    put("text", "In 5 minutes")
                    put("importance", "high")
                    put("open_uri", "https://example.com/agenda")
                }

            val result = handler.execute(arguments)

            val answer = Json.parseToJsonElement(textOf(result)).jsonObject
            assertEquals(4, answer["id"]!!.jsonPrimitive.int)
            val expected =
                AgentNotification("Meeting", "In 5 minutes", NotificationImportance.HIGH, "https://example.com/agenda")
            verify { poster.post(expected, null) }
        }

        @Test
        fun `an id replaces the notification with that id`() {
            every { poster.unavailableReason(any()) } returns null
            every { poster.post(any(), 7) } returns 7

            handler.execute(
                buildJsonObject {
                    put("title", "Updated")
                    put("id", 7)
                },
            )

            verify { poster.post(AgentNotification("Updated"), 7) }
        }

        @Test
        fun `a missing or blank title is refused`() {
            assertThrows<McpToolException.InvalidParams> { handler.execute(buildJsonObject {}) }
            assertThrows<McpToolException.InvalidParams> { handler.execute(buildJsonObject { put("title", "  ") }) }
        }

        @Test
        fun `an unknown importance is refused`() {
            val arguments =
                buildJsonObject {
                    put("title", "T")
                    put("importance", "loud")
                }

            val error = assertThrows<McpToolException.InvalidParams> { handler.execute(arguments) }
            assertTrue(error.message.orEmpty().contains("low, default, high"))
        }

        @Test
        fun `a uri without a scheme is refused`() {
            val arguments =
                buildJsonObject {
                    put("title", "T")
                    put("open_uri", "example.com")
                }

            assertThrows<McpToolException.InvalidParams> { handler.execute(arguments) }
        }

        @Test
        fun `a file uri is refused`() {
            val arguments =
                buildJsonObject {
                    put("title", "T")
                    put("open_uri", "file:///sdcard/a.pdf")
                }

            val error = assertThrows<McpToolException.InvalidParams> { handler.execute(arguments) }
            assertTrue(error.message.orEmpty().contains("file:"))
        }

        @Test
        fun `a non positive or too large id is refused`() {
            listOf(0L, 2_000_000L).forEach { id ->
                val arguments =
                    buildJsonObject {
                        put("title", "T")
                        put("id", id)
                    }
                assertThrows<McpToolException.InvalidParams> { handler.execute(arguments) }
            }
        }

        @Test
        fun `notifications that cannot show are a permission error naming the fix`() {
            every { poster.unavailableReason(NotificationImportance.DEFAULT) } returns "Notifications are off: grant"

            val error =
                assertThrows<McpToolException.PermissionDenied> {
                    handler.execute(buildJsonObject { put("title", "T") })
                }

            assertEquals("Notifications are off: grant", error.message)
            verify(exactly = 0) { poster.post(any(), any()) }
        }
    }

    @Nested
    @DisplayName("cancel_posted_notification")
    inner class Cancel {
        private val handler = CancelPostedNotificationHandler(poster)

        @Test
        fun `removes a notification that shows`() {
            every { poster.cancel(3) } returns true

            assertEquals("Notification 3 removed", textOf(handler.execute(buildJsonObject { put("id", 3) })))
        }

        @Test
        fun `a notification that does not show is an action failure`() {
            every { poster.cancel(3) } returns false

            assertThrows<McpToolException.ActionFailed> { handler.execute(buildJsonObject { put("id", 3) }) }
        }

        @Test
        fun `a missing id is refused`() {
            assertThrows<McpToolException.InvalidParams> { handler.execute(buildJsonObject {}) }
        }
    }

    @Nested
    @DisplayName("list_posted_notifications")
    inner class ListPosted {
        @Test
        fun `lists the notifications showing, behind the untrusted content warning`() {
            every { poster.list() } returns
                listOf(PostedNotification(2, "Title", "Text", NotificationImportance.LOW, 1_767_225_600_000L))

            val text = textOf(ListPostedNotificationsHandler(poster).execute())

            assertTrue(text.startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
            val listed = Json.parseToJsonElement(stripUntrustedWarning(text)).jsonObject["notifications"]!!.jsonArray
            assertEquals(1, listed.size)
            assertEquals("low", listed[0].jsonObject["importance"]!!.jsonPrimitive.content)
        }
    }
}
