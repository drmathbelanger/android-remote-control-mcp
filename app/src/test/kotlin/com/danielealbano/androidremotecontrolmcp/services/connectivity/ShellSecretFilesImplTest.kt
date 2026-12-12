package com.danielealbano.androidremotecontrolmcp.services.connectivity

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellScratchDirectory
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

@DisplayName("ShellSecretFilesImpl")
class ShellSecretFilesImplTest {
    @TempDir
    lateinit var root: File

    private val scratch = mockk<ShellScratchDirectory>()

    @Test
    fun `writes each secret exactly, in its own file of the shared folder, and deletes it`() {
        val shared = File(root, "shell")
        every { scratch.path() } returns shared
        val secrets = ShellSecretFilesImpl(scratch)

        val first = secrets.write("pa ss'word")
        val second = secrets.write("other")

        assertEquals(shared, first.parentFile)
        assertNotEquals(first, second)
        assertEquals("pa ss'word", first.readText())
        secrets.delete(first)
        assertFalse(first.exists())
        secrets.delete(first)
    }

    @Test
    fun `fails clearly when the shared folder is not available`() {
        every { scratch.path() } returns null

        assertThrows<McpToolException.ActionFailed> { ShellSecretFilesImpl(scratch).write("secret") }
    }
}
