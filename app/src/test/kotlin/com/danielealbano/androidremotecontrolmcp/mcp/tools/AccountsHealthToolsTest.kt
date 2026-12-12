package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("registerAccountsHealthTools")
class AccountsHealthToolsTest {
    private val allTools =
        listOf(
            "list_accounts",
            "get_health_connect_status",
            "list_health_record_types",
            "read_health_records",
            "aggregate_health_data",
            "open_health_permissions",
        )

    private fun registered(perms: ToolPermissionsConfig): RegisteredTools {
        val tools = AccountsHealthToolFixture()
        return AccountsHealthRegistrationProbe.register { registrar ->
            registerAccountsHealthTools(registrar, tools.context.deps, tools.context.privacy, PREFIX, perms)
        }
    }

    @Test
    fun `registers the six tools with the prefix`() {
        assertEquals(allTools.map { "$PREFIX$it" }, registered(ToolPermissionsConfig()).names)
    }

    @Test
    fun `a disabled tool is not registered`() {
        val names = registered(ToolPermissionsConfig(disabledTools = setOf("read_health_records"))).names

        assertEquals(allTools.size - 1, names.size)
        assertFalse("${PREFIX}read_health_records" in names)
    }

    @Test
    fun `a disabled include_hidden leaves it out of list_accounts`() {
        val enabled = registered(ToolPermissionsConfig())
        val disabled =
            registered(ToolPermissionsConfig(disabledParams = mapOf("list_accounts" to setOf("include_hidden"))))

        val enabledProperties = enabled.schemas.first().properties
        val disabledProperties = disabled.schemas.first().properties
        assertTrue(enabledProperties?.containsKey("include_hidden") == true)
        assertFalse(disabledProperties?.containsKey("include_hidden") == true)
    }

    @Test
    fun `read and aggregate require a type`() {
        val schemas = registered(ToolPermissionsConfig()).schemas

        assertEquals(listOf("type"), schemas[allTools.indexOf("read_health_records")].required)
        assertEquals(listOf("type"), schemas[allTools.indexOf("aggregate_health_data")].required)
    }
}
