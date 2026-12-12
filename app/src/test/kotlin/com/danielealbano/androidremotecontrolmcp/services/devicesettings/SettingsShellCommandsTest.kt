package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("SettingsShellCommands")
class SettingsShellCommandsTest {
    @Test
    fun `get quotes the key`() {
        assertEquals(
            "settings get secure 'default_input_method'",
            SettingsShellCommands.get(SettingsNamespace.SECURE, "default_input_method"),
        )
    }

    @Test
    fun `put quotes key and value so no value can inject a command`() {
        assertEquals(
            "settings put global 'k' ''\\''; reboot; '\\'''",
            SettingsShellCommands.put(SettingsNamespace.GLOBAL, "k", "'; reboot; '"),
        )
        assertEquals(
            "settings put system 'k' '\$(reboot) `id` a && b | c'",
            SettingsShellCommands.put(SettingsNamespace.SYSTEM, "k", "\$(reboot) `id` a && b | c"),
        )
    }

    @Test
    fun `put keeps an empty value as an empty argument`() {
        assertEquals("settings put system 'k' ''", SettingsShellCommands.put(SettingsNamespace.SYSTEM, "k", ""))
    }

    @Test
    fun `put rejects a NUL character in the value`() {
        assertThrows<McpToolException.InvalidParams> {
            SettingsShellCommands.put(SettingsNamespace.SYSTEM, "k", "a\u0000b")
        }
    }

    @Test
    fun `delete and list name the namespace`() {
        assertEquals(
            "settings delete global 'adb_enabled'",
            SettingsShellCommands.delete(SettingsNamespace.GLOBAL, "adb_enabled"),
        )
        assertEquals("settings list system", SettingsShellCommands.list(SettingsNamespace.SYSTEM))
    }

    @Test
    fun `parseGet drops the final line break and maps null to no value`() {
        assertEquals("30000", SettingsShellCommands.parseGet("30000\n"))
        assertEquals("", SettingsShellCommands.parseGet("\n"))
        assertNull(SettingsShellCommands.parseGet("null\n"))
    }

    @Test
    fun `parseList splits each line on its first equals sign`() {
        val entries = SettingsShellCommands.parseList("a=1\nb=x=y\nc=null\nd=\n")

        assertEquals(
            listOf(SettingEntry("a", "1"), SettingEntry("b", "x=y"), SettingEntry("c", null), SettingEntry("d", "")),
            entries,
        )
    }

    @Test
    fun `parseList appends a line without equals sign to the value before`() {
        val entries = SettingsShellCommands.parseList("a=first\nsecond\nb=2\n")

        assertEquals(listOf(SettingEntry("a", "first\nsecond"), SettingEntry("b", "2")), entries)
    }

    @Test
    fun `parseList ignores leading lines without a key and empty output`() {
        assertEquals(listOf(SettingEntry("a", "1")), SettingsShellCommands.parseList("noise\na=1\n"))
        assertEquals(emptyList<SettingEntry>(), SettingsShellCommands.parseList(""))
    }

    @Test
    fun `parseDeletedRows reads the row count`() {
        assertEquals(1, SettingsShellCommands.parseDeletedRows("Deleted 1 rows\n"))
        assertEquals(0, SettingsShellCommands.parseDeletedRows("Deleted 0 rows\n"))
        assertNull(SettingsShellCommands.parseDeletedRows("something else"))
    }
}
