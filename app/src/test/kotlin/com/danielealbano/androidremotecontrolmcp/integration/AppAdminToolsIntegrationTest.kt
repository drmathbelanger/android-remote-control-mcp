package com.danielealbano.androidremotecontrolmcp.integration

import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("App administration tools Integration Tests")
class AppAdminToolsIntegrationTest {
    @BeforeEach
    fun setUp() {
        McpIntegrationTestHelper.mockAndroidLog()
    }

    @AfterEach
    fun tearDown() {
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    @Test
    fun `listTools lists every app administration tool`() =
        runTest {
            McpIntegrationTestHelper.withTestApplication { client, _ ->
                DeviceFamilyAssertions.assertCategoriesListed(client, R.string.mcp_tools_category_app_administration)
            }
        }

    @Test
    fun `force_stop_app runs am force-stop through the elevated shell`() =
        runTest {
            val deps = McpIntegrationTestHelper.createMockDependencies()
            val elevated = deps.families.elevated
            coEvery { elevated.run(any(), any()) } returns ElevatedCommandResult(0, "", truncated = false)

            McpIntegrationTestHelper.withTestApplication(deps) { client, _ ->
                val result =
                    client.callTool(name = "android_force_stop_app", arguments = mapOf("package_id" to PACKAGE))

                assertNotEquals(true, result.isError)
                assertEquals("'$PACKAGE' was force-stopped.", (result.content[0] as TextContent).text)
                coVerify(exactly = 1) { elevated.run("am force-stop --user 0 '$PACKAGE'", any()) }
            }
        }

    @Test
    fun `a disabled app administration tool is not listed and its call fails`() =
        runTest {
            DeviceFamilyAssertions.assertDisabledToolRefused("force_stop_app", mapOf("package_id" to PACKAGE))
        }

    private companion object {
        const val PACKAGE = "com.example.app"
    }
}
