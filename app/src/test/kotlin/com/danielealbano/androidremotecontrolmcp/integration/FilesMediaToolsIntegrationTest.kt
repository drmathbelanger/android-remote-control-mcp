package com.danielealbano.androidremotecontrolmcp.integration

import com.danielealbano.androidremotecontrolmcp.R
import io.mockk.every
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Storage and media tools Integration Tests")
class FilesMediaToolsIntegrationTest {
    @BeforeEach
    fun setUp() {
        McpIntegrationTestHelper.mockAndroidLog()
    }

    @AfterEach
    fun tearDown() {
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    @Test
    fun `listTools lists every storage and media tool`() =
        runTest {
            McpIntegrationTestHelper.withTestApplication { client, _ ->
                DeviceFamilyAssertions.assertCategoriesListed(client, R.string.mcp_tools_category_storage_media)
            }
        }

    @Test
    fun `get_all_files_access_status tells whether all files access is granted and how to grant it`() =
        runTest {
            val deps = McpIntegrationTestHelper.createMockDependencies()
            val access = deps.families.filesMedia.storageAccess
            every { access.packageName } returns PACKAGE
            every { access.isAllFilesAccessGranted() } returns false
            every { access.volumes() } returns emptyList()

            McpIntegrationTestHelper.withTestApplication(deps) { client, _ ->
                val result = client.callTool(name = "android_get_all_files_access_status", arguments = emptyMap())

                assertNotEquals(true, result.isError)
                val text = result.content.joinToString("\n") { (it as TextContent).text }
                assertTrue(text.contains("\"granted\":false"), text)
                assertTrue(text.contains("adb shell appops set $PACKAGE MANAGE_EXTERNAL_STORAGE allow"), text)
            }
        }

    @Test
    fun `a disabled storage and media tool is not listed and its call fails`() =
        runTest {
            DeviceFamilyAssertions.assertDisabledToolRefused("get_all_files_access_status", emptyMap())
        }

    private companion object {
        const val PACKAGE = "com.example.arc"
    }
}
