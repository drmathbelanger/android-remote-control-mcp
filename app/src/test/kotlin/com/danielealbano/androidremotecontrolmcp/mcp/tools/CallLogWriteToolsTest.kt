package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.provider.CallLog.Calls
import com.danielealbano.androidremotecontrolmcp.data.model.CallLogEntry
import com.danielealbano.androidremotecontrolmcp.data.model.CallLogFilter
import com.danielealbano.androidremotecontrolmcp.data.model.CallLogPage
import com.danielealbano.androidremotecontrolmcp.data.model.CallType
import com.danielealbano.androidremotecontrolmcp.data.model.PlaceholderFormat
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.privacy.PiiCategory
import com.danielealbano.androidremotecontrolmcp.services.calls.CallsError
import com.danielealbano.androidremotecontrolmcp.services.telephony.NewCallLogRow
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

private const val CONFIRM_DELETE_MESSAGE =
    "confirm: must be true, set ONLY after the user explicitly asked for this"

@DisplayName("Call log write tools")
class CallLogWriteToolsTest {
    private fun add(
        key: String = "k1",
        extra: Map<String, JsonElement> = emptyMap(),
    ): JsonObject =
        JsonObject(
            buildJsonObject {
                put("idempotency_key", key)
                put("number", "+15555550100")
                put("type", "missed")
            } + extra,
        )

    private fun invalidMessage(error: Throwable?): String? =
        assertInstanceOf(McpToolException.InvalidParams::class.java, error).message

    @Test
    fun `add writes the row and returns its id`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            val row = slot<NewCallLogRow>()
            coEvery { tools.callLogWriter.insert(capture(row)) } returns 41L

            val extra =
                mapOf(
                    "date" to JsonPrimitive("2026-11-30T09:12:44Z"),
                    "duration_seconds" to JsonPrimitive(65),
                    "account_id" to JsonPrimitive(3),
                    "read" to JsonPrimitive(false),
                )
            val result = tools.call(TelephonyToolNames.ADD_LOG_ENTRY, add(extra = extra))

            assertEquals(41L, jsonOf(result)["call_id"].toString().toLong())
            assertEquals(
                NewCallLogRow(
                    number = "+15555550100",
                    typeCode = Calls.MISSED_TYPE,
                    dateMillis = 1_796_029_964_000L,
                    durationSeconds = 65L,
                    read = false,
                    handleId = TEST_SIM.handleId,
                    handleComponent = TEST_SIM.handleComponent,
                ),
                row.captured,
            )
        }

    @Test
    fun `add defaults to now, read, no SIM`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            val row = slot<NewCallLogRow>()
            coEvery { tools.callLogWriter.insert(capture(row)) } returns 1L
            val before = System.currentTimeMillis()

            tools.call(TelephonyToolNames.ADD_LOG_ENTRY, add())

            assertTrue(row.captured.dateMillis >= before)
            assertTrue(row.captured.read)
            assertEquals(0L, row.captured.durationSeconds)
            assertEquals(null, row.captured.handleId)
        }

    @Test
    fun `add validates its arguments`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            listOf(
                add("a1", mapOf("number" to JsonPrimitive(" "))) to "number: must not be blank",
                add("a2", mapOf("number" to JsonPrimitive("1".repeat(65)))) to "number: must be at most 64 characters",
                add("a3", mapOf("type" to JsonPrimitive("voicemail"))) to
                    "type: expected one of incoming|outgoing|missed|rejected|blocked|answered_elsewhere",
                add("a4", mapOf("date" to JsonPrimitive("yesterday"))) to
                    "date: expected an ISO-8601 date-time with offset",
                add("a5", mapOf("duration_seconds" to JsonPrimitive(-1))) to "duration_seconds: must be 0 to 86400",
                add("a6", mapOf("account_id" to JsonPrimitive(0))) to "account_id: expected an integer greater than 0",
                add("a7", mapOf("read" to JsonPrimitive("yes"))) to "read: expected a boolean",
            ).forEach { (arguments, message) ->
                assertEquals(message, invalidMessage(tools.failure(TelephonyToolNames.ADD_LOG_ENTRY, arguments)))
            }
            val noType = JsonObject(add("a8").filterKeys { it != "type" })
            assertEquals("type: required", invalidMessage(tools.failure(TelephonyToolNames.ADD_LOG_ENTRY, noType)))
            coVerify(exactly = 0) { tools.callLogWriter.insert(any()) }
        }

    @Test
    fun `add refuses an unknown SIM and passes the writer's refusal`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            val unknownSim = add("u1", mapOf("account_id" to JsonPrimitive(9)))
            val unknown = tools.failure(TelephonyToolNames.ADD_LOG_ENTRY, unknownSim)
            val notFound = assertInstanceOf(McpToolException.ActionFailed::class.java, unknown)
            assertEquals("account_id not found", notFound.message)

            coEvery { tools.callLogWriter.insert(any()) } throws McpToolException.PermissionDenied("WRITE_CALL_LOG")
            val denied = tools.failure(TelephonyToolNames.ADD_LOG_ENTRY, add("u2"))
            assertInstanceOf(McpToolException.PermissionDenied::class.java, denied)
        }

    @Test
    fun `add is keyed and resolves placeholders`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            val row = slot<NewCallLogRow>()
            coEvery { tools.callLogWriter.insert(capture(row)) } returns 7L
            val phone =
                tools.pseudonyms.placeholderFor("+15555550101", PiiCategory.PHONE_NUMBERS, PlaceholderFormat.HASHED)
            val arguments = add("same", mapOf("number" to JsonPrimitive(phone)))

            val first = tools.call(TelephonyToolNames.ADD_LOG_ENTRY, arguments)
            val second = tools.call(TelephonyToolNames.ADD_LOG_ENTRY, arguments)

            assertEquals("+15555550101", row.captured.number)
            assertEquals(firstLineOf(first), firstLineOf(second))
            coVerify(exactly = 1) { tools.callLogWriter.insert(any()) }
        }

    @Test
    fun `delete by ids needs confirm and deletes them`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.callLogWriter.delete(listOf(4L, 5L)) } returns 2
            val ids =
                buildJsonObject {
                    putJsonArray("call_ids") {
                        add(4)
                        add(5)
                        add(5)
                    }
                }

            val refused = tools.failure(TelephonyToolNames.DELETE_LOG_ENTRIES, ids)
            assertEquals(CONFIRM_DELETE_MESSAGE, invalidMessage(refused))

            val result = tools.call(TelephonyToolNames.DELETE_LOG_ENTRIES, JsonObject(ids + confirmed()))
            assertEquals("""{"deleted":2,"has_more":false}""", firstLineOf(result))
        }

    @Test
    fun `delete refuses no mode, both modes and bad filters`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            val both =
                buildJsonObject {
                    putJsonArray("call_ids") { add(1) }
                    put("number", "+15555550100")
                }
            listOf(
                buildJsonObject { } to
                    "call_ids: give call_ids, or a filter with at least one of number, types, from and to " +
                    "(nothing is deleted by default)",
                both to "call_ids: give either call_ids or a filter (number, types, from, to), not both",
                buildJsonObject { putJsonArray("call_ids") { } } to "call_ids: must hold 1 to 1000 ids",
                buildJsonObject { putJsonArray("types") { } } to "types: must not be empty",
                buildJsonObject { putJsonArray("types") { add("voicemail") } } to
                    "types[0]: expected one of incoming|outgoing|missed|rejected|blocked|answered_elsewhere",
                buildJsonObject {
                    put("from", "2026-11-30T10:00:00Z")
                    put("to", "2026-11-30T09:00:00Z")
                } to "to: must be after from",
            ).forEach { (arguments, message) ->
                val error = tools.failure(TelephonyToolNames.DELETE_LOG_ENTRIES, JsonObject(arguments + confirmed()))
                assertEquals(message, invalidMessage(error))
            }
            coVerify(exactly = 0) { tools.callLogWriter.delete(any()) }
        }

    @Test
    fun `delete by filter collects every matching page`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            val filter = slot<CallLogFilter>()
            coEvery { tools.manager.searchCallLog(capture(filter), 200, 0) } returns
                Result.success(CallLogPage((1L..200L).map(::entry), 0, true))
            coEvery { tools.manager.searchCallLog(any(), 200, 200) } returns
                Result.success(CallLogPage(listOf(entry(201L)), 200, false))
            coEvery { tools.callLogWriter.delete(any()) } returns 201

            val arguments =
                buildJsonObject {
                    put("number", "+15555550100")
                    putJsonArray("types") { add("missed") }
                    put("from", "2026-11-01T00:00:00Z")
                }
            val result = tools.call(TelephonyToolNames.DELETE_LOG_ENTRIES, JsonObject(arguments + confirmed()))

            assertEquals("""{"deleted":201,"has_more":false}""", firstLineOf(result))
            assertEquals("+15555550100", filter.captured.number)
            assertEquals(setOf(CallType.MISSED), filter.captured.types)
            coVerify { tools.callLogWriter.delete((1L..201L).toList()) }
        }

    @Test
    fun `delete by filter stops at 1000 and reports more`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.manager.searchCallLog(any(), 200, any()) } answers {
                val offset = thirdArg<Int>()
                Result.success(CallLogPage((1L..200L).map { entry(offset + it) }, offset, true))
            }
            coEvery { tools.callLogWriter.delete(any()) } answers { firstArg<List<Long>>().size }

            val arguments = buildJsonObject { putJsonArray("types") { add("outgoing") } }
            val result = tools.call(TelephonyToolNames.DELETE_LOG_ENTRIES, JsonObject(arguments + confirmed()))

            assertEquals("""{"deleted":1000,"has_more":true}""", firstLineOf(result))
            coVerify(exactly = 5) { tools.manager.searchCallLog(any(), 200, any()) }
        }

    @Test
    fun `delete by filter with no match deletes nothing`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.manager.searchCallLog(any(), any(), any()) } returns
                Result.success(CallLogPage(emptyList(), 0, false))

            val arguments = buildJsonObject { put("number", "+15555550100") }
            val result = tools.call(TelephonyToolNames.DELETE_LOG_ENTRIES, JsonObject(arguments + confirmed()))

            assertEquals("""{"deleted":0,"has_more":false}""", firstLineOf(result))
            coVerify(exactly = 0) { tools.callLogWriter.delete(any()) }
        }

    @Test
    fun `delete by filter maps an unreadable call log`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.manager.searchCallLog(any(), any(), any()) } returns
                Result.failure(CallsError.CallLogUnreadable(null))

            val arguments = buildJsonObject { put("number", "+15555550100") }
            val error = tools.failure(TelephonyToolNames.DELETE_LOG_ENTRIES, JsonObject(arguments + confirmed()))

            val failed = assertInstanceOf(McpToolException.ActionFailed::class.java, error)
            assertEquals("The call log could not be read", failed.message)
        }

    private fun confirmed(): Map<String, JsonElement> = mapOf("confirm" to JsonPrimitive(true))

    private fun entry(id: Long) = CallLogEntry(id, "+15555550100", CallType.MISSED, 0L, 0L, null)
}
