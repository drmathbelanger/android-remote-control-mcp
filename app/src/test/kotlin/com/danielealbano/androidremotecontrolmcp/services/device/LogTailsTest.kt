package com.danielealbano.androidremotecontrolmcp.services.device

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("LogTails")
class LogTailsTest {
    @Test
    fun `keeps the newest lines within the line limit`() {
        val tail = LogTails.of(sequenceOf("a", "b", "c", "d"), maxLines = 2, maxBytes = 1_000)

        assertEquals(listOf("c", "d"), tail.lines)
        assertEquals(2, tail.droppedLines)
        assertEquals("c\nd", tail.text)
    }

    @Test
    fun `keeps the newest lines within the byte limit, newlines counted`() {
        val tail = LogTails.of(sequenceOf("1234", "5678", "90"), maxLines = 10, maxBytes = 8)

        assertEquals(listOf("5678", "90"), tail.lines)
        assertEquals(1, tail.droppedLines)
    }

    @Test
    fun `counts multi-byte characters as UTF-8 bytes`() {
        val tail = LogTails.of(sequenceOf("éé", "x"), maxLines = 10, maxBytes = 4)

        assertEquals(listOf("x"), tail.lines)
    }

    @Test
    fun `skips empty lines and cuts very long ones`() {
        val long = "y".repeat(LogTails.MAX_LINE_CHARS + 10)
        val tail = LogTails.of(sequenceOf("", long, ""), maxLines = 10, maxBytes = 100_000)

        assertEquals(1, tail.lines.size)
        assertEquals(LogTails.MAX_LINE_CHARS, tail.lines.single().length)
        assertEquals(0, tail.droppedLines)
    }

    @Test
    fun `drops the first line of an output cut by tail`() {
        val tail = LogTails.ofTailOutput("rtial\nwhole one\nwhole two\n", maxLines = 10, maxBytes = 20)

        assertEquals(listOf("whole one", "whole two"), tail.lines)
        assertEquals(1, tail.droppedLines)
    }

    @Test
    fun `keeps every line of an output that tail did not cut`() {
        val tail = LogTails.ofTailOutput("first\nsecond\n", maxLines = 10, maxBytes = 1_000)

        assertEquals(listOf("first", "second"), tail.lines)
        assertEquals(0, tail.droppedLines)
    }
}
