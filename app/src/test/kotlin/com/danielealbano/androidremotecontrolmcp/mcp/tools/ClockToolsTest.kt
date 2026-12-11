package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.reminders.AlarmDay
import com.danielealbano.androidremotecontrolmcp.services.reminders.AlarmSelector
import com.danielealbano.androidremotecontrolmcp.services.reminders.ClockAlarmRequest
import com.danielealbano.androidremotecontrolmcp.services.reminders.ClockApp
import com.danielealbano.androidremotecontrolmcp.services.reminders.ClockTimerRequest
import com.danielealbano.androidremotecontrolmcp.services.reminders.NextAlarm
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Clock tools")
class ClockToolsTest {
    private val clockApp = mockk<ClockApp>()
    private val failure = Result.failure<Unit>(IllegalStateException("No clock app on this phone handles it"))

    private fun textOf(result: CallToolResult) = (result.content.single() as TextContent).text

    @Nested
    @DisplayName("set_alarm")
    inner class SetAlarm {
        private val handler = SetAlarmHandler(clockApp)

        @Test
        fun `asks the clock app for the alarm with its days`() {
            every { clockApp.setAlarm(any()) } returns Result.success(Unit)
            val arguments =
                buildJsonObject {
                    put("hour", 7)
                    put("minutes", 5)
                    put("label", "Gym")
                    putJsonArray("days") {
                        add("monday")
                        add("friday")
                    }
                    put("vibrate", false)
                }

            val text = textOf(handler.execute(arguments))

            assertTrue(text.contains("07:05"))
            verify {
                clockApp.setAlarm(
                    ClockAlarmRequest(7, 5, "Gym", listOf(AlarmDay.MONDAY, AlarmDay.FRIDAY), vibrate = false),
                )
            }
        }

        @Test
        fun `an hour or minutes out of range is refused`() {
            listOf(24 to 0, 0 to 60, -1 to 0).forEach { (hour, minutes) ->
                val arguments =
                    buildJsonObject {
                        put("hour", hour)
                        put("minutes", minutes)
                    }
                assertThrows<McpToolException.InvalidParams> { handler.execute(arguments) }
            }
        }

        @Test
        fun `an unknown day is refused`() {
            val arguments =
                buildJsonObject {
                    put("hour", 7)
                    put("minutes", 0)
                    putJsonArray("days") { add("funday") }
                }

            assertThrows<McpToolException.InvalidParams> { handler.execute(arguments) }
        }

        @Test
        fun `a clock app that cannot be started is an action failure`() {
            every { clockApp.setAlarm(any()) } returns failure
            val arguments =
                buildJsonObject {
                    put("hour", 7)
                    put("minutes", 0)
                }

            val error = assertThrows<McpToolException.ActionFailed> { handler.execute(arguments) }
            assertEquals("No clock app on this phone handles it", error.message)
        }
    }

    @Nested
    @DisplayName("set_timer")
    inner class SetTimer {
        private val handler = SetTimerHandler(clockApp)

        @Test
        fun `asks the clock app for the timer`() {
            every { clockApp.setTimer(any()) } returns Result.success(Unit)

            handler.execute(buildJsonObject { put("seconds", 300) })

            verify { clockApp.setTimer(ClockTimerRequest(300)) }
        }

        @Test
        fun `a length out of range is refused`() {
            listOf(0, 86_401).forEach { seconds ->
                val arguments = buildJsonObject { put("seconds", seconds) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(arguments) }
            }
        }

        @Test
        fun `a clock app that cannot be started is an action failure`() {
            every { clockApp.setTimer(any()) } returns failure

            assertThrows<McpToolException.ActionFailed> { handler.execute(buildJsonObject { put("seconds", 5) }) }
        }
    }

    @Nested
    @DisplayName("show_alarms")
    inner class ShowAlarms {
        @Test
        fun `opens the alarm list`() {
            every { clockApp.showAlarms() } returns Result.success(Unit)

            assertTrue(textOf(ShowAlarmsHandler(clockApp).execute()).contains("alarm list"))
        }

        @Test
        fun `a clock app that cannot be started is an action failure`() {
            every { clockApp.showAlarms() } returns failure

            assertThrows<McpToolException.ActionFailed> { ShowAlarmsHandler(clockApp).execute() }
        }
    }

    @Nested
    @DisplayName("dismiss_alarm")
    inner class DismissAlarm {
        private val handler = DismissAlarmHandler(clockApp)

        @Test
        fun `dismisses the next alarm by default`() {
            every { clockApp.dismissAlarm(any()) } returns Result.success(Unit)

            handler.execute(null)

            verify { clockApp.dismissAlarm(AlarmSelector.Next) }
        }

        @Test
        fun `dismisses by time, by label or all`() {
            every { clockApp.dismissAlarm(any()) } returns Result.success(Unit)

            handler.execute(
                buildJsonObject {
                    put("mode", "time")
                    put("hour", 6)
                    put("minutes", 30)
                },
            )
            handler.execute(
                buildJsonObject {
                    put("mode", "label")
                    put("label", "Gym")
                },
            )
            handler.execute(buildJsonObject { put("mode", "all") })

            verify { clockApp.dismissAlarm(AlarmSelector.AtTime(6, 30)) }
            verify { clockApp.dismissAlarm(AlarmSelector.WithLabel("Gym")) }
            verify { clockApp.dismissAlarm(AlarmSelector.All) }
        }

        @Test
        fun `an unknown mode, a missing label and stray fields are refused`() {
            assertThrows<McpToolException.InvalidParams> { handler.execute(buildJsonObject { put("mode", "first") }) }
            assertThrows<McpToolException.InvalidParams> { handler.execute(buildJsonObject { put("mode", "label") }) }
            assertThrows<McpToolException.InvalidParams> {
                handler.execute(
                    buildJsonObject {
                        put("mode", "next")
                        put("hour", 6)
                    },
                )
            }
            assertThrows<McpToolException.InvalidParams> { handler.execute(buildJsonObject { put("mode", "time") }) }
        }

        @Test
        fun `a clock app that cannot be started is an action failure`() {
            every { clockApp.dismissAlarm(any()) } returns failure

            assertThrows<McpToolException.ActionFailed> { handler.execute(null) }
        }
    }

    @Nested
    @DisplayName("snooze_alarm")
    inner class SnoozeAlarm {
        private val handler = SnoozeAlarmHandler(clockApp)

        @Test
        fun `snoozes for the minutes given, or the clock app's own length`() {
            every { clockApp.snoozeAlarm(any()) } returns Result.success(Unit)

            handler.execute(buildJsonObject { put("minutes", 10) })
            handler.execute(null)

            verify { clockApp.snoozeAlarm(10) }
            verify { clockApp.snoozeAlarm(null) }
        }

        @Test
        fun `minutes out of range are refused`() {
            assertThrows<McpToolException.InvalidParams> { handler.execute(buildJsonObject { put("minutes", 61) }) }
        }

        @Test
        fun `a clock app that cannot be started is an action failure`() {
            every { clockApp.snoozeAlarm(any()) } returns failure

            assertThrows<McpToolException.ActionFailed> { handler.execute(null) }
        }
    }

    @Nested
    @DisplayName("get_next_alarm")
    inner class GetNextAlarm {
        private val now = 1_767_225_600_000L

        @Test
        fun `returns the next alarm and the app that set it`() {
            every { clockApp.nextAlarm() } returns NextAlarm(now + 3_600_000, "com.example.clock")

            val text = textOf(GetNextAlarmHandler(clockApp) { now }.execute())

            assertTrue(text.startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
            val next = Json.parseToJsonElement(stripUntrustedWarning(text)).jsonObject["next_alarm"]!!.jsonObject
            assertEquals(3600L, next["in_seconds"]!!.jsonPrimitive.long)
            assertEquals("com.example.clock", next["set_by_package"]!!.jsonPrimitive.content)
        }

        @Test
        fun `returns null when no alarm is set`() {
            every { clockApp.nextAlarm() } returns null

            val text = textOf(GetNextAlarmHandler(clockApp) { now }.execute())

            assertEquals(JsonNull, Json.parseToJsonElement(stripUntrustedWarning(text)).jsonObject["next_alarm"])
        }
    }
}
