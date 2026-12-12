package com.danielealbano.androidremotecontrolmcp.integration

import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.services.assistant.AssistantTarget
import com.danielealbano.androidremotecontrolmcp.services.intents.SendIntentRequest
import com.danielealbano.androidremotecontrolmcp.services.keys.KeyCodeInfo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Keys, input methods and automation tools Integration Tests")
class KeysAutomationToolsIntegrationTest {
    @BeforeEach
    fun setUp() {
        McpIntegrationTestHelper.mockAndroidLog()
    }

    @AfterEach
    fun tearDown() {
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    @Test
    fun `listTools lists every keys, input methods and automation tool`() =
        runTest {
            McpIntegrationTestHelper.withTestApplication { client, _ ->
                DeviceFamilyAssertions.assertCategoriesListed(
                    client,
                    R.string.mcp_tools_category_keys_input,
                    R.string.mcp_tools_category_automation,
                )
            }
        }

    @Test
    fun `list_key_codes returns the keys matching the filter`() =
        runTest {
            val deps = McpIntegrationTestHelper.createMockDependencies()
            val catalog = deps.families.keysAutomation.keyCodeCatalog
            every { catalog.all() } returns
                listOf(
                    KeyCodeInfo("KEYCODE_HOME", HOME, mediaSessionKey = false),
                    KeyCodeInfo("KEYCODE_VOLUME_UP", VOLUME_UP, mediaSessionKey = false),
                )

            McpIntegrationTestHelper.withTestApplication(deps) { client, _ ->
                val result = client.callTool(name = "android_list_key_codes", arguments = mapOf("filter" to "volume"))

                assertNotEquals(true, result.isError)
                val text = (result.content[0] as TextContent).text
                assertTrue(text.contains("\"KEYCODE_VOLUME_UP\":$VOLUME_UP"), text)
                assertFalse(text.contains("KEYCODE_HOME"), text)
            }
        }

    @Test
    fun `start_voice_assistant starts the assistant app Android would reach`() =
        runTest {
            val deps = McpIntegrationTestHelper.createMockDependencies()
            val keys = deps.families.keysAutomation
            every { keys.assistantResolver.resolve(ASSIST) } returns AssistantTarget.Direct(ASSISTANT_APP)
            coEvery { keys.intentDispatcher.sendIntent(any()) } returns Result.success(Unit)

            McpIntegrationTestHelper.withTestApplication(deps) { client, _ ->
                val result = client.callTool(name = "android_start_voice_assistant", arguments = emptyMap())

                assertNotEquals(true, result.isError)
                assertEquals(
                    "Voice assistant started (assist): $ASSISTANT_APP",
                    (result.content[0] as TextContent).text,
                )
                coVerify(exactly = 1) {
                    keys.intentDispatcher.sendIntent(
                        SendIntentRequest(type = "activity", action = ASSIST, packageName = ASSISTANT_APP),
                    )
                }
            }
        }

    @Test
    fun `a disabled keys tool is not listed and its call fails`() =
        runTest {
            DeviceFamilyAssertions.assertDisabledToolRefused("list_key_codes", emptyMap())
        }

    @Test
    fun `a disabled automation tool is not listed and its call fails`() =
        runTest {
            DeviceFamilyAssertions.assertDisabledToolRefused("start_voice_assistant", emptyMap())
        }

    private companion object {
        const val HOME = 3
        const val VOLUME_UP = 24
        const val ASSIST = "android.intent.action.ASSIST"
        const val ASSISTANT_APP = "com.google.android.googlequicksearchbox"
    }
}
