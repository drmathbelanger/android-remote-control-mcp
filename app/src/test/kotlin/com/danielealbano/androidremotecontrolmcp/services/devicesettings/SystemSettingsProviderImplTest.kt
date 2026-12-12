package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("SystemSettingsProviderImpl")
class SystemSettingsProviderImplTest {
    private lateinit var platform: SettingsPlatform
    private lateinit var runner: ElevatedCommandRunner
    private lateinit var provider: SystemSettingsProviderImpl

    @BeforeEach
    fun setUp() {
        platform = mockk(relaxed = true)
        runner = mockk()
        every { platform.packageName } returns PACKAGE
        provider = SystemSettingsProviderImpl(platform, runner, Dispatchers.Unconfined)
    }

    private fun shellReturns(
        output: String,
        exitCode: Int = 0,
        truncated: Boolean = false,
    ) {
        coEvery { runner.run(any(), any()) } returns ElevatedCommandResult(exitCode, output, truncated)
    }

    @Nested
    @DisplayName("get")
    inner class Get {
        @Test
        fun `reads through the API without elevation`() =
            runTest {
                every { platform.getString(SettingsNamespace.SYSTEM, "screen_off_timeout") } returns "30000"

                val read = provider.get(SettingsNamespace.SYSTEM, "screen_off_timeout")

                assertEquals(SettingRead("30000", SettingSource.API), read)
                coVerify(exactly = 0) { runner.run(any(), any()) }
            }

        @Test
        fun `falls back to the elevated shell when Android hides the key`() =
            runTest {
                every { platform.getString(any(), any()) } throws SecurityException("not readable")
                shellReturns("1\n")

                val read = provider.get(SettingsNamespace.SECURE, "hidden_key")

                assertEquals(SettingRead("1", SettingSource.ELEVATED_SHELL), read)
                coVerify { runner.run("settings get secure 'hidden_key'", any()) }
            }

        @Test
        fun `a refused fallback keeps PermissionDenied and says why the API was not enough`() =
            runTest {
                every { platform.getString(any(), any()) } throws SecurityException("not readable")
                coEvery { runner.run(any(), any()) } throws McpToolException.PermissionDenied("Elevation is disabled")

                val error =
                    assertThrows<McpToolException.PermissionDenied> {
                        provider.get(SettingsNamespace.SECURE, "k")
                    }

                assertTrue(error.message.orEmpty().contains("refuses to let apps read"), error.message)
                assertTrue(error.message.orEmpty().contains("Elevation is disabled"), error.message)
            }

        @Test
        fun `a non-zero exit of the fallback is ActionFailed`() =
            runTest {
                every { platform.getString(any(), any()) } throws SecurityException("not readable")
                shellReturns("boom", exitCode = 1)

                val error = assertThrows<McpToolException.ActionFailed> { provider.get(SettingsNamespace.SECURE, "k") }

                assertTrue(error.message.orEmpty().contains("exited with code 1: boom"), error.message)
            }
    }

    @Nested
    @DisplayName("list")
    inner class ListSettings {
        @Test
        fun `lists through the provider, sorted by key`() =
            runTest {
                every { platform.queryAll(SettingsNamespace.GLOBAL) } returns
                    listOf(SettingEntry("b", "2"), SettingEntry("a", "1"))

                val listing = provider.list(SettingsNamespace.GLOBAL, elevated = false)

                assertEquals(listOf("a", "b"), listing.entries.map { it.key })
                assertEquals(SettingSource.API, listing.source)
                // Android hides some keys from apps in the provider's answer, so it is never called complete
                assertFalse(listing.complete)
                coVerify(exactly = 0) { runner.run(any(), any()) }
            }

        @Test
        fun `falls back to the elevated shell when the provider refuses`() =
            runTest {
                every { platform.queryAll(any()) } throws SecurityException("restricted")
                shellReturns("z=1\ny=2\n", truncated = true)

                val listing = provider.list(SettingsNamespace.SECURE, elevated = false)

                assertEquals(listOf(SettingEntry("y", "2"), SettingEntry("z", "1")), listing.entries)
                assertEquals(SettingSource.ELEVATED_SHELL, listing.source)
                assertFalse(listing.complete)
            }

        @Test
        fun `falls back to the elevated shell when the provider returns nothing`() =
            runTest {
                every { platform.queryAll(any()) } returns emptyList()
                shellReturns("a=1\n")

                val listing = provider.list(SettingsNamespace.SYSTEM, elevated = false)

                assertEquals(SettingSource.ELEVATED_SHELL, listing.source)
                coVerify { runner.run("settings list system", any()) }
            }

        @Test
        fun `elevated skips the provider and a full output is complete`() =
            runTest {
                shellReturns("a=1\n")

                val listing = provider.list(SettingsNamespace.SYSTEM, elevated = true)

                verify(exactly = 0) { platform.queryAll(any()) }
                assertTrue(listing.complete)
            }
    }

    @Nested
    @DisplayName("put")
    inner class Put {
        @Test
        fun `writes through the API when the app holds the access, and returns the previous value`() =
            runTest {
                every { platform.canWriteSystemSettings() } returns true
                every { platform.getString(SettingsNamespace.SYSTEM, "k") } returns "old"
                every { platform.putString(SettingsNamespace.SYSTEM, "k", "new") } returns true

                val write = provider.put(SettingsNamespace.SYSTEM, "k", "new")

                assertEquals(SettingWrite(SettingRead("old", SettingSource.API), SettingSource.API), write)
                coVerify(exactly = 0) { runner.run(any(), any()) }
            }

        @Test
        fun `goes through the elevated shell without WRITE_SECURE_SETTINGS`() =
            runTest {
                every { platform.canWriteSecureSettings() } returns false
                shellReturns("")

                val write = provider.put(SettingsNamespace.GLOBAL, "k", "v")

                assertEquals(SettingSource.ELEVATED_SHELL, write.source)
                verify(exactly = 0) { platform.putString(any(), any(), any()) }
                coVerify { runner.run("settings put global 'k' 'v'", any()) }
            }

        @Test
        fun `a missing access with no elevation names the adb command`() =
            runTest {
                every { platform.canWriteSystemSettings() } returns false
                coEvery { runner.run(any(), any()) } throws McpToolException.PermissionDenied("Elevation is disabled")

                val error =
                    assertThrows<McpToolException.PermissionDenied> {
                        provider.put(SettingsNamespace.SYSTEM, "k", "v")
                    }

                val message = error.message.orEmpty()
                assertTrue(message.contains("adb shell appops set $PACKAGE WRITE_SETTINGS allow"), message)
                assertTrue(message.contains("Elevation is disabled"), message)
            }

        @Test
        fun `a missing secure access names the pm grant command`() =
            runTest {
                every { platform.canWriteSecureSettings() } returns false
                coEvery { runner.run(any(), any()) } throws McpToolException.PermissionDenied("Elevation is disabled")

                val error =
                    assertThrows<McpToolException.PermissionDenied> {
                        provider.put(SettingsNamespace.SECURE, "k", "v")
                    }

                val expected = "adb shell pm grant $PACKAGE android.permission.WRITE_SECURE_SETTINGS"
                assertTrue(error.message.orEmpty().contains(expected), error.message)
            }

        @Test
        fun `an API refusal of a restricted key falls back to the elevated shell`() =
            runTest {
                every { platform.canWriteSystemSettings() } returns true
                every { platform.putString(any(), any(), any()) } throws IllegalArgumentException("private key")
                shellReturns("")

                val write = provider.put(SettingsNamespace.SYSTEM, "k", "v")

                assertEquals(SettingSource.ELEVATED_SHELL, write.source)
            }

        @Test
        fun `an unreadable previous value is reported as unknown`() =
            runTest {
                every { platform.canWriteSystemSettings() } returns true
                every { platform.getString(any(), any()) } throws SecurityException("hidden")
                every { platform.putString(any(), any(), any()) } returns true

                assertNull(provider.put(SettingsNamespace.SYSTEM, "k", "v").previous)
            }

        @Test
        fun `a failed elevated write is ActionFailed`() =
            runTest {
                every { platform.canWriteSecureSettings() } returns false
                shellReturns("Error", exitCode = 255)

                assertThrows<McpToolException.ActionFailed> { provider.put(SettingsNamespace.SECURE, "k", "v") }
            }
    }

    @Nested
    @DisplayName("delete")
    inner class Delete {
        @Test
        fun `runs settings delete and reads the row count`() =
            runTest {
                shellReturns("Deleted 1 rows\n")

                val deletion = provider.delete(SettingsNamespace.GLOBAL, "k")

                assertEquals(SettingDeletion(1, "Deleted 1 rows"), deletion)
                coVerify { runner.run("settings delete global 'k'", any()) }
            }

        @Test
        fun `a refused delete keeps the runner's message`() =
            runTest {
                coEvery { runner.run(any(), any()) } throws McpToolException.PermissionDenied("Denied by the user")

                val error =
                    assertThrows<McpToolException.PermissionDenied> {
                        provider.delete(SettingsNamespace.GLOBAL, "k")
                    }

                assertEquals("Denied by the user", error.message)
            }

        @Test
        fun `a timeout passes through unchanged`() =
            runTest {
                coEvery { runner.run(any(), any()) } throws McpToolException.Timeout("too slow")

                assertThrows<McpToolException.Timeout> { provider.delete(SettingsNamespace.GLOBAL, "k") }
            }
    }

    private companion object {
        const val PACKAGE = "com.danielealbano.androidremotecontrolmcp"
    }
}
