package com.danielealbano.androidremotecontrolmcp.integration

import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.services.telephony.CallAudioSnapshot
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

@DisplayName("Advanced calls tools Integration Tests")
class TelephonyToolsIntegrationTest {
    @BeforeEach
    fun setUp() {
        McpIntegrationTestHelper.mockAndroidLog()
    }

    @AfterEach
    fun tearDown() {
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    @Test
    fun `listTools lists every advanced calls tool`() =
        runTest {
            McpIntegrationTestHelper.withTestApplication { client, _ ->
                DeviceFamilyAssertions.assertCategoriesListed(client, R.string.mcp_tools_category_calls_advanced)
            }
        }

    @Test
    fun `get_call_audio_state returns the call audio outside a call`() =
        runTest {
            val deps = McpIntegrationTestHelper.createMockDependencies()
            coEvery { deps.families.inCallAudio.snapshot() } returns
                CallAudioSnapshot(
                    mode = MODE_NORMAL,
                    microphoneMuted = false,
                    communicationDevice = null,
                    availableDevices = emptyList(),
                )
            every { deps.families.callCompanion.isConnected() } returns false

            McpIntegrationTestHelper.withTestApplication(deps) { client, _ ->
                val result = client.callTool(name = "android_get_call_audio_state", arguments = emptyMap())

                assertNotEquals(true, result.isError)
                val text = result.content.joinToString("\n") { (it as TextContent).text }
                assertTrue(text.contains("\"mode\":\"normal\""), text)
                assertTrue(text.contains("\"in_call\":false"), text)
                assertTrue(text.contains("\"companion_connected\":false"), text)
            }
        }

    @Test
    fun `a disabled advanced calls tool is not listed and its call fails`() =
        runTest {
            DeviceFamilyAssertions.assertDisabledToolRefused("get_call_audio_state", emptyMap())
        }

    private companion object {
        // AudioManager.MODE_NORMAL
        const val MODE_NORMAL = 0
    }
}
