package com.danielealbano.androidremotecontrolmcp.services.health

import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.LocalDate

/** One page of records to read: [type] between [start] (inclusive) and [end] (exclusive). */
data class HealthReadQuery(
    val type: HealthRecordType,
    val start: Instant,
    val end: Instant,
    val pageSize: Int,
    val pageToken: Long?,
    val ascending: Boolean,
)

/**
 * One record: its Health Connect id, the package of the app that wrote it ([source]), its times as ISO-8601 strings
 * with their offset (`time`, or `start_time` and `end_time`), its measured [values] and its free [texts] (titles and
 * notes), which Privacy Mode treats.
 */
data class HealthRecordData(
    val id: String,
    val source: String,
    val times: Map<String, String>,
    val values: JsonObject,
    val texts: Map<String, String?> = emptyMap(),
)

/** A page of records; [nextPageToken] is null on the last page. */
data class HealthRecordPage(
    val records: List<HealthRecordData>,
    val nextPageToken: Long?,
)

/** One aggregated metric, null when Health Connect has no data for it. */
data class HealthMetricValue(
    val key: String,
    val value: Number?,
)

/** The metrics of one calendar day of the phone. */
data class HealthDayTotals(
    val date: LocalDate,
    val values: List<HealthMetricValue>,
)

/**
 * Health Connect as the framework exposes it from Android 14 (API 34). Reads and aggregations throw
 * [HealthConnectFailure].
 */
interface HealthConnectGateway {
    /** The API level of the phone. */
    val sdkInt: Int

    /** This app's package name, for the adb commands the errors name. */
    val packageName: String

    /** Whether Health Connect can be used: Android 14 or later, with its system service present. */
    fun isAvailable(): Boolean

    /** Whether this app holds the runtime permission [permission]. */
    fun isGranted(permission: String): Boolean

    suspend fun readRecords(query: HealthReadQuery): HealthRecordPage

    /** The metrics of [type] over the phone's calendar days [firstDay] to [lastDay], both included. */
    suspend fun aggregate(
        type: HealthRecordType,
        firstDay: LocalDate,
        lastDay: LocalDate,
    ): List<HealthMetricValue>

    /** The metrics of [type] for each calendar day of the phone from [firstDay] to [lastDay], both included. */
    suspend fun aggregateByDay(
        type: HealthRecordType,
        firstDay: LocalDate,
        lastDay: LocalDate,
    ): List<HealthDayTotals>

    /**
     * Opens the first [HealthScreen] Android starts for this app and returns it; null when none answers. Throws
     * [HealthConnectFailure.ScreenRefused] when Android refused every screen that exists.
     */
    fun openPermissionScreen(): HealthScreen?
}
