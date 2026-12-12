package com.danielealbano.androidremotecontrolmcp.integration

import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsAppStatus
import io.mockk.coEvery
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("SMS and MMS tools Integration Tests")
class SmsToolsIntegrationTest {
    @BeforeEach
    fun setUp() {
        McpIntegrationTestHelper.mockAndroidLog()
    }

    @AfterEach
    fun tearDown() {
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    @Test
    fun `listTools lists every SMS and MMS tool`() =
        runTest {
            McpIntegrationTestHelper.withTestApplication { client, _ ->
                DeviceFamilyAssertions.assertCategoriesListed(client, R.string.mcp_tools_category_sms)
            }
        }

    @Test
    fun `get_sms_app_status returns the default SMS app and what this app can do`() =
        runTest {
            val deps = McpIntegrationTestHelper.createMockDependencies()
            coEvery { deps.families.smsRepository.status() } returns
                Result.success(
                    SmsAppStatus(
                        defaultSmsPackage = MESSAGES,
                        isDefault = false,
                        roleAvailable = true,
                        permissions = mapOf("READ_SMS" to true, "SEND_SMS" to false),
                        sims = null,
                    ),
                )

            McpIntegrationTestHelper.withTestApplication(deps) { client, _ ->
                val result = client.callTool(name = "android_get_sms_app_status", arguments = emptyMap())

                assertNotEquals(true, result.isError)
                val text = (result.content[0] as TextContent).text
                assertTrue(text.contains("\"default_sms_package\":\"$MESSAGES\""), text)
                assertTrue(text.contains("\"is_default\":false"), text)
            }
        }

    @Test
    fun `a disabled SMS tool is not listed and its call fails`() =
        runTest {
            DeviceFamilyAssertions.assertDisabledToolRefused("get_sms_app_status", emptyMap())
        }

    private companion object {
        const val MESSAGES = "com.google.android.apps.messaging"
    }
}
