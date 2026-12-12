package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.OWN_PACKAGE
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.PACKAGE
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.args
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.text
import com.danielealbano.androidremotecontrolmcp.services.appadmin.DialogOutcome
import com.danielealbano.androidremotecontrolmcp.services.appadmin.StagedApk
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

@DisplayName("App administration install tools")
class AppAdminInstallToolsTest {
    private val fixture = AppAdminToolFixture()
    private val apk = staged(shellReadable = true)

    private fun staged(shellReadable: Boolean): StagedApk =
        StagedApk(File("/scratch/arc-install-1.apk"), 1234L, shellReadable, PACKAGE, "1.2", 12L)

    @Test
    fun `install_app from a URL installs elevated, reports the APK and deletes the staging file`() =
        runTest {
            coEvery { fixture.apkStager.stageFromUrl("https://x.test/a.apk") } returns apk
            fixture.elevatedReturns("Success\n")

            val result = InstallAppHandler(fixture.deps).execute(args("url" to "https://x.test/a.apk"))

            val json = stripUntrustedWarning(text(result))
            assertTrue(text(result).startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
            assertTrue(json.contains("\"installed\":\"$PACKAGE\""))
            assertTrue(json.contains("\"method\":\"elevated\""))
            val pmInstall = "pm install -r '/data/local/tmp/arc-install-1.apk'"
            coVerify { fixture.elevated.run(match { it.contains(pmInstall) }, any()) }
            verify { fixture.apkStager.discard(apk) }
        }

    @Test
    fun `install_app from a storage location`() =
        runTest {
            coEvery { fixture.apkStager.stageFromLocation("loc", "apps/a.apk") } returns apk
            fixture.elevatedReturns("Success\n")

            InstallAppHandler(fixture.deps).execute(args("location_id" to "loc", "path" to "apps/a.apk"))

            coVerify { fixture.apkStager.stageFromLocation("loc", "apps/a.apk") }
        }

    @Test
    fun `install_app needs exactly one source`() =
        runTest {
            val handler = InstallAppHandler(fixture.deps)

            assertThrows<McpToolException.InvalidParams> { handler.execute(args()) }
            assertThrows<McpToolException.InvalidParams> { handler.execute(args("location_id" to "loc")) }
            assertThrows<McpToolException.InvalidParams> {
                handler.execute(args("url" to "https://x.test/a.apk", "path" to "a.apk"))
            }
        }

    @Test
    fun `install_app refuses an unknown method and an out of range timeout`() =
        runTest {
            val handler = InstallAppHandler(fixture.deps)

            assertThrows<McpToolException.InvalidParams> {
                handler.execute(args("url" to "https://x.test/a.apk", "method" to "root"))
            }
            assertThrows<McpToolException.InvalidParams> {
                handler.execute(args("url" to "https://x.test/a.apk", "timeout_seconds" to 5))
            }
        }

    @Test
    fun `install_app fails with pm's message and still deletes the staging file`() =
        runTest {
            coEvery { fixture.apkStager.stageFromUrl(any()) } returns apk
            fixture.elevatedReturns("Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]\n", exitCode = 1)

            val error =
                assertThrows<McpToolException.ActionFailed> {
                    InstallAppHandler(fixture.deps).execute(args("url" to "https://x.test/a.apk"))
                }

            assertTrue(error.message.orEmpty().contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE"))
            verify { fixture.apkStager.discard(apk) }
        }

    @Test
    fun `install_app elevated needs a staging file the shell can read`() =
        runTest {
            coEvery { fixture.apkStager.stageFromUrl(any()) } returns staged(shellReadable = false)

            assertThrows<McpToolException.ActionFailed> {
                InstallAppHandler(fixture.deps).execute(args("url" to "https://x.test/a.apk"))
            }
            coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
        }

    @Test
    fun `install_app with the system dialog needs the install permission`() =
        runTest {
            every { fixture.packageDialogs.canRequestInstalls() } returns false

            val error =
                assertThrows<McpToolException.PermissionDenied> {
                    InstallAppHandler(fixture.deps).execute(
                        args("url" to "https://x.test/a.apk", "method" to "system_dialog"),
                    )
                }

            assertTrue(error.message.orEmpty().contains("REQUEST_INSTALL_PACKAGES"))
            coVerify(exactly = 0) { fixture.apkStager.stageFromUrl(any()) }
        }

    @Test
    fun `install_app with the system dialog succeeds, fails or times out`() =
        runTest {
            every { fixture.packageDialogs.canRequestInstalls() } returns true
            coEvery { fixture.apkStager.stageFromUrl(any()) } returns apk
            val handler = InstallAppHandler(fixture.deps)
            val dialogArgs = args("url" to "https://x.test/a.apk", "method" to "system_dialog", "timeout_seconds" to 30)

            coEvery { fixture.packageDialogs.install(apk.file, 30_000L) } returns DialogOutcome.Succeeded
            assertTrue(text(handler.execute(dialogArgs)).contains("system_dialog"))

            coEvery { fixture.packageDialogs.install(any(), any()) } returns DialogOutcome.Failed(3, "aborted")
            assertThrows<McpToolException.ActionFailed> { handler.execute(dialogArgs) }

            coEvery { fixture.packageDialogs.install(any(), any()) } returns DialogOutcome.NotAnswered
            assertThrows<McpToolException.Timeout> { handler.execute(dialogArgs) }
            verify(exactly = 3) { fixture.apkStager.discard(apk) }
        }

    @Test
    fun `uninstall_app runs pm uninstall, keeping data when asked`() =
        runTest {
            fixture.elevatedReturns("Success\n")
            val handler = UninstallAppHandler(fixture.deps)

            assertEquals("'$PACKAGE' was uninstalled.", text(handler.execute(args("package_id" to PACKAGE))))
            handler.execute(args("package_id" to PACKAGE, "keep_data" to true))

            coVerify { fixture.elevated.run("pm uninstall '$PACKAGE'", any()) }
            coVerify { fixture.elevated.run("pm uninstall -k '$PACKAGE'", any()) }
        }

    @Test
    fun `uninstall_app refuses this app itself`() =
        runTest {
            assertThrows<McpToolException.PermissionDenied> {
                UninstallAppHandler(fixture.deps).execute(args("package_id" to OWN_PACKAGE))
            }
            coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
        }

    @Test
    fun `uninstall_app fails when pm fails`() =
        runTest {
            fixture.elevatedReturns("Failure [DELETE_FAILED_INTERNAL_ERROR]\n", exitCode = 1)

            assertThrows<McpToolException.ActionFailed> {
                UninstallAppHandler(fixture.deps).execute(args("package_id" to PACKAGE))
            }
        }

    @Test
    fun `uninstall_app with the system dialog, and keep_data refused there`() =
        runTest {
            val handler = UninstallAppHandler(fixture.deps)
            coEvery { fixture.packageDialogs.uninstall(PACKAGE, 120_000L) } returns DialogOutcome.Succeeded

            handler.execute(args("package_id" to PACKAGE, "method" to "system_dialog"))

            coVerify { fixture.packageDialogs.uninstall(PACKAGE, 120_000L) }
            assertThrows<McpToolException.InvalidParams> {
                handler.execute(args("package_id" to PACKAGE, "method" to "system_dialog", "keep_data" to true))
            }
        }
}
