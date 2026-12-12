package com.danielealbano.androidremotecontrolmcp.integration

import com.danielealbano.androidremotecontrolmcp.mcp.tools.ALL_TOOL_CATEGORIES
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/**
 * Guards that Settings, MCP Tools lists exactly the tools the server registers: a registered tool missing from the
 * list could not be turned off, and a listed tool that is not registered would be a switch that does nothing.
 */
@DisplayName("Tool catalog Integration Tests")
class ToolCatalogIntegrationTest {
    @BeforeEach
    fun setUp() {
        McpIntegrationTestHelper.mockAndroidLog()
    }

    @AfterEach
    fun tearDown() {
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    @Test
    fun `every registered tool is listed in Settings, MCP Tools, and every listed tool is registered`() =
        runTest {
            McpIntegrationTestHelper.withTestApplication { client, _ ->
                val tools = client.listTools().tools
                val registered = tools.map { it.name.removePrefix("android_") }.toSet()
                val listed = ALL_TOOL_CATEGORIES.flatMap { category -> category.tools.map { it.toolName } }.toSet()

                assertEquals(emptySet<String>(), registered - listed, "registered but not in Settings, MCP Tools")
                assertEquals(emptySet<String>(), listed - registered, "in Settings, MCP Tools but not registered")
            }
        }

    @Test
    fun `no tool is listed twice in Settings, MCP Tools`() {
        val names = ALL_TOOL_CATEGORIES.flatMap { category -> category.tools.map { it.toolName } }

        assertEquals(emptyMap<String, Int>(), names.groupingBy { it }.eachCount().filterValues { it > 1 })
    }

    @Test
    fun `the device tool families add their tools to the 93 core tools`() {
        val names = ALL_TOOL_CATEGORIES.flatMap { category -> category.tools.map { it.toolName } }.toSet()

        assertEquals(DEVICE_FAMILY_TOOL_NAMES, DEVICE_FAMILY_TOOL_NAMES intersect names)
        assertEquals(CORE_TOOL_COUNT + DEVICE_FAMILY_TOOL_NAMES.size, names.size)
    }

    private companion object {
        const val CORE_TOOL_COUNT = 93
    }
}
