package com.danielealbano.androidremotecontrolmcp.integration

import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.services.reminders.NextAlarm
import io.mockk.every
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Reminders and scheduling tools Integration Tests")
class RemindersToolsIntegrationTest {
    @BeforeEach
    fun setUp() {
        McpIntegrationTestHelper.mockAndroidLog()
    }

    @AfterEach
    fun tearDown() {
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    @Test
    fun `listTools lists every reminders and scheduling tool`() =
        runTest {
            McpIntegrationTestHelper.withTestApplication { client, _ ->
                DeviceFamilyAssertions.assertCategoriesListed(client, R.string.mcp_tools_category_reminders)
            }
        }

    @Test
    fun `get_next_alarm returns the next alarm clock of the phone`() =
        runTest {
            val deps = McpIntegrationTestHelper.createMockDependencies()
            every { deps.families.clockApp.nextAlarm() } returns
                NextAlarm(DeviceFamilyMocks.NOW_MS + IN_ONE_HOUR_MS, CLOCK_APP)

            McpIntegrationTestHelper.withTestApplication(deps) { client, _ ->
                val result = client.callTool(name = "android_get_next_alarm", arguments = emptyMap())

                assertNotEquals(true, result.isError)
                val text = result.content.joinToString("\n") { (it as TextContent).text }
                assertTrue(text.contains("\"in_seconds\":3600"), text)
                assertTrue(text.contains("\"set_by_package\":\"$CLOCK_APP\""), text)
            }
        }

    @Test
    fun `a disabled reminders tool is not listed and its call fails`() =
        runTest {
            DeviceFamilyAssertions.assertDisabledToolRefused("get_next_alarm", emptyMap())
        }

    private companion object {
        const val CLOCK_APP = "com.google.android.deskclock"
        const val IN_ONE_HOUR_MS = 3_600_000L
    }
}
