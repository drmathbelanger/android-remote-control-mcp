package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.CallContact
import com.danielealbano.androidremotecontrolmcp.data.model.CallParty
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.telephony.BlockOutcome
import com.danielealbano.androidremotecontrolmcp.services.telephony.BlockedNumberRow
import com.danielealbano.androidremotecontrolmcp.services.telephony.blockedNumbersDeniedMessage
import io.mockk.coEvery
import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Blocked number tools")
class BlockedNumberToolsTest {
    private fun invalid(error: Throwable?) = assertInstanceOf(McpToolException.InvalidParams::class.java, error).message

    @Test
    fun `list pages the rows with their contact and the warning`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.blockedNumbers.list(3, 4) } returns
                listOf(
                    BlockedNumberRow(9L, "555-0100", "+15555550100"),
                    BlockedNumberRow(10L, "555-0101", null),
                    BlockedNumberRow(11L, "555-0102", null),
                )
            coEvery { tools.resolver.resolve(any(), any()) } answers {
                firstArg<List<String?>>().map { CallParty(it, if (it == "555-0100") CallContact(42L, "Ann") else null) }
            }

            val arguments =
                buildJsonObject {
                    put("limit", 2)
                    put("offset", 4)
                }
            val result = tools.call(TelephonyToolNames.LIST_BLOCKED, arguments)

            assertEquals(McpToolUtils.UNTRUSTED_CONTENT_WARNING, firstLineOf(result))
            assertEquals(
                """{"blocked_numbers":[{"blocked_id":9,"number":"555-0100","e164_number":"+15555550100",""" +
                    """"contact":{"contact_id":42,"display_name":"Ann"}},{"blocked_id":10,"number":"555-0101",""" +
                    """"e164_number":null,"contact":null}],"offset":4,"has_more":true}""",
                jsonOf(result).toString(),
            )
        }

    @Test
    fun `list validates paging and passes the refusal`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            assertEquals(
                "limit: must be 1 to 200",
                invalid(tools.failure(TelephonyToolNames.LIST_BLOCKED, buildJsonObject { put("limit", 0) })),
            )
            assertEquals(
                "offset: must be 0 or more",
                invalid(tools.failure(TelephonyToolNames.LIST_BLOCKED, buildJsonObject { put("offset", -1) })),
            )
            val message = blockedNumbersDeniedMessage("com.example")
            coEvery { tools.blockedNumbers.list(any(), any()) } throws McpToolException.PermissionDenied(message)
            val error = tools.failure(TelephonyToolNames.LIST_BLOCKED, buildJsonObject { })
            val denied = assertInstanceOf(McpToolException.PermissionDenied::class.java, error)
            assertEquals(message, denied.message)
            assertTrue(message.contains("adb shell appops set com.example WRITE_SMS allow"))
        }

    @Test
    fun `block returns the row and whether it was already blocked`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.blockedNumbers.block("+15555550100") } returns BlockOutcome(12L, alreadyBlocked = false)
            coEvery { tools.blockedNumbers.block("555-0100") } returns BlockOutcome(null, alreadyBlocked = true)

            val first = tools.call(TelephonyToolNames.BLOCK, buildJsonObject { put("number", "+15555550100") })
            val again = tools.call(TelephonyToolNames.BLOCK, buildJsonObject { put("number", "555-0100") })

            assertEquals("""{"blocked_id":12,"already_blocked":false}""", firstLineOf(first))
            assertEquals("""{"blocked_id":null,"already_blocked":true}""", firstLineOf(again))
            assertEquals(
                "number: must not be blank",
                invalid(tools.failure(TelephonyToolNames.BLOCK, buildJsonObject { put("number", "") })),
            )
            assertEquals("number: required", invalid(tools.failure(TelephonyToolNames.BLOCK, buildJsonObject { })))
        }

    @Test
    fun `unblock takes exactly one of number and blocked_id`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.blockedNumbers.unblockNumber("+15555550100") } returns 2
            coEvery { tools.blockedNumbers.unblockId(12L) } returns 0

            val byNumber = tools.call(TelephonyToolNames.UNBLOCK, buildJsonObject { put("number", "+15555550100") })
            val byId = tools.call(TelephonyToolNames.UNBLOCK, buildJsonObject { put("blocked_id", 12) })

            assertEquals("""{"unblocked":2}""", firstLineOf(byNumber))
            assertEquals("""{"unblocked":0}""", firstLineOf(byId))
            val rule = "number: give exactly one of number and blocked_id"
            val both =
                buildJsonObject {
                    put("number", "+15555550100")
                    put("blocked_id", 12)
                }
            assertEquals(rule, invalid(tools.failure(TelephonyToolNames.UNBLOCK, both)))
            assertEquals(rule, invalid(tools.failure(TelephonyToolNames.UNBLOCK, buildJsonObject { })))
            assertEquals(
                "blocked_id: expected an integer greater than 0",
                invalid(tools.failure(TelephonyToolNames.UNBLOCK, buildJsonObject { put("blocked_id", 0) })),
            )
            coVerify(exactly = 1) { tools.blockedNumbers.unblockNumber(any()) }
            coVerify(exactly = 1) { tools.blockedNumbers.unblockId(any()) }
        }

    @Test
    fun `block and unblock need a phone number by its shape`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.blockedNumbers.block(any()) } returns BlockOutcome(1L, alreadyBlocked = false)
            coEvery { tools.blockedNumbers.unblockNumber(any()) } returns 1
            val rule =
                "number: expected a phone number of 3 to 15 digits, + allowed first, with spaces, dashes, dots or " +
                    "parentheses"
            listOf("abcdef", "12", "1".repeat(16), "1+5555550100", "555*0100", "555#", "+1 555 0100 x12").forEach {
                val number = buildJsonObject { put("number", it) }
                assertEquals(rule, invalid(tools.failure(TelephonyToolNames.BLOCK, number)), it)
                assertEquals(rule, invalid(tools.failure(TelephonyToolNames.UNBLOCK, number)), it)
            }
            coVerify(exactly = 0) { tools.blockedNumbers.block(any()) }
            coVerify(exactly = 0) { tools.blockedNumbers.unblockNumber(any()) }

            listOf("+1 (555) 555-0100", "555.555.0100", "911", "+" + "1".repeat(15)).forEach {
                val number = buildJsonObject { put("number", it) }
                tools.call(TelephonyToolNames.BLOCK, number)
                tools.call(TelephonyToolNames.UNBLOCK, number)
                coVerify { tools.blockedNumbers.block(it) }
                coVerify { tools.blockedNumbers.unblockNumber(it) }
            }
        }
}
