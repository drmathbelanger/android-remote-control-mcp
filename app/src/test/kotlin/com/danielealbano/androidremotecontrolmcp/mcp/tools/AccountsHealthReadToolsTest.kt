package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.health.HealthConnectFailure
import com.danielealbano.androidremotecontrolmcp.services.health.HealthDayTotals
import com.danielealbano.androidremotecontrolmcp.services.health.HealthMetricValue
import com.danielealbano.androidremotecontrolmcp.services.health.HealthReadQuery
import com.danielealbano.androidremotecontrolmcp.services.health.HealthRecordData
import com.danielealbano.androidremotecontrolmcp.services.health.HealthRecordPage
import com.danielealbano.androidremotecontrolmcp.services.health.HealthRecordType
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate

private val NOW: Instant = Instant.parse("2026-12-11T15:00:00Z")
private val TODAY: LocalDate = LocalDate.parse("2026-12-11")

private val SLEEP_RECORD =
    HealthRecordData(
        id = "r1",
        source = "com.example.sleep",
        times = mapOf("start_time" to "2026-12-10T23:00-05:00", "end_time" to "2026-12-11T07:00-05:00"),
        values = buildJsonObject { put("stage_count", 0) },
        texts = mapOf("title" to "Night", "notes" to null),
    )

private fun arguments(vararg pairs: Pair<String, Any>): JsonObject =
    buildJsonObject {
        pairs.forEach { (key, value) ->
            when (value) {
                is String -> put(key, value)
                is Number -> put(key, value)
                is Boolean -> put(key, value)
                else -> error("unsupported $value")
            }
        }
    }

private val STEPS = arguments("type" to "steps")

private suspend fun AccountsHealthToolFixture.read(values: JsonObject) =
    ReadHealthRecordsHandler(context).execute(values)

private suspend fun AccountsHealthToolFixture.aggregate(values: JsonObject) =
    AggregateHealthDataHandler(context).execute(values)

@DisplayName("read_health_records and aggregate_health_data")
class AccountsHealthReadToolsTest {
    @Test
    fun `read uses the defaults and returns the page`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            coEvery { tools.health.readRecords(any()) } returns HealthRecordPage(listOf(SLEEP_RECORD), 42L)

            val result = ReadHealthRecordsHandler(tools.context).execute(arguments("type" to "sleep"))

            coVerify {
                tools.health.readRecords(
                    HealthReadQuery(HealthRecordType.SLEEP, NOW.minusSeconds(SECONDS_PER_WEEK), NOW, 50, null, false),
                )
            }
            assertEquals(McpToolUtils.UNTRUSTED_CONTENT_WARNING, firstLineOf(result))
            val json = jsonOf(result)
            assertEquals(JsonPrimitive("sleep"), json["type"])
            assertEquals(JsonPrimitive("42"), json["next_page_token"])
            val record = json["records"]!!.jsonArray.single().jsonObject
            assertEquals(JsonPrimitive("r1"), record["id"])
            assertEquals(JsonPrimitive("com.example.sleep"), record["source"])
            assertEquals(JsonPrimitive("2026-12-10T23:00-05:00"), record["start_time"])
            assertEquals(JsonPrimitive(0), record["stage_count"])
            assertEquals(JsonPrimitive("Night"), record["title"])
            assertEquals(JsonNull, record["notes"])
        }

    @Test
    fun `read passes every argument`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            coEvery { tools.health.readRecords(any()) } returns HealthRecordPage(emptyList(), null)

            val json =
                jsonOf(
                    ReadHealthRecordsHandler(tools.context).execute(
                        arguments(
                            "type" to "heart_rate",
                            "start_time" to "2026-12-01T00:00:00-05:00",
                            "end_time" to "2026-12-02T00:00:00-05:00",
                            "limit" to 1000,
                            "page_token" to "123",
                            "ascending" to true,
                        ),
                    ),
                )

            val start = Instant.parse("2026-12-01T05:00:00Z")
            val end = Instant.parse("2026-12-02T05:00:00Z")
            coVerify {
                tools.health.readRecords(HealthReadQuery(HealthRecordType.HEART_RATE, start, end, 1000, 123L, true))
            }
            assertEquals(JsonNull, json["next_page_token"])
        }

    @Test
    fun `read refuses invalid arguments before touching Health Connect`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            val invalid =
                listOf(
                    arguments() to "type: required",
                    arguments("type" to "mood") to "type: expected one of ${AccountsHealthArguments.TYPE_KEYS}",
                    arguments("type" to "steps", "start_time" to "yesterday") to
                        "start_time: expected an ISO-8601 date-time with offset",
                    arguments("type" to "steps", "start_time" to "2026-12-11T15:00:00Z") to
                        "end_time: must be after start_time",
                    arguments("type" to "steps", "limit" to 0) to "limit: must be 1 to 1000",
                    arguments("type" to "steps", "limit" to 1001) to "limit: must be 1 to 1000",
                    arguments("type" to "steps", "page_token" to "-1") to
                        "page_token: expected the next_page_token of a previous page",
                    arguments("type" to "steps", "ascending" to "true") to "ascending: expected a boolean",
                )
            invalid.forEach { (values, message) ->
                val error = healthToolFailure { tools.read(values) }
                assertEquals(message, assertInstanceOf(McpToolException.InvalidParams::class.java, error).message)
            }
            coVerify(exactly = 0) { tools.health.readRecords(any()) }
        }

    @Test
    fun `read refuses a missing permission with the adb command`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            every { tools.health.isGranted(HealthRecordType.STEPS.permission) } returns false

            val error = healthToolFailure { tools.read(STEPS) }

            assertEquals(
                "Health Connect permission android.permission.health.READ_STEPS is not granted: grant it with " +
                    "android_open_health_permissions, or with " +
                    "'adb shell pm grant $HEALTH_TEST_PACKAGE android.permission.health.READ_STEPS'",
                assertInstanceOf(McpToolException.PermissionDenied::class.java, error).message,
            )
            coVerify(exactly = 0) { tools.health.readRecords(any()) }
        }

    @Test
    fun `Health Connect failures become tool errors without a cause`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            val failures =
                listOf(
                    HealthConnectFailure.PermissionDenied() to McpToolException.PermissionDenied::class.java,
                    HealthConnectFailure.RateLimited() to McpToolException.ActionFailed::class.java,
                    HealthConnectFailure.TimedOut() to McpToolException.Timeout::class.java,
                    HealthConnectFailure.Failed(CODE_IO) to McpToolException.ActionFailed::class.java,
                    HealthConnectFailure.NotAvailable() to McpToolException.ActionFailed::class.java,
                )
            failures.forEach { (failure, expected) ->
                coEvery { tools.health.readRecords(any()) } throws failure

                val error = healthToolFailure { tools.read(STEPS) }

                assertInstanceOf(expected, error)
                assertNull(error?.cause)
            }
            coEvery { tools.health.readRecords(any()) } throws HealthConnectFailure.Failed(CODE_IO)
            val failed = healthToolFailure { tools.read(STEPS) }
            assertEquals("Health Connect failed with error code 5", failed?.message)
        }

    @Test
    fun `read refuses an unavailable Health Connect`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            every { tools.health.isAvailable() } returns false

            val error = healthToolFailure { tools.read(STEPS) }

            assertEquals(
                "Health Connect is not available on this phone",
                assertInstanceOf(McpToolException.ActionFailed::class.java, error).message,
            )
        }

    @Test
    fun `record texts use the privacy gate only with Privacy Mode on`() =
        runTest {
            listOf(false, true).forEach { privacyEnabled ->
                val tools = AccountsHealthToolFixture(privacyEnabled)
                coEvery { tools.health.readRecords(any()) } returns HealthRecordPage(listOf(SLEEP_RECORD), null)

                ReadHealthRecordsHandler(tools.context).execute(arguments("type" to "sleep"))

                coVerify(exactly = if (privacyEnabled) 1 else 0) { tools.gate.texts(any()) }
                coVerify(exactly = 0) { tools.gate.fields(any()) }
            }
        }

    @Test
    fun `aggregate groups the last 7 days by day by default`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            val firstDay = TODAY.minusDays(6)
            coEvery { tools.health.aggregateByDay(HealthRecordType.STEPS, firstDay, TODAY) } returns
                listOf(HealthDayTotals(TODAY, listOf(HealthMetricValue("steps_total", 8000L))))

            val result = AggregateHealthDataHandler(tools.context).execute(arguments("type" to "steps"))

            assertEquals(McpToolUtils.UNTRUSTED_CONTENT_WARNING, firstLineOf(result))
            val json = jsonOf(result)
            assertEquals(JsonPrimitive("2026-12-05"), json["start_date"])
            assertEquals(JsonPrimitive("2026-12-11"), json["end_date"])
            assertEquals(JsonPrimitive("America/Toronto"), json["time_zone"])
            assertEquals(JsonPrimitive("day"), json["group_by"])
            val day = json["days"]!!.jsonArray.single().jsonObject
            assertEquals(JsonPrimitive("2026-12-11"), day["date"])
            assertEquals(JsonPrimitive(8000L), day["steps_total"])
        }

    @Test
    fun `aggregate over the whole period`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            val first = LocalDate.parse("2026-11-01")
            val last = LocalDate.parse("2026-11-30")
            coEvery { tools.health.aggregate(HealthRecordType.HEART_RATE, first, last) } returns
                listOf(HealthMetricValue("bpm_avg", 61L), HealthMetricValue("bpm_max", null))

            val json =
                jsonOf(
                    AggregateHealthDataHandler(tools.context).execute(
                        arguments(
                            "type" to "heart_rate",
                            "start_date" to "2026-11-01",
                            "end_date" to "2026-11-30",
                            "group_by" to "none",
                        ),
                    ),
                )

            val totals = json["totals"]!!.jsonObject
            assertEquals(JsonPrimitive(61L), totals["bpm_avg"])
            assertEquals(JsonNull, totals["bpm_max"])
            coVerify(exactly = 0) { tools.health.aggregateByDay(any(), any(), any()) }
        }

    @Test
    fun `aggregate refuses invalid arguments, missing permissions and failures`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            val notAggregated =
                "type: Health Connect does not aggregate oxygen_saturation: read its records with " +
                    "android_read_health_records"
            val invalid =
                listOf(
                    arguments("type" to "oxygen_saturation") to notAggregated,
                    arguments("type" to "steps", "end_date" to "11/12/2026") to
                        "end_date: expected a date as YYYY-MM-DD",
                    arguments("type" to "steps", "start_date" to "2026-12-12") to
                        "end_date: must not be before start_date",
                    arguments("type" to "steps", "start_date" to "2025-12-10") to
                        "start_date: the period must be at most 366 days",
                    arguments("type" to "steps", "group_by" to "week") to "group_by: expected day|none",
                )
            invalid.forEach { (values, message) ->
                val error = healthToolFailure { tools.aggregate(values) }
                assertEquals(message, assertInstanceOf(McpToolException.InvalidParams::class.java, error).message)
            }

            every { tools.health.isGranted(HealthRecordType.STEPS.permission) } returns false
            val denied = healthToolFailure { tools.aggregate(STEPS) }
            assertInstanceOf(McpToolException.PermissionDenied::class.java, denied)

            every { tools.health.isGranted(any()) } returns true
            coEvery { tools.health.aggregateByDay(any(), any(), any()) } throws HealthConnectFailure.RateLimited()
            val limited = healthToolFailure { tools.aggregate(STEPS) }
            assertEquals(
                "Health Connect's rate limit was reached: retry in a few minutes",
                assertInstanceOf(McpToolException.ActionFailed::class.java, limited).message,
            )
        }

    private companion object {
        const val SECONDS_PER_WEEK = 7L * 24 * 60 * 60
        const val CODE_IO = 5
    }
}
