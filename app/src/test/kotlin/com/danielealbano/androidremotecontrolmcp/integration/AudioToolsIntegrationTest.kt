package com.danielealbano.androidremotecontrolmcp.integration

import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.services.audio.DndMode
import com.danielealbano.androidremotecontrolmcp.services.audio.DndState
import io.mockk.every
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Audio and media tools Integration Tests")
class AudioToolsIntegrationTest {
    @BeforeEach
    fun setUp() {
        McpIntegrationTestHelper.mockAndroidLog()
    }

    @AfterEach
    fun tearDown() {
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    @Test
    fun `listTools lists every audio and media tool`() =
        runTest {
            McpIntegrationTestHelper.withTestApplication { client, _ ->
                DeviceFamilyAssertions.assertCategoriesListed(client, R.string.mcp_tools_category_audio)
            }
        }

    @Test
    fun `get_do_not_disturb returns the Do Not Disturb mode and whether the app may change it`() =
        runTest {
            val deps = McpIntegrationTestHelper.createMockDependencies()
            val controller = deps.families.audio.audioController
            every { controller.dndState() } returns
                DndState(mode = DndMode.PRIORITY, accessGranted = false)

            McpIntegrationTestHelper.withTestApplication(deps) { client, _ ->
                val result = client.callTool(name = "android_get_do_not_disturb", arguments = emptyMap())

                assertNotEquals(true, result.isError)
                assertEquals(
                    """{"mode":"priority","access_granted":false}""",
                    (result.content[0] as TextContent).text,
                )
            }
        }

    @Test
    fun `a disabled audio tool is not listed and its call fails`() =
        runTest {
            DeviceFamilyAssertions.assertDisabledToolRefused("get_do_not_disturb", emptyMap())
        }
}
