package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.PACKAGE
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.args
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.text
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppDetails
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppPermissionState
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppSizes
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppState
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppUsage
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("App administration info tools")
class AppAdminInfoToolsTest {
    private val fixture = AppAdminToolFixture()

    private fun details(sizes: AppSizes?): AppDetails =
        AppDetails(
            packageName = PACKAGE,
            label = "Example",
            versionName = "1.0",
            versionCode = 10L,
            firstInstallTime = 0L,
            lastUpdateTime = 1000L,
            installer = "com.android.vending",
            state =
                AppState("default", enabled = true, system = false, suspended = false, stopped = false, uid = 10_123),
            targetSdk = 34,
            minSdk = 26,
            permissions = listOf(AppPermissionState("a.CAMERA", true), AppPermissionState("a.SMS", false)),
            sizes = sizes,
        )

    private fun json(text: String): JsonObject = Json.parseToJsonElement(stripUntrustedWarning(text)).jsonObject

    @Test
    fun `get_app_details returns the details as untrusted JSON`() =
        runTest {
            coEvery { fixture.packageInfo.details(PACKAGE) } returns details(AppSizes(1, 2, 3))

            val result = GetAppDetailsHandler(fixture.deps).execute(args("package_id" to PACKAGE))

            assertTrue(text(result).startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
            val json = json(text(result))
            assertEquals("Example", json["name"]!!.jsonPrimitive.content)
            assertEquals("1970-01-01T00:00:01Z", json["last_update_time"]!!.jsonPrimitive.content)
            assertEquals("a.CAMERA", json["granted_permissions"]!!.jsonArray[0].jsonPrimitive.content)
            assertEquals("a.SMS", json["denied_permissions"]!!.jsonArray[0].jsonPrimitive.content)
            assertEquals(3L, json["sizes"]!!.jsonObject["cache_bytes"]!!.jsonPrimitive.long)
        }

    @Test
    fun `get_app_details says how to get the sizes without usage access`() =
        runTest {
            coEvery { fixture.packageInfo.details(PACKAGE) } returns details(null)

            val json = json(text(GetAppDetailsHandler(fixture.deps).execute(args("package_id" to PACKAGE))))

            assertFalse(json.containsKey("sizes"))
            assertTrue(json["sizes_unavailable"]!!.jsonPrimitive.content.contains("GET_USAGE_STATS"))
        }

    @Test
    fun `get_app_details fails for an app that is not installed`() =
        runTest {
            coEvery { fixture.packageInfo.details(PACKAGE) } returns null

            assertThrows<McpToolException.ActionFailed> {
                GetAppDetailsHandler(fixture.deps).execute(args("package_id" to PACKAGE))
            }
        }

    @Test
    fun `get_app_usage_stats returns the used apps, most used first`() =
        runTest {
            every { fixture.packageInfo.hasUsageAccess() } returns true
            every { fixture.packageInfo.label(any()) } answers { "Label ${firstArg<String>()}" }
            coEvery { fixture.packageInfo.usage(any(), any()) } returns
                listOf(
                    AppUsage("a.low", 10, 10, 5),
                    AppUsage("a.unused", 0, 0, 0),
                    AppUsage("a.high", 500, 600, 7),
                )

            val result =
                GetAppUsageStatsHandler(fixture.deps).execute(
                    args("since" to "2026-12-10T00:00:00Z", "until" to "2026-12-11T00:00:00Z"),
                )

            val apps = json(text(result))["apps"]!!.jsonArray
            assertEquals(listOf("a.high", "a.low"), apps.map { it.jsonObject["package_id"]!!.jsonPrimitive.content })
            assertEquals("Label a.high", apps[0].jsonObject["name"]!!.jsonPrimitive.content)
            coVerify { fixture.packageInfo.usage(1_796_860_800_000L, 1_796_947_200_000L) }
        }

    @Test
    fun `get_app_usage_stats limits and filters by package`() =
        runTest {
            every { fixture.packageInfo.hasUsageAccess() } returns true
            every { fixture.packageInfo.label(any()) } returns null
            coEvery { fixture.packageInfo.usage(any(), any()) } returns
                listOf(AppUsage("a.one", 1, 1, 1), AppUsage(PACKAGE, 0, 0, 0), AppUsage("a.two", 2, 2, 2))
            val handler = GetAppUsageStatsHandler(fixture.deps)

            val limited = json(text(handler.execute(args("limit" to 1))))["apps"]!!.jsonArray
            val one = json(text(handler.execute(args("package_id" to PACKAGE))))["apps"]!!.jsonArray

            assertEquals(1, limited.size)
            val only = one.single().jsonObject
            assertEquals(PACKAGE, only["package_id"]!!.jsonPrimitive.content)
        }

    @Test
    fun `get_app_usage_stats needs usage access`() =
        runTest {
            every { fixture.packageInfo.hasUsageAccess() } returns false

            val error =
                assertThrows<McpToolException.PermissionDenied> {
                    GetAppUsageStatsHandler(fixture.deps).execute(args())
                }
            assertTrue(error.message.orEmpty().contains("appops set"))
        }

    @Test
    fun `get_app_usage_stats refuses bad periods and limits`() =
        runTest {
            val handler = GetAppUsageStatsHandler(fixture.deps)

            assertThrows<McpToolException.InvalidParams> { handler.execute(args("since" to "yesterday")) }
            assertThrows<McpToolException.InvalidParams> {
                handler.execute(args("since" to "2026-12-11T00:00:00Z", "until" to "2026-12-10T00:00:00Z"))
            }
            assertThrows<McpToolException.InvalidParams> { handler.execute(args("limit" to 0)) }
            assertThrows<McpToolException.InvalidParams> { handler.execute(args("package_id" to "bad name")) }
        }
}
