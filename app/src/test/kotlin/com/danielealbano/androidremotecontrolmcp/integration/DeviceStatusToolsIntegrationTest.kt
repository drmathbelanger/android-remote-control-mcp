package com.danielealbano.androidremotecontrolmcp.integration

import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.services.device.MemoryStatus
import io.mockk.coEvery
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Device status and diagnostics tools Integration Tests")
class DeviceStatusToolsIntegrationTest {
    @BeforeEach
    fun setUp() {
        McpIntegrationTestHelper.mockAndroidLog()
    }

    @AfterEach
    fun tearDown() {
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    @Test
    fun `listTools lists every device status and diagnostics tool`() =
        runTest {
            McpIntegrationTestHelper.withTestApplication { client, _ ->
                DeviceFamilyAssertions.assertCategoriesListed(client, R.string.mcp_tools_category_device_status)
            }
        }

    @Test
    fun `get_memory_status returns the memory of the phone`() =
        runTest {
            val deps = McpIntegrationTestHelper.createMockDependencies()
            val status = deps.families.deviceStatus.status
            coEvery { status.memory() } returns
                MemoryStatus(
                    totalBytes = TOTAL,
                    availableBytes = AVAILABLE,
                    lowMemoryThresholdBytes = THRESHOLD,
                    lowMemory = false,
                    advertisedBytes = null,
                )

            McpIntegrationTestHelper.withTestApplication(deps) { client, _ ->
                val result = client.callTool(name = "android_get_memory_status", arguments = emptyMap())

                assertNotEquals(true, result.isError)
                val text = result.content.joinToString("\n") { (it as TextContent).text }
                assertTrue(text.contains("\"total_bytes\":$TOTAL"), text)
                assertTrue(text.contains("\"available_bytes\":$AVAILABLE"), text)
                assertTrue(text.contains("\"low_memory\":false"), text)
            }
        }

    @Test
    fun `a disabled device status tool is not listed and its call fails`() =
        runTest {
            DeviceFamilyAssertions.assertDisabledToolRefused("get_memory_status", emptyMap())
        }

    private companion object {
        const val TOTAL = 12_000_000_000L
        const val AVAILABLE = 4_000_000_000L
        const val THRESHOLD = 500_000_000L
    }
}
