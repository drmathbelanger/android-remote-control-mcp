package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.net.Uri
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.sms.MmsFilter
import com.danielealbano.androidremotecontrolmcp.services.sms.MmsMessage
import com.danielealbano.androidremotecontrolmcp.services.sms.MmsPage
import com.danielealbano.androidremotecontrolmcp.services.sms.MmsPart
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsAppStatus
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsBox
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsError
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsFilter
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsMessage
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsPage
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsSim
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsThread
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsThreadPage
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime

private const val NUMBER = "+15555550100"
private val SMS = SmsMessage(7, 3, 1, NUMBER, 1_700_000_000_000, null, false, -1, 1, "Your code is 1234")
private val MMS =
    MmsMessage(
        mmsId = 9,
        threadId = 3,
        boxCode = 2,
        dateMillis = 1_700_000_000_000,
        dateSentMillis = null,
        read = true,
        subscriptionId = null,
        from = null,
        to = listOf(NUMBER),
        subject = "Hi",
        parts = listOf(MmsPart(11, "text/plain", "text.txt", "Look"), MmsPart(12, "image/jpeg", "a.jpg", null)),
    )

@DisplayName("SMS read tools")
class SmsReadToolsTest {
    private fun arguments(build: JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject(build)

    @Test
    fun `search_sms filters and validation`() =
        runTest {
            val tools = SmsToolFixture(this)
            coEvery { tools.repository.searchSms(any(), any(), any()) } returns
                Result.success(SmsPage(emptyList(), 0, false))
            tools.call(SmsToolNames.SEARCH_SMS, arguments { })
            coVerify { tools.repository.searchSms(SmsFilter(), 50, 0) }
            val from = "2026-12-01T10:00:00Z"
            tools.call(
                SmsToolNames.SEARCH_SMS,
                arguments {
                    put("number", "613 555 0100")
                    put("text", "code")
                    put("box", "inbox")
                    put("from", from)
                    put("unread_only", true)
                    put("thread_id", 3)
                    put("limit", 200)
                    put("offset", 4)
                },
            )
            val millis = OffsetDateTime.parse(from).toInstant().toEpochMilli()
            val expected = SmsFilter("613 555 0100", "code", SmsBox.INBOX, millis, null, true, 3)
            coVerify { tools.repository.searchSms(expected, 200, 4) }
            listOf(
                arguments { put("limit", 0) } to "limit: must be 1 to 200",
                arguments { put("offset", -1) } to "offset: must be 0 or more",
                arguments { put("box", "spam") } to "box: expected one of inbox|sent|draft|outbox|failed|queued",
                arguments { put("number", " ") } to "number: must not be blank",
                arguments { put("text", "") } to "text: must not be empty",
                arguments { put("thread_id", 0) } to "thread_id: expected an integer greater than 0",
                arguments { put("from", "2026-12-01") } to "from: expected an ISO-8601 date-time with offset",
                arguments {
                    put("from", from)
                    put("to", from)
                } to "to: must be after from",
            ).forEach { (values, message) ->
                val error = tools.failure(SmsToolNames.SEARCH_SMS, values)
                assertEquals(message, assertInstanceOf(McpToolException.InvalidParams::class.java, error).message)
            }
            coVerify(exactly = 2) { tools.repository.searchSms(any(), any(), any()) }
        }

    @Test
    fun `sms results carry the warning`() =
        runTest {
            val tools = SmsToolFixture(this)
            coEvery { tools.repository.searchSms(any(), any(), any()) } returns
                Result.success(SmsPage(listOf(SMS), 0, true))
            coEvery { tools.repository.sms(7) } returns Result.success(SMS)
            val expected =
                """{"sms_id":7,"thread_id":3,"box":"inbox","number":"+15555550100","contact":null,""" +
                    """"date":"2023-11-14T22:13:20Z","date_sent":null,"read":false,"status":"none",""" +
                    """"subscription_id":1,"body":"Your code is 1234"}"""
            val page = tools.call(SmsToolNames.SEARCH_SMS, arguments { })
            assertEquals(McpToolUtils.UNTRUSTED_CONTENT_WARNING, firstLineOf(page))
            assertEquals("""{"messages":[$expected],"offset":0,"has_more":true}""", jsonOf(page).toString())
            val one = tools.call(SmsToolNames.GET_SMS, arguments { put("sms_id", 7) })
            assertEquals(McpToolUtils.UNTRUSTED_CONTENT_WARNING, firstLineOf(one))
            assertEquals(expected, jsonOf(one).toString())
            assertEquals(
                "sms_id: required",
                tools.failure(SmsToolNames.GET_SMS, arguments { })?.message,
            )
        }

    @Test
    fun `list_sms_threads pages and participants`() =
        runTest {
            val tools = SmsToolFixture(this)
            val thread = SmsThread(3, 1_700_000_000_000, 4, 1, "Hello", listOf(NUMBER), false)
            coEvery { tools.repository.threads(20, 0) } returns Result.success(SmsThreadPage(listOf(thread), 0, false))
            val result = tools.call(SmsToolNames.LIST_THREADS, arguments { })
            assertEquals(McpToolUtils.UNTRUSTED_CONTENT_WARNING, firstLineOf(result))
            assertEquals(
                """{"threads":[{"thread_id":3,"date":"2023-11-14T22:13:20Z","message_count":4,"unread_count":1,""" +
                    """"snippet":"Hello","participants":[{"number":"+15555550100","contact":null}],""" +
                    """"has_attachment":false}],"offset":0,"has_more":false}""",
                jsonOf(result).toString(),
            )
            val error = tools.failure(SmsToolNames.LIST_THREADS, arguments { put("limit", 101) })
            assertEquals("limit: must be 1 to 100", error?.message)
        }

    @Test
    fun `search_mms and get_mms with saved parts`() =
        runTest {
            val tools = SmsToolFixture(this)
            coEvery { tools.repository.searchMms(any(), any(), any()) } returns
                Result.success(MmsPage(listOf(MMS), 0, false))
            coEvery { tools.repository.mms(9) } returns Result.success(MMS)
            val target = mockk<Uri>()
            coEvery { tools.files.createFileUri("loc", "in/mms_9_12.jpg", "image/jpeg") } returns target
            coEvery { tools.repository.copyPart(12, target) } returns Result.success(2048)
            val page = tools.call(SmsToolNames.SEARCH_MMS, arguments { put("box", "sent") })
            coVerify { tools.repository.searchMms(MmsFilter(box = SmsBox.SENT), 20, 0) }
            assertEquals(McpToolUtils.UNTRUSTED_CONTENT_WARNING, firstLineOf(page))
            val message = jsonOf(page)["messages"].toString()
            assertEquals(true, message.contains(""""from":null,"to":[{"number":"+15555550100","contact":null}]"""))
            assertEquals(true, message.contains(""""subject":"Hi","text":"Look""""))
            val saved =
                tools.call(
                    SmsToolNames.GET_MMS,
                    arguments {
                        put("mms_id", 9)
                        put("location_id", "loc")
                        put("directory", "/in/")
                    },
                )
            assertEquals(
                true,
                jsonOf(saved).toString().contains(
                    """{"part_id":12,"content_type":"image/jpeg","name":"a.jpg","saved_path":"in/mms_9_12.jpg",""" +
                        """"size_bytes":2048}""",
                ),
            )
            val error =
                tools.failure(
                    SmsToolNames.GET_MMS,
                    arguments {
                        put("mms_id", 9)
                        put("directory", "x")
                    },
                )
            assertEquals("directory: needs location_id", error?.message)
            val box = tools.failure(SmsToolNames.SEARCH_MMS, arguments { put("box", "queued") })
            assertEquals("box: expected one of inbox|sent|draft|outbox|failed", box?.message)
        }

    @Test
    fun `get_sms_app_status`() =
        runTest {
            val tools = SmsToolFixture(this)
            val sims = listOf(SmsSim(1, 0, "Home", "Carrier", true))
            val permissions = mapOf("READ_SMS" to true, "SEND_SMS" to false)
            coEvery { tools.repository.status() } returns
                Result.success(SmsAppStatus("com.google.android.apps.messaging", false, true, permissions, sims))
            val result = tools.call(SmsToolNames.APP_STATUS, arguments { })
            assertEquals(McpToolUtils.UNTRUSTED_CONTENT_WARNING, firstLineOf(result))
            assertEquals(
                """{"default_sms_package":"com.google.android.apps.messaging","is_default":false,""" +
                    """"role_available":true,"permissions":{"READ_SMS":true,"SEND_SMS":false},"can":{"read":true,""" +
                    """"send":false,"wait_for_sms":false,"list_sims":false,"contact_names":false,""" +
                    """"mark_read_and_delete":false},"sims":[{"subscription_id":1,"sim_slot":0,""" +
                    """"display_name":"Home","carrier_name":"Carrier","default_for_sms":true}]}""",
                jsonOf(result).toString(),
            )
        }

    @Test
    fun `errors map without a cause`() =
        runTest {
            val tools = SmsToolFixture(this)
            val denial =
                "READ_SMS is not granted: allow it in Android Settings, Apps, Android Remote Control MCP, " +
                    "Permissions, or run adb shell pm grant app.id android.permission.READ_SMS"
            listOf(
                SmsError.PermissionDenied("READ_SMS", "app.id") to denial,
                SmsError.NotFound() to "No message has this id",
                SmsError.Unreadable(IllegalStateException("x")) to "The SMS provider could not be read",
                SmsError.Refused(IllegalStateException("x")) to "Android refused the SMS action",
            ).forEach { (smsError, message) ->
                coEvery { tools.repository.sms(1) } returns Result.failure(smsError)
                val error = tools.failure(SmsToolNames.GET_SMS, arguments { put("sms_id", 1) })
                assertEquals(message, error?.message)
                assertNull(error?.cause)
            }
            coEvery { tools.repository.sms(1) } returns Result.failure(SmsError.PermissionDenied("READ_SMS", "a"))
            val denied = tools.failure(SmsToolNames.GET_SMS, arguments { put("sms_id", 1) })
            assertInstanceOf(McpToolException.PermissionDenied::class.java, denied)
            assertEquals(12, tools.names.size)
        }
}
