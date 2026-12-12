package com.danielealbano.androidremotecontrolmcp.integration

import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.services.accounts.DeviceAccount
import io.mockk.coEvery
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Accounts and health tools Integration Tests")
class AccountsHealthToolsIntegrationTest {
    @BeforeEach
    fun setUp() {
        McpIntegrationTestHelper.mockAndroidLog()
    }

    @AfterEach
    fun tearDown() {
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    @Test
    fun `listTools lists every accounts and health tool`() =
        runTest {
            McpIntegrationTestHelper.withTestApplication { client, _ ->
                DeviceFamilyAssertions.assertCategoriesListed(client, R.string.mcp_tools_category_accounts_health)
            }
        }

    @Test
    fun `list_accounts returns the accounts Android lets the app see`() =
        runTest {
            val deps = McpIntegrationTestHelper.createMockDependencies()
            coEvery { deps.families.accountsReader.visibleAccounts() } returns
                listOf(DeviceAccount(type = GOOGLE, name = "work"))

            McpIntegrationTestHelper.withTestApplication(deps) { client, _ ->
                val result = client.callTool(name = "android_list_accounts", arguments = emptyMap())

                assertNotEquals(true, result.isError)
                val text = result.content.joinToString("\n") { (it as TextContent).text }
                assertTrue(text.contains(GOOGLE), text)
                assertTrue(text.contains("work"), text)
            }
        }

    @Test
    fun `include_hidden is absent from the list_accounts schema when disabled`() =
        runTest {
            val perms = ToolPermissionsConfig(disabledParams = mapOf("list_accounts" to setOf("include_hidden")))

            McpIntegrationTestHelper.withTestApplication(perms = perms) { client, _ ->
                val tool = client.listTools().tools.single { it.name == "android_list_accounts" }

                assertFalse(tool.inputSchema.properties?.containsKey("include_hidden") == true)
            }
        }

    @Test
    fun `a disabled accounts and health tool is not listed and its call fails`() =
        runTest {
            DeviceFamilyAssertions.assertDisabledToolRefused("list_accounts", emptyMap())
        }

    private companion object {
        const val GOOGLE = "com.google"
    }
}
