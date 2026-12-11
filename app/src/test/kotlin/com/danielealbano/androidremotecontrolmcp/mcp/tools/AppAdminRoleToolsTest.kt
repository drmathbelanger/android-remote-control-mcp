package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.PACKAGE
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.args
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.text
import io.mockk.coVerify
import io.mockk.every
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("App administration role tools")
class AppAdminRoleToolsTest {
    private val fixture = AppAdminToolFixture()

    @BeforeEach
    fun setUp() {
        every { fixture.packageInfo.publicDefaultApps() } returns
            mapOf("browser" to "org.browser", "dialer" to "com.dialer", "sms" to null, "home" to "com.home")
    }

    private fun json(text: String): JsonObject = Json.parseToJsonElement(stripUntrustedWarning(text)).jsonObject

    private fun holders(json: JsonObject): List<String> = json["holders"]!!.jsonArray.map { it.jsonPrimitive.content }

    @Test
    fun `get_default_apps without role reads the public roles without elevation`() =
        runTest {
            val json = json(text(GetDefaultAppsHandler(fixture.deps).execute(args())))

            val defaults = json["default_apps"]!!.jsonObject
            assertEquals("org.browser", defaults["browser"]!!.jsonPrimitive.content)
            assertEquals("null", defaults["sms"].toString())
            coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
        }

    @Test
    fun `get_default_apps answers a public role without elevation`() =
        runTest {
            val json = json(text(GetDefaultAppsHandler(fixture.deps).execute(args("role" to "android.app.role.HOME"))))

            assertEquals("android.app.role.HOME", json["role"]!!.jsonPrimitive.content)
            assertEquals(listOf("com.home"), holders(json))
            coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
        }

    @Test
    fun `get_default_apps reads another role elevated`() =
        runTest {
            fixture.elevatedReturns("com.assistant\n\n")

            val json = json(text(GetDefaultAppsHandler(fixture.deps).execute(args("role" to "assistant"))))

            assertEquals(listOf("com.assistant"), holders(json))
            coVerify { fixture.elevated.run("cmd role get-role-holders --user 0 'android.app.role.ASSISTANT'", any()) }
        }

    @Test
    fun `get_default_apps refuses an invalid role`() =
        runTest {
            assertThrows<McpToolException.InvalidParams> {
                GetDefaultAppsHandler(fixture.deps).execute(args("role" to "Browser; reboot"))
            }
        }

    @Test
    fun `set_default_app adds the holder and verifies a public role`() =
        runTest {
            fixture.elevatedReturns("")
            every { fixture.packageInfo.publicDefaultApps() } returns mapOf("browser" to PACKAGE)

            val result = SetDefaultAppHandler(fixture.deps).execute(args("role" to "browser", "package_id" to PACKAGE))

            assertTrue(text(result).contains("Verified"))
            coVerify {
                fixture.elevated.run("cmd role add-role-holder --user 0 'android.app.role.BROWSER' '$PACKAGE'", any())
            }
        }

    @Test
    fun `set_default_app warns when Android still reports another default`() =
        runTest {
            fixture.elevatedReturns("")

            val result = SetDefaultAppHandler(fixture.deps).execute(args("role" to "browser", "package_id" to PACKAGE))

            assertTrue(text(result).contains("Warning"))
        }

    @Test
    fun `set_default_app fails when cmd role fails and needs both parameters`() =
        runTest {
            fixture.elevatedReturns("Error: failed", 255)
            val handler = SetDefaultAppHandler(fixture.deps)

            assertThrows<McpToolException.ActionFailed> {
                handler.execute(args("role" to "notes", "package_id" to PACKAGE))
            }
            assertThrows<McpToolException.InvalidParams> { handler.execute(args("role" to "notes")) }
        }
}
