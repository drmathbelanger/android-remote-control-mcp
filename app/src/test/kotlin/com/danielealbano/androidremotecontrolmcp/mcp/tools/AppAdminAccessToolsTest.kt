package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.OWN_PACKAGE
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.PACKAGE
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.args
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.text
import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("App administration access tools")
class AppAdminAccessToolsTest {
    private val fixture = AppAdminToolFixture()
    private val camera = "android.permission.CAMERA"

    @Test
    fun `grant_app_permission runs pm grant, this app included`() =
        runTest {
            fixture.elevatedReturns("")
            val handler = GrantAppPermissionHandler(fixture.deps)

            val result = handler.execute(args("package_id" to PACKAGE, "permission" to camera))
            val secureSettings = "android.permission.WRITE_SECURE_SETTINGS"
            handler.execute(args("package_id" to OWN_PACKAGE, "permission" to secureSettings))

            assertEquals("'$camera' was granted to '$PACKAGE'.", text(result))
            coVerify { fixture.elevated.run("pm grant --user 0 '$PACKAGE' '$camera'", any()) }
            coVerify { fixture.elevated.run(match { it.contains(OWN_PACKAGE) }, any()) }
        }

    @Test
    fun `grant_app_permission refuses an invalid permission`() =
        runTest {
            val handler = GrantAppPermissionHandler(fixture.deps)

            assertThrows<McpToolException.InvalidParams> {
                handler.execute(args("package_id" to PACKAGE, "permission" to "CAMERA; reboot"))
            }
            assertThrows<McpToolException.InvalidParams> { handler.execute(args("package_id" to PACKAGE)) }
            coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
        }

    @Test
    fun `grant_app_permission fails with Android's message`() =
        runTest {
            fixture.elevatedReturns("Exception occurred while executing 'grant': not a changeable permission", 255)

            val error =
                assertThrows<McpToolException.ActionFailed> {
                    GrantAppPermissionHandler(fixture.deps)
                        .execute(args("package_id" to PACKAGE, "permission" to camera))
                }
            assertTrue(error.message.orEmpty().contains("not a changeable permission"))
        }

    @Test
    fun `revoke_app_permission runs pm revoke and refuses this app`() =
        runTest {
            fixture.elevatedReturns("")
            val handler = RevokeAppPermissionHandler(fixture.deps)

            handler.execute(args("package_id" to PACKAGE, "permission" to camera))

            coVerify { fixture.elevated.run("pm revoke --user 0 '$PACKAGE' '$camera'", any()) }
            assertThrows<McpToolException.PermissionDenied> {
                handler.execute(args("package_id" to OWN_PACKAGE, "permission" to camera))
            }
        }

    @Test
    fun `get_app_ops returns the output as untrusted text, filtered by op`() =
        runTest {
            fixture.elevatedReturns("CAMERA: allow; time=+1h\n")

            val result = GetAppOpsHandler(fixture.deps).execute(args("package_id" to PACKAGE, "op" to "CAMERA"))

            assertTrue(text(result).startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
            assertEquals("CAMERA: allow; time=+1h", stripUntrustedWarning(text(result)))
            coVerify { fixture.elevated.run("appops get --user 0 '$PACKAGE' 'CAMERA'", any()) }
        }

    @Test
    fun `get_app_ops refuses an invalid op`() =
        runTest {
            assertThrows<McpToolException.InvalidParams> {
                GetAppOpsHandler(fixture.deps).execute(args("package_id" to PACKAGE, "op" to "CAMERA'"))
            }
        }

    @Test
    fun `set_app_op accepts op names, public names and numbers`() =
        runTest {
            fixture.elevatedReturns("")
            val handler = SetAppOpHandler(fixture.deps)

            handler.execute(args("package_id" to PACKAGE, "op" to "GET_USAGE_STATS", "mode" to "allow"))
            handler.execute(args("package_id" to PACKAGE, "op" to "android:get_usage_stats", "mode" to "ignore"))
            handler.execute(args("package_id" to PACKAGE, "op" to "43", "mode" to "default"))

            coVerify { fixture.elevated.run("appops set --user 0 '$PACKAGE' 'GET_USAGE_STATS' 'allow'", any()) }
            val publicName = "appops set --user 0 '$PACKAGE' 'android:get_usage_stats' 'ignore'"
            coVerify { fixture.elevated.run(publicName, any()) }
            coVerify { fixture.elevated.run("appops set --user 0 '$PACKAGE' '43' 'default'", any()) }
        }

    @Test
    fun `set_app_op refuses an unknown mode or a missing op`() =
        runTest {
            val handler = SetAppOpHandler(fixture.deps)

            assertThrows<McpToolException.InvalidParams> {
                handler.execute(args("package_id" to PACKAGE, "op" to "CAMERA", "mode" to "always"))
            }
            assertThrows<McpToolException.InvalidParams> {
                handler.execute(args("package_id" to PACKAGE, "mode" to "allow"))
            }
            coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
        }

    @Test
    fun `set_app_op fails when appops fails`() =
        runTest {
            fixture.elevatedReturns("Error: Unknown operation string: FOO", 255)

            assertThrows<McpToolException.ActionFailed> {
                SetAppOpHandler(fixture.deps).execute(args("package_id" to PACKAGE, "op" to "FOO", "mode" to "allow"))
            }
        }
}
