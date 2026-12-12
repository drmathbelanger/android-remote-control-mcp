package com.danielealbano.androidremotecontrolmcp.integration

import com.danielealbano.androidremotecontrolmcp.R
import io.mockk.coVerify
import io.mockk.every
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Connectivity tools Integration Tests")
class ConnectivityToolsIntegrationTest {
    @BeforeEach
    fun setUp() {
        McpIntegrationTestHelper.mockAndroidLog()
    }

    @AfterEach
    fun tearDown() {
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    @Test
    fun `listTools lists every connectivity tool`() =
        runTest {
            McpIntegrationTestHelper.withTestApplication { client, _ ->
                DeviceFamilyAssertions.assertCategoriesListed(client, R.string.mcp_tools_category_connectivity)
            }
        }

    @Test
    fun `set_location_enabled does nothing when location is already on`() =
        runTest {
            val deps = McpIntegrationTestHelper.createMockDependencies()
            val state = deps.families.connectivity.state
            every { state.isSupported(any()) } returns true
            every { state.radioState(any()) } returns true

            McpIntegrationTestHelper.withTestApplication(deps) { client, _ ->
                val result =
                    client.callTool(name = "android_set_location_enabled", arguments = mapOf("enabled" to true))

                assertNotEquals(true, result.isError)
                assertEquals("Location is already on", (result.content[0] as TextContent).text)
                coVerify(exactly = 0) { deps.families.elevated.run(any(), any()) }
            }
        }

    @Test
    fun `a disabled connectivity tool is not listed and its call fails`() =
        runTest {
            DeviceFamilyAssertions.assertDisabledToolRefused("set_location_enabled", mapOf("enabled" to true))
        }
}
