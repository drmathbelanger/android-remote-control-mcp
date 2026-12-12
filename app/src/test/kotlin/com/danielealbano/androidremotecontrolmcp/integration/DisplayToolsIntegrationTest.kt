package com.danielealbano.androidremotecontrolmcp.integration

import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenPowerState
import io.mockk.coEvery
import io.mockk.every
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Display and power tools Integration Tests")
class DisplayToolsIntegrationTest {
    @BeforeEach
    fun setUp() {
        McpIntegrationTestHelper.mockAndroidLog()
    }

    @AfterEach
    fun tearDown() {
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    @Test
    fun `listTools lists every display and power tool`() =
        runTest {
            McpIntegrationTestHelper.withTestApplication { client, _ ->
                DeviceFamilyAssertions.assertCategoriesListed(client, R.string.mcp_tools_category_display_power)
            }
        }

    @Test
    fun `get_screen_power_state returns the screen and lock state`() =
        runTest {
            val deps = McpIntegrationTestHelper.createMockDependencies()
            val display = deps.families.display
            every { display.power.state() } returns
                ScreenPowerState(
                    interactive = true,
                    keyguardLocked = true,
                    deviceLocked = true,
                    keyguardSecure = true,
                    deviceSecure = true,
                )
            every { display.power.screenOnHoldRemainingMs() } returns null
            coEvery { display.lock.unlockPinStore.isConfigured() } returns true

            McpIntegrationTestHelper.withTestApplication(deps) { client, _ ->
                val result = client.callTool(name = "android_get_screen_power_state", arguments = emptyMap())

                assertNotEquals(true, result.isError)
                val text = (result.content[0] as TextContent).text
                assertTrue(text.contains("\"screen_on\":true"), text)
                assertTrue(text.contains("\"lock_screen_showing\":true"), text)
                assertTrue(text.contains("\"unlock_pin_configured\":true"), text)
            }
        }

    @Test
    fun `a disabled display and power tool is not listed and its call fails`() =
        runTest {
            DeviceFamilyAssertions.assertDisabledToolRefused("get_screen_power_state", emptyMap())
        }
}
