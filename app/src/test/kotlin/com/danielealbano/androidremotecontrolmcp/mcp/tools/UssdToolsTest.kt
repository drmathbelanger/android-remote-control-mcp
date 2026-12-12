package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.telephony.TelephonyManager
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.telephony.UssdReply
import io.mockk.coEvery
import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("USSD tool")
class UssdToolsTest {
    private fun ussd(
        code: String,
        key: String = code,
        extra: Map<String, JsonElement> = emptyMap(),
    ): JsonObject =
        JsonObject(
            buildJsonObject {
                put("idempotency_key", key)
                put("code", code)
                put("confirm", true)
            } + extra,
        )

    @Test
    fun `returns the answer as untrusted text`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.ussdSender.send("*100#", null) } returns UssdReply.Answer("Balance: 12.30")

            val result = tools.call(TelephonyToolNames.SEND_USSD, ussd("*100#"))

            assertEquals(McpToolUtils.UNTRUSTED_CONTENT_WARNING, firstLineOf(result))
            assertEquals("Balance: 12.30", jsonOf(result)["response"]?.jsonPrimitive?.content)
        }

    @Test
    fun `sends on the SIM of account_id`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.ussdSender.send("*123*1#", 3) } returns UssdReply.Answer("ok")

            tools.call(TelephonyToolNames.SEND_USSD, ussd("*123*1#", extra = mapOf("account_id" to JsonPrimitive(3))))

            coVerify { tools.ussdSender.send("*123*1#", 3) }
            val unknownSim = ussd("*1#", extra = mapOf("account_id" to JsonPrimitive(8)))
            val unknown = tools.failure(TelephonyToolNames.SEND_USSD, unknownSim)
            val notFound = assertInstanceOf(McpToolException.ActionFailed::class.java, unknown)
            assertEquals("account_id not found", notFound.message)
        }

    @Test
    fun `refuses malformed codes and supplementary service codes`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            val malformed = "code: expected a USSD code: * or # first, # last, only digits, * and #"
            val supplementary =
                "code: supplementary service codes (call forwarding, barring, waiting, caller id, password, PIN and " +
                    "PUK) are refused: change those settings in the phone app"
            listOf(
                "100#" to malformed,
                "*100" to malformed,
                "*10a#" to malformed,
                "*" + "1".repeat(63) + "#" to malformed,
                "**21*15555550100#" to supplementary,
                "*#21#" to supplementary,
                "##002#" to supplementary,
                "*33*0000#" to supplementary,
                "#31#" to supplementary,
                "**04*1234*5678*5678#" to supplementary,
                "**22*15555550100*20#" to supplementary,
                "*156*15555550100#" to supplementary,
                "*157#" to supplementary,
            ).forEach { (code, message) ->
                val error = tools.failure(TelephonyToolNames.SEND_USSD, ussd(code))
                assertEquals(message, assertInstanceOf(McpToolException.InvalidParams::class.java, error).message)
            }
            coVerify(exactly = 0) { tools.ussdSender.send(any(), any()) }
        }

    @Test
    fun `accepts ordinary codes whose digits only start like a service code`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.ussdSender.send(any(), any()) } returns UssdReply.Answer("ok")

            listOf("*100#", "*3310#", "#1234#", "*#06#", "*21000#").forEach { code ->
                tools.call(TelephonyToolNames.SEND_USSD, ussd(code))
                coVerify { tools.ussdSender.send(code, null) }
            }
        }

    @Test
    fun `needs confirm`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            val arguments = JsonObject(ussd("*100#").filterKeys { it != "confirm" })

            val error = tools.failure(TelephonyToolNames.SEND_USSD, arguments)

            assertEquals(
                "confirm: must be true, set ONLY after the user explicitly asked for this",
                assertInstanceOf(McpToolException.InvalidParams::class.java, error).message,
            )
        }

    @Test
    fun `maps failures and records them so a retry never sends again`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.ussdSender.send("*1#", null) } returns
                UssdReply.Failed(TelephonyManager.USSD_RETURN_FAILURE)
            coEvery { tools.ussdSender.send("*2#", null) } returns
                UssdReply.Failed(TelephonyManager.USSD_ERROR_SERVICE_UNAVAIL)
            coEvery { tools.ussdSender.send("*3#", null) } returns UssdReply.Failed(-7)
            coEvery { tools.ussdSender.send("*4#", null) } returns UssdReply.TimedOut

            listOf(
                "*1#" to
                    "The USSD request failed: the network did not complete it, or Android refused it (for example " +
                    "another request in progress, or a carrier that does not allow USSD from apps)",
                "*2#" to "The phone's telephony service is unavailable: the USSD request was not sent",
                "*3#" to "Android refused the USSD request (code -7)",
                "*4#" to "No USSD answer within 30 s: the network may still have processed the request",
            ).forEach { (code, message) ->
                repeat(2) {
                    val error = tools.failure(TelephonyToolNames.SEND_USSD, ussd(code))
                    assertEquals(message, assertInstanceOf(McpToolException.ActionFailed::class.java, error).message)
                }
                coVerify(exactly = 1) { tools.ussdSender.send(code, null) }
            }
        }

    @Test
    fun `records a Privacy Mode failure after sending`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.ussdSender.send("*100#", null) } returns UssdReply.Answer("Balance: 12.30")
            coEvery { tools.gate.text(any(), "ussd_response") } throws
                McpToolException.PrivacyModeUnavailable("Privacy Mode is unavailable")

            repeat(2) {
                val error = tools.failure(TelephonyToolNames.SEND_USSD, ussd("*100#"))
                assertInstanceOf(McpToolException.PrivacyModeUnavailable::class.java, error)
            }
            coVerify(exactly = 1) { tools.ussdSender.send("*100#", null) }
        }

    @Test
    fun `passes a missing permission through`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.ussdSender.send(any(), any()) } throws McpToolException.PermissionDenied("CALL_PHONE")

            val error = tools.failure(TelephonyToolNames.SEND_USSD, ussd("*100#"))

            assertInstanceOf(McpToolException.PermissionDenied::class.java, error)
        }
}
