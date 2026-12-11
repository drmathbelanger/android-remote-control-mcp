package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDateTime
import java.time.ZoneId

@DisplayName("ReminderTimeParams")
class ReminderTimeParamsTest {
    private val now = 1_767_225_600_000L // 2026-01-01T00:00:00Z
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun `at with an offset is read as that instant`() {
        val arguments = buildJsonObject { put("at", "2026-01-02T00:00:00Z") }

        assertEquals(now + day, ReminderTimeParams.triggerAtMs(arguments, now, 2 * day))
    }

    @Test
    fun `at without an offset is a wall-clock time in the phone's zone`() {
        val arguments = buildJsonObject { put("at", "2026-01-01T12:30:00") }
        val expected =
            LocalDateTime
                .parse("2026-01-01T12:30:00")
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()

        assertEquals(expected, ReminderTimeParams.triggerAtMs(arguments, expected - 1000, day))
    }

    @Test
    fun `in_seconds is a delay from now`() {
        val arguments = buildJsonObject { put("in_seconds", 90) }

        assertEquals(now + 90_000, ReminderTimeParams.triggerAtMs(arguments, now, day))
    }

    @Test
    fun `both at and in_seconds are refused`() {
        val arguments =
            buildJsonObject {
                put("at", "2026-01-02T00:00:00Z")
                put("in_seconds", 60)
            }

        val error = assertThrows<McpToolException.InvalidParams> { ReminderTimeParams.triggerAtMs(arguments, now, day) }
        assertTrue(error.message.orEmpty().contains("not both"))
    }

    @Test
    fun `neither at nor in_seconds is refused`() {
        assertThrows<McpToolException.InvalidParams> { ReminderTimeParams.triggerAtMs(buildJsonObject {}, now, day) }
        assertThrows<McpToolException.InvalidParams> { ReminderTimeParams.triggerAtMs(null, now, day) }
    }

    @Test
    fun `a malformed at is refused`() {
        val arguments = buildJsonObject { put("at", "tomorrow at eight") }

        val error = assertThrows<McpToolException.InvalidParams> { ReminderTimeParams.triggerAtMs(arguments, now, day) }
        assertTrue(error.message.orEmpty().contains("ISO-8601"))
    }

    @Test
    fun `a past at is refused`() {
        val arguments = buildJsonObject { put("at", "2025-12-31T23:00:00Z") }

        val error = assertThrows<McpToolException.InvalidParams> { ReminderTimeParams.triggerAtMs(arguments, now, day) }
        assertTrue(error.message.orEmpty().contains("future"))
    }

    @Test
    fun `a time beyond the limit is refused`() {
        val arguments = buildJsonObject { put("at", "2026-01-05T00:00:00Z") }

        val error =
            assertThrows<McpToolException.InvalidParams> { ReminderTimeParams.triggerAtMs(arguments, now, 2 * day) }
        assertTrue(error.message.orEmpty().contains("within 2 days"))
    }

    @Test
    fun `a date-time beyond what milliseconds hold is refused as out of range`() {
        val arguments = buildJsonObject { put("at", "+999999999-12-31T00:00:00Z") }

        val error = assertThrows<McpToolException.InvalidParams> { ReminderTimeParams.triggerAtMs(arguments, now, day) }
        assertTrue(error.message.orEmpty().contains("out of range"))
    }

    @Test
    fun `a zero or negative in_seconds is refused`() {
        listOf(0, -5).forEach { seconds ->
            val arguments = buildJsonObject { put("in_seconds", seconds) }
            assertThrows<McpToolException.InvalidParams> { ReminderTimeParams.triggerAtMs(arguments, now, day) }
        }
    }

    @Test
    fun `a string in_seconds and a numeric at are refused`() {
        assertThrows<McpToolException.InvalidParams> {
            ReminderTimeParams.triggerAtMs(buildJsonObject { put("in_seconds", "60") }, now, day)
        }
        assertThrows<McpToolException.InvalidParams> {
            ReminderTimeParams.triggerAtMs(buildJsonObject { put("at", 5) }, now, day)
        }
    }
}
