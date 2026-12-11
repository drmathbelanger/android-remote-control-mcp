package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.sms.IncomingSms
import com.danielealbano.androidremotecontrolmcp.services.sms.IncomingSmsFilter
import com.danielealbano.androidremotecontrolmcp.services.sms.MmsSendRequest
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsDelivery
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsError
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsSendRequest
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsSendResult
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsTable
import com.danielealbano.androidremotecontrolmcp.services.storage.FileBytesResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

private const val CONFIRM_REFUSAL = "confirm: must be true, set ONLY after the user explicitly asked for this"
private val SENT = SmsSendResult(1, listOf(SmsDelivery("+15555550100", "sent", 1, null, null)))

@DisplayName("SMS action tools")
class SmsActionToolsTest {
    private fun arguments(build: JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject(build)

    private fun send(
        to: List<String> = listOf("+1 555 555 0100"),
        key: String = "k1",
        build: JsonObjectBuilder.() -> Unit = { put("text", "Hello") },
    ): JsonObject =
        buildJsonObject {
            putJsonArray("to") { to.forEach { add(it) } }
            put("idempotency_key", key)
            put("confirm", true)
            build()
        }

    @Test
    fun `send_sms sends once per key and shows the numbers as given`() =
        runTest {
            val tools = SmsToolFixture(this)
            val request = slot<SmsSendRequest>()
            coEvery { tools.messaging.sendSms(capture(request), any()) } returns Result.success(SENT)
            val result = tools.call(SmsToolNames.SEND_SMS, send())
            tools.call(SmsToolNames.SEND_SMS, send())
            coVerify(exactly = 1) { tools.messaging.sendSms(any(), any()) }
            assertEquals(SmsSendRequest(listOf("+15555550100"), "Hello", null, 60_000), request.captured)
            assertEquals(
                """{"subscription_id":1,"results":[{"number":"+1 555 555 0100","status":"sent","parts":1}]}""",
                jsonOf(result).toString(),
            )
            assertTrue(!firstLineOf(result).startsWith("CAUTION"))
            tools.call(
                SmsToolNames.SEND_SMS,
                send(key = "k2") {
                    put("text", "Hi")
                    put("account_id", 2)
                    put("timeout_seconds", 5)
                },
            )
            assertEquals(SmsSendRequest(listOf("+15555550100"), "Hi", 2, 5_000), request.captured)
        }

    @Test
    fun `send_sms validation`() =
        runTest {
            val tools = SmsToolFixture(this)
            listOf(
                send(key = "v0") {
                    put("text", "Hello")
                    put("confirm", false)
                } to CONFIRM_REFUSAL,
                send(to = emptyList(), key = "v1") to "to: must hold 1 to 10 numbers",
                send(to = List(11) { "+1555555010$it" }, key = "v2") to "to: must hold 1 to 10 numbers",
                send(to = listOf("*123#"), key = "v3") to "to[0]: expected a phone number of 3 to 15 digits, + allowed",
                send(to = listOf("12"), key = "v4") to "to[0]: expected a phone number of 3 to 15 digits, + allowed",
                send(to = listOf("+15555550100", "+1 555 555 0100"), key = "v5") to "to[1]: duplicate number",
                send(key = "v6") { put("text", " ") } to "text: must be 1 to 5000 characters, not blank",
                send(key = "v7") { } to "text: required",
                send(key = "v8") {
                    put("text", "Hi")
                    put("timeout_seconds", 121)
                } to "timeout_seconds: must be 1 to 120",
                send(key = "") to "idempotency_key: must be 1 to 200 characters",
            ).forEach { (values, message) ->
                val error = tools.failure(SmsToolNames.SEND_SMS, values)
                assertEquals(message, assertInstanceOf(McpToolException.InvalidParams::class.java, error).message)
            }
            coVerify(exactly = 0) { tools.messaging.sendSms(any(), any()) }
        }

    @Test
    fun `send_sms errors`() =
        runTest {
            val tools = SmsToolFixture(this)
            val choice =
                "Several SIMs are active and none is the default for SMS: pass account_id (see " +
                    "android_get_sms_app_status)"
            listOf(
                SmsError.SimNotFound() to "account_id is not an active SIM: see android_get_sms_app_status",
                SmsError.NoSim() to "No active SIM can send messages",
                SmsError.SimChoiceNeeded() to choice,
            ).forEachIndexed { index, (smsError, message) ->
                coEvery { tools.messaging.sendSms(any(), any()) } returns Result.failure(smsError)
                val error = tools.failure(SmsToolNames.SEND_SMS, send(key = "e$index"))
                assertEquals(message, assertInstanceOf(McpToolException.ActionFailed::class.java, error).message)
                assertNull(error?.cause)
            }
        }

    @Test
    fun `wait_for_sms`() =
        runTest {
            val tools = SmsToolFixture(this)
            val filter = slot<IncomingSmsFilter>()
            coEvery { tools.messaging.waitForSms(capture(filter), 30_000) } returns
                Result.success(IncomingSms("+15555550100", "Code 4242", 1_700_000_000_000, 1))
            val result =
                tools.call(
                    SmsToolNames.WAIT_FOR_SMS,
                    arguments {
                        put("from", "555-0100")
                        put("pattern", "\\d{4}")
                        put("timeout_seconds", 30)
                    },
                )
            assertEquals(McpToolUtils.UNTRUSTED_CONTENT_WARNING, firstLineOf(result))
            assertEquals(
                """{"received":true,"message":{"number":"+15555550100","contact":null,"body":"Code 4242",""" +
                    """"date":"2023-11-14T22:13:20Z","subscription_id":1}}""",
                jsonOf(result).toString(),
            )
            assertEquals("555-0100", filter.captured.from)
            assertTrue(filter.captured.matches(IncomingSms("+1 555 555 0100", "it is 1234", 0, null)))
            coEvery { tools.messaging.waitForSms(any(), 60_000) } returns Result.success(null)
            val nothing = tools.call(SmsToolNames.WAIT_FOR_SMS, arguments { })
            assertEquals("""{"received":false}""", jsonOf(nothing).toString())
            listOf(
                arguments { put("pattern", "(") } to "pattern: not a valid regular expression",
                arguments { put("pattern", "") } to "pattern: must be 1 to 500 characters",
                arguments { put("timeout_seconds", 301) } to "timeout_seconds: must be 1 to 300",
                arguments { put("from", "") } to "from: must not be blank",
            ).forEach { (values, message) ->
                assertEquals(message, tools.failure(SmsToolNames.WAIT_FOR_SMS, values)?.message)
            }
        }

    @Test
    fun `send_mms reads its attachments`() =
        runTest {
            val tools = SmsToolFixture(this)
            val request = slot<MmsSendRequest>()
            coEvery { tools.messaging.sendMms(capture(request), any()) } returns Result.success(SENT)
            coEvery { tools.files.readFileBytes("loc", "a.jpg", any()) } returns
                FileBytesResult(byteArrayOf(1, 2), "image/jpeg", "a.jpg", 2)
            coEvery { tools.files.readFileBytes("loc", "a.pdf", any()) } returns
                FileBytesResult(byteArrayOf(1), "application/pdf", "a.pdf", 1)
            val attachment: (String) -> JsonObjectBuilder.() -> Unit = { path ->
                {
                    putJsonArray("attachments") {
                        addJsonObject {
                            put("location_id", "loc")
                            put("path", path)
                        }
                    }
                }
            }
            tools.call(SmsToolNames.SEND_MMS, send(build = attachment("a.jpg")))
            assertEquals(listOf("+15555550100"), request.captured.recipients)
            assertEquals("image/jpeg", request.captured.attachments.single().contentType)
            assertNull(request.captured.text)
            val pdf = tools.failure(SmsToolNames.SEND_MMS, send(key = "k2", build = attachment("a.pdf")))
            assertEquals("attachments[0]: expected an image, video, audio or vCard file", pdf?.message)
            val empty = tools.failure(SmsToolNames.SEND_MMS, send(key = "k3") { })
            assertEquals("text: required without attachments", empty?.message)
            coEvery { tools.messaging.sendMms(any(), any()) } returns Result.failure(SmsError.TooLarge(400, 300))
            val large = tools.failure(SmsToolNames.SEND_MMS, send(key = "k4"))
            assertEquals(
                "The MMS is 400 bytes, over the carrier limit of 300 bytes: send smaller or fewer attachments",
                large?.message,
            )
        }

    @Test
    fun `changes need confirm and the default SMS app`() =
        runTest {
            val tools = SmsToolFixture(this)
            coEvery { tools.repository.markRead(5) } returns Result.success(Unit)
            coEvery { tools.repository.delete(SmsTable.MMS, 6) } returns Result.success(Unit)
            coEvery { tools.repository.delete(SmsTable.SMS, 7) } returns
                Result.failure(SmsError.NotDefaultSmsApp("com.google.android.apps.messaging"))
            val read = tools.call(SmsToolNames.MARK_READ, arguments { put("sms_id", 5) })
            assertEquals("""{"status":"read"}""", jsonOf(read).toString())
            val deleted =
                tools.call(
                    SmsToolNames.DELETE_MMS,
                    arguments {
                        put("mms_id", 6)
                        put("confirm", true)
                    },
                )
            assertEquals("""{"status":"deleted"}""", jsonOf(deleted).toString())
            val unconfirmed = tools.failure(SmsToolNames.DELETE_SMS, arguments { put("sms_id", 7) })
            assertEquals(CONFIRM_REFUSAL, unconfirmed?.message)
            val refused =
                tools.failure(
                    SmsToolNames.DELETE_SMS,
                    arguments {
                        put("sms_id", 7)
                        put("confirm", true)
                    },
                )
            assertEquals(
                "Android lets only the default SMS app (now com.google.android.apps.messaging) mark messages read or " +
                    "delete them, and this app is not it: do it in that app",
                assertInstanceOf(McpToolException.ActionFailed::class.java, refused).message,
            )
        }
}
