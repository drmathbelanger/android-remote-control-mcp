package com.danielealbano.androidremotecontrolmcp.services.shell

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("ShellArgs")
class ShellArgsTest {
    @Test
    fun `quote wraps a plain value in single quotes`() {
        assertEquals("'com.example.app'", ShellArgs.quote("com.example.app"))
    }

    @Test
    fun `quote turns the empty string into an empty argument`() {
        assertEquals("''", ShellArgs.quote(""))
    }

    @Test
    fun `quote escapes single quotes so they cannot close the argument`() {
        assertEquals("'it'\\''s'", ShellArgs.quote("it's"))
        assertEquals("''\\''; reboot; '\\'''", ShellArgs.quote("'; reboot; '"))
    }

    @Test
    fun `quote keeps substitutions, separators and newlines as literal text`() {
        assertEquals("'\$(reboot)'", ShellArgs.quote("\$(reboot)"))
        assertEquals("'`reboot`'", ShellArgs.quote("`reboot`"))
        assertEquals("'a; reboot'", ShellArgs.quote("a; reboot"))
        assertEquals("'a && reboot | sh'", ShellArgs.quote("a && reboot | sh"))
        assertEquals("'a\nreboot'", ShellArgs.quote("a\nreboot"))
    }

    @Test
    fun `quote rejects a NUL character`() {
        assertThrows<McpToolException.InvalidParams> { ShellArgs.quote("a\u0000b") }
    }

    @ParameterizedTest
    @ValueSource(strings = ["com.example.app", "android", "com.example_1.App2"])
    fun `packageName accepts Android package names`(value: String) {
        assertEquals(value, ShellArgs.packageName(value))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "", "com.example;reboot", "com.example app", "1com.example", "com..example", "com.example.",
            ".com.example", "\$(id)", "com.example\nreboot", "com.example'", "com/example", "com.example.1app",
        ],
    )
    fun `packageName rejects anything else`(value: String) {
        val error = assertThrows<McpToolException.InvalidParams> { ShellArgs.packageName(value) }

        assertTrue(error.message.orEmpty().contains("'package_name'"), error.message)
    }

    @Test
    fun `packageName rejects a name longer than 255 characters and names the parameter`() {
        val error = assertThrows<McpToolException.InvalidParams> { ShellArgs.packageName("a".repeat(256), "target") }

        assertTrue(error.message.orEmpty().contains("'target'"), error.message)
    }

    @ParameterizedTest
    @ValueSource(strings = ["com.example.app/.MainActivity", "com.example.app/com.example.app.Main\$Inner", "a/B"])
    fun `component accepts package and class`(value: String) {
        assertEquals(value, ShellArgs.component(value))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "", "com.example.app", "com.example.app/", "/.Main", "com.example.app/.Main;reboot",
            "com.example.app/.Main Activity", "com.example.app/.Main/x", "com.example.app/..Main",
            "com.example.app/.Main\nreboot", "com.example.app/\$(id)",
        ],
    )
    fun `component rejects anything else`(value: String) {
        val error = assertThrows<McpToolException.InvalidParams> { ShellArgs.component(value) }

        assertTrue(error.message.orEmpty().contains("'component'"), error.message)
    }

    @Test
    fun `boundedInt accepts the bounds and rejects values outside them`() {
        assertEquals(0, ShellArgs.boundedInt(0, 0..10, "level"))
        assertEquals(10, ShellArgs.boundedInt(10, 0..10, "level"))

        val below = assertThrows<McpToolException.InvalidParams> { ShellArgs.boundedInt(-1, 0..10, "level") }
        assertThrows<McpToolException.InvalidParams> { ShellArgs.boundedInt(11, 0..10, "level") }

        assertEquals("Parameter 'level' must be between 0 and 10, got: -1", below.message)
    }

    @Test
    fun `keyword accepts only an exact member of the closed list`() {
        val allowed = setOf("allow", "deny")

        assertEquals("deny", ShellArgs.keyword("deny", allowed, "mode"))
        listOf("Allow", "allow; reboot", "", "allow ").forEach { value ->
            val error = assertThrows<McpToolException.InvalidParams> { ShellArgs.keyword(value, allowed, "mode") }
            assertTrue(error.message.orEmpty().contains("allow, deny"), error.message)
        }
    }

    @Test
    fun `matching requires the pattern to cover the whole value`() {
        val mac = Regex("[0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2}){5}")

        assertEquals("AA:BB:CC:DD:EE:FF", ShellArgs.matching("AA:BB:CC:DD:EE:FF", mac, "a MAC address", "mac"))
        val error =
            assertThrows<McpToolException.InvalidParams> {
                ShellArgs.matching("AA:BB:CC:DD:EE:FF; reboot", mac, "a MAC address", "mac")
            }

        assertEquals("Parameter 'mac' must be a MAC address, got: 'AA:BB:CC:DD:EE:FF; reboot'", error.message)
    }
}
