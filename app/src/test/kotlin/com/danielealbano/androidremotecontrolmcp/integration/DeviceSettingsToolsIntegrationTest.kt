package com.danielealbano.androidremotecontrolmcp.integration

import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SettingRead
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SettingSource
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SettingsNamespace
import io.mockk.coEvery
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Device settings tools Integration Tests")
class DeviceSettingsToolsIntegrationTest {
    @BeforeEach
    fun setUp() {
        McpIntegrationTestHelper.mockAndroidLog()
    }

    @AfterEach
    fun tearDown() {
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    @Test
    fun `listTools lists every device settings tool`() =
        runTest {
            McpIntegrationTestHelper.withTestApplication { client, _ ->
                DeviceFamilyAssertions.assertCategoriesListed(client, R.string.mcp_tools_category_device_settings)
            }
        }

    @Test
    fun `get_setting returns the value Android holds, marked untrusted`() =
        runTest {
            val deps = McpIntegrationTestHelper.createMockDependencies()
            val settings = deps.families.deviceSettings.systemSettings
            coEvery { settings.get(SettingsNamespace.SYSTEM, "screen_off_timeout") } returns
                SettingRead("30000", SettingSource.API)

            McpIntegrationTestHelper.withTestApplication(deps) { client, _ ->
                val result =
                    client.callTool(
                        name = "android_get_setting",
                        arguments = mapOf("namespace" to "system", "key" to "screen_off_timeout"),
                    )

                assertNotEquals(true, result.isError)
                val text = (result.content[0] as TextContent).text
                assertTrue(text.contains("\"value\":\"30000\""), text)
                assertTrue(text.contains("\"source\":\"api\""), text)
            }
        }

    @Test
    fun `a disabled device settings tool is not listed and its call fails`() =
        runTest {
            DeviceFamilyAssertions.assertDisabledToolRefused(
                "get_setting",
                mapOf("namespace" to "system", "key" to "screen_off_timeout"),
            )
        }
}
