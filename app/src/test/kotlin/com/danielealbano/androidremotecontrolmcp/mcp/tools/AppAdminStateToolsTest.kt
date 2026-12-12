package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.OWN_PACKAGE
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.PACKAGE
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.args
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.text
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import io.mockk.coEvery
import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("App administration state tools")
class AppAdminStateToolsTest {
    private val fixture = AppAdminToolFixture()

    @Test
    fun `clear_app_data runs pm clear and confirms`() =
        runTest {
            fixture.elevatedReturns("Success\n")

            val result = ClearAppDataHandler(fixture.deps).execute(args("package_id" to PACKAGE))

            assertEquals("All data of '$PACKAGE' was deleted.", text(result))
            coVerify { fixture.elevated.run("pm clear --user 0 '$PACKAGE'", any()) }
        }

    @Test
    fun `clear_app_data refuses this app itself without running anything`() =
        runTest {
            assertThrows<McpToolException.PermissionDenied> {
                ClearAppDataHandler(fixture.deps).execute(args("package_id" to OWN_PACKAGE))
            }
            coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
        }

    @Test
    fun `clear_app_data fails when pm reports a failure`() =
        runTest {
            fixture.elevatedReturns("Failed\n", exitCode = 1)

            val error =
                assertThrows<McpToolException.ActionFailed> {
                    ClearAppDataHandler(fixture.deps).execute(args("package_id" to PACKAGE))
                }
            assertTrue(error.message.orEmpty().contains("exit 1"))
        }

    @Test
    fun `an invalid package_id is refused before any command`() =
        runTest {
            assertThrows<McpToolException.InvalidParams> {
                ClearAppCacheHandler(fixture.deps).execute(args("package_id" to "x; reboot"))
            }
            assertThrows<McpToolException.InvalidParams> { ForceStopAppHandler(fixture.deps).execute(args()) }
            coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
        }

    @Test
    fun `clear_app_cache runs pm clear --cache-only under a timeout`() =
        runTest {
            fixture.elevatedReturns("Success\n")

            val result = ClearAppCacheHandler(fixture.deps).execute(args("package_id" to PACKAGE))

            assertEquals("The cache of '$PACKAGE' was deleted.", text(result))
            coVerify { fixture.elevated.run("timeout 12 pm clear --user 0 --cache-only '$PACKAGE'", any()) }
        }

    @Test
    fun `clear_app_cache says Android did not answer when the timeout stopped pm`() =
        runTest {
            fixture.elevatedReturns("", exitCode = 124)

            val error =
                assertThrows<McpToolException.Timeout> {
                    ClearAppCacheHandler(fixture.deps).execute(args("package_id" to PACKAGE))
                }

            val message = error.message.orEmpty()
            assertTrue(message.contains("did not answer"))
            assertTrue(message.contains("root"))
            assertTrue(message.contains("android.settings.APPLICATION_DETAILS_SETTINGS"))
            assertTrue(message.contains("package:$PACKAGE"))
        }

    @Test
    fun `clear_app_cache fails with the output on another non-zero exit`() =
        runTest {
            fixture.elevatedReturns("Failed\n", exitCode = 1)

            val error =
                assertThrows<McpToolException.ActionFailed> {
                    ClearAppCacheHandler(fixture.deps).execute(args("package_id" to PACKAGE))
                }
            assertTrue(error.message.orEmpty().contains("exit 1"))
        }

    @Test
    fun `clear_app_cache fails when Success is missing`() =
        runTest {
            fixture.elevatedReturns("Error: Unknown option: --cache-only\n")

            assertThrows<McpToolException.ActionFailed> {
                ClearAppCacheHandler(fixture.deps).execute(args("package_id" to PACKAGE))
            }
        }

    @Test
    fun `set_app_enabled enables and disables`() =
        runTest {
            coEvery { fixture.elevated.run(match { it.startsWith("pm enable") }, any()) } returns
                result("Package $PACKAGE new state: enabled\n")
            coEvery { fixture.elevated.run(match { it.startsWith("pm disable-user") }, any()) } returns
                result("Package $PACKAGE new state: disabled-user\n")
            val handler = SetAppEnabledHandler(fixture.deps)

            assertTrue(text(handler.execute(args("package_id" to PACKAGE, "enabled" to true))).contains("enabled"))
            assertTrue(text(handler.execute(args("package_id" to PACKAGE, "enabled" to false))).contains("disabled"))
        }

    @Test
    fun `set_app_enabled needs enabled and refuses disabling this app`() =
        runTest {
            val handler = SetAppEnabledHandler(fixture.deps)

            assertThrows<McpToolException.InvalidParams> { handler.execute(args("package_id" to PACKAGE)) }
            assertThrows<McpToolException.InvalidParams> {
                handler.execute(args("package_id" to PACKAGE, "enabled" to "yes"))
            }
            assertThrows<McpToolException.PermissionDenied> {
                handler.execute(args("package_id" to OWN_PACKAGE, "enabled" to false))
            }
        }

    @Test
    fun `set_app_hidden reports Android's refusal to the shell`() =
        runTest {
            fixture.elevatedReturns("Exception occurred while executing 'hide': SecurityException\n", exitCode = 255)

            assertThrows<McpToolException.ActionFailed> {
                SetAppHiddenHandler(fixture.deps).execute(args("package_id" to PACKAGE, "hidden" to true))
            }
        }

    @Test
    fun `set_app_hidden hides and unhides`() =
        runTest {
            fixture.elevatedReturns("Package $PACKAGE new hidden state: false\n")

            val result = SetAppHiddenHandler(fixture.deps).execute(args("package_id" to PACKAGE, "hidden" to false))

            assertTrue(text(result).contains("visible"))
            coVerify { fixture.elevated.run("pm unhide --user 0 '$PACKAGE'", any()) }
        }

    @Test
    fun `set_app_hidden fails when the reported state differs`() =
        runTest {
            fixture.elevatedReturns("Package $PACKAGE new hidden state: false\n")

            assertThrows<McpToolException.ActionFailed> {
                SetAppHiddenHandler(fixture.deps).execute(args("package_id" to PACKAGE, "hidden" to true))
            }
        }

    @Test
    fun `set_app_suspended suspends and refuses this app`() =
        runTest {
            fixture.elevatedReturns("Package $PACKAGE new suspended state: true\n")
            val handler = SetAppSuspendedHandler(fixture.deps)

            assertTrue(text(handler.execute(args("package_id" to PACKAGE, "suspended" to true))).contains("suspended"))
            coVerify { fixture.elevated.run("pm suspend --user 0 '$PACKAGE'", any()) }
            assertThrows<McpToolException.PermissionDenied> {
                handler.execute(args("package_id" to OWN_PACKAGE, "suspended" to true))
            }
        }

    @Test
    fun `force_stop_app runs am force-stop and refuses this app`() =
        runTest {
            fixture.elevatedReturns("")
            val handler = ForceStopAppHandler(fixture.deps)

            assertEquals("'$PACKAGE' was force-stopped.", text(handler.execute(args("package_id" to PACKAGE))))
            coVerify { fixture.elevated.run("am force-stop --user 0 '$PACKAGE'", any()) }
            assertThrows<McpToolException.PermissionDenied> { handler.execute(args("package_id" to OWN_PACKAGE)) }
        }

    @Test
    fun `an elevation refusal propagates unchanged`() =
        runTest {
            coEvery { fixture.elevated.run(any(), any()) } throws McpToolException.PermissionDenied("Refused: disabled")

            val error =
                assertThrows<McpToolException.PermissionDenied> {
                    ForceStopAppHandler(fixture.deps).execute(args("package_id" to PACKAGE))
                }
            assertEquals("Refused: disabled", error.message)
        }

    private fun result(output: String) = ElevatedCommandResult(0, output, false)
}
