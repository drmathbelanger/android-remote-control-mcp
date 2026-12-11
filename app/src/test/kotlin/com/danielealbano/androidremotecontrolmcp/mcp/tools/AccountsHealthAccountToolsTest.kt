package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.accounts.DeviceAccount
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import io.mockk.coEvery
import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

private const val ANN = "ann@example.com"

private val DUMP =
    """
    User UserInfo{0:Owner:c13}:
      Accounts: 2
        Account {name=$ANN, type=com.google}
        Account {name=Ann Lee, type=org.telegram.messenger}
    User UserInfo{10:Work:1030}:
      Accounts: 1
        Account {name=ann@work.example, type=com.google}
    """.trimIndent()

@DisplayName("list_accounts")
class AccountsHealthAccountToolsTest {
    private val withHidden = buildJsonObject { put("include_hidden", true) }

    private fun handler(
        tools: AccountsHealthToolFixture,
        includeHiddenEnabled: Boolean = true,
    ) = ListAccountsHandler(tools.context, includeHiddenEnabled)

    @Test
    fun `lists the visible accounts without the elevated shell`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            coEvery { tools.accounts.visibleAccounts() } returns listOf(DeviceAccount("com.google", ANN))

            val result = handler(tools).execute(buildJsonObject { })

            assertEquals(McpToolUtils.UNTRUSTED_CONTENT_WARNING, firstLineOf(result))
            val json = jsonOf(result)
            val account = json["accounts"]!!.jsonArray.single().jsonObject
            assertEquals(JsonPrimitive(ANN), account["name"])
            assertEquals(JsonPrimitive("com.google"), account["type"])
            assertEquals(JsonPrimitive(true), account["visible_to_app"])
            assertEquals(JsonNull, account["user_id"])
            assertEquals(JsonPrimitive(false), json["hidden_accounts_included"])
            coVerify(exactly = 0) { tools.elevated.run(any(), any()) }
        }

    @Test
    fun `include_hidden adds every account of the dump`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            coEvery { tools.accounts.visibleAccounts() } returns
                listOf(DeviceAccount("com.google", ANN), DeviceAccount("com.example.local", "Phone"))
            coEvery { tools.elevated.run("dumpsys account", any()) } returns ElevatedCommandResult(0, DUMP, true)

            val json = jsonOf(handler(tools).execute(withHidden))

            val fields = listOf("name", "visible_to_app", "user_id")
            val rows = json["accounts"]!!.jsonArray.map { it.jsonObject }
            assertEquals(
                listOf(
                    listOf(ANN, "true", "0"),
                    listOf("Ann Lee", "false", "0"),
                    listOf("ann@work.example", "false", "10"),
                    listOf("Phone", "true", "null"),
                ),
                rows.map { row -> fields.map { (row[it] as JsonPrimitive).content } },
            )
            assertEquals(JsonPrimitive(true), json["hidden_accounts_included"])
            assertEquals(JsonPrimitive(true), json["elevated_output_truncated"])
        }

    @Test
    fun `a disabled include_hidden is ignored`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            coEvery { tools.accounts.visibleAccounts() } returns emptyList()

            val json = jsonOf(handler(tools, includeHiddenEnabled = false).execute(withHidden))

            assertEquals(JsonPrimitive(false), json["hidden_accounts_included"])
            coVerify(exactly = 0) { tools.elevated.run(any(), any()) }
        }

    @Test
    fun `validation and failures`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            coEvery { tools.accounts.visibleAccounts() } returns emptyList()

            val notBooleanArguments = buildJsonObject { put("include_hidden", "yes") }
            val notBoolean = toolFailure { handler(tools).execute(notBooleanArguments) }
            assertEquals(
                "include_hidden: expected a boolean",
                assertInstanceOf(McpToolException.InvalidParams::class.java, notBoolean).message,
            )

            coEvery { tools.elevated.run(any(), any()) } returns ElevatedCommandResult(1, "Can't find service", false)
            val failed = toolFailure { handler(tools).execute(withHidden) }
            assertEquals(
                "'dumpsys account' failed with exit code 1: Can't find service",
                assertInstanceOf(McpToolException.ActionFailed::class.java, failed).message,
            )

            val privacyOn = AccountsHealthToolFixture(privacyEnabled = true)
            coEvery { privacyOn.accounts.visibleAccounts() } returns emptyList()
            coEvery { privacyOn.elevated.run(any(), any()) } returns ElevatedCommandResult(1, ANN, false)
            val hidden = toolFailure { handler(privacyOn).execute(withHidden) }
            assertEquals("'dumpsys account' failed with exit code 1", hidden?.message)

            coEvery { tools.elevated.run(any(), any()) } throws McpToolException.PermissionDenied("Refused")
            val refused = toolFailure { handler(tools).execute(withHidden) }
            assertInstanceOf(McpToolException.PermissionDenied::class.java, refused)

            coEvery { tools.accounts.visibleAccounts() } throws SecurityException("no")
            val denied = toolFailure { handler(tools).execute(buildJsonObject { }) }
            assertEquals(
                "Android refused the account list to this app",
                assertInstanceOf(McpToolException.PermissionDenied::class.java, denied).message,
            )
            assertNull(denied?.cause)
        }

    @Test
    fun `account names use the privacy gate only with Privacy Mode on`() =
        runTest {
            listOf(false, true).forEach { privacyEnabled ->
                val tools = AccountsHealthToolFixture(privacyEnabled)
                coEvery { tools.accounts.visibleAccounts() } returns listOf(DeviceAccount("com.google", ANN))

                handler(tools).execute(buildJsonObject { })

                coVerify(exactly = if (privacyEnabled) 1 else 0) { tools.gate.fields(any()) }
                coVerify(exactly = 0) { tools.gate.texts(any()) }
            }
        }

    @Test
    fun `the description names include_hidden only when it is enabled`() {
        val tools = AccountsHealthToolFixture()
        val enabled = AccountsHealthRegistrationProbe.register { handler(tools).register(it, PREFIX) }
        val disabled = AccountsHealthRegistrationProbe.register { handler(tools, false).register(it, PREFIX) }

        assertEquals(listOf("${PREFIX}list_accounts"), enabled.names)
        val enabledDescription = enabled.descriptions.single()
        val disabledDescription = disabled.descriptions.single()
        val disabledProperties = disabled.schemas.single().properties
        assertEquals(true, enabledDescription.contains("include_hidden"))
        assertFalse(disabledDescription.contains("include_hidden"))
        assertFalse(disabledProperties?.containsKey("include_hidden") == true)
    }
}
