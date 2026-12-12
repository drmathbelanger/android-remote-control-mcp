package com.danielealbano.androidremotecontrolmcp.services.health

import android.health.connect.HealthConnectManager
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.datatypes.InstantRecord
import android.health.connect.datatypes.IntervalRecord
import android.health.connect.datatypes.Record
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.serialization.json.JsonObject
import java.time.ZoneId

// The page token Health Connect returns after the last page
private const val NO_NEXT_PAGE = -1L

/** What one record holds besides its id, source and times: its measured values and its free texts. */
internal class RecordContent(
    val values: JsonObject,
    val texts: Map<String, String?> = emptyMap(),
)

/** Reads the records of one [HealthRecordType] from the framework's Health Connect (Android 14, API 34, and later). */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal object FrameworkHealthRecords {
    suspend fun read(
        manager: HealthConnectManager,
        query: HealthReadQuery,
        zone: ZoneId,
    ): HealthRecordPage = FrameworkRecordSpecs.of(query.type).read(manager, query, zone)
}

/** How to read and describe the records of one framework record class [recordClass]. */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal class RecordSpec<T : Record>(
    private val recordClass: Class<T>,
    private val describe: (record: T, zone: ZoneId) -> RecordContent,
) {
    suspend fun read(
        manager: HealthConnectManager,
        query: HealthReadQuery,
        zone: ZoneId,
    ): HealthRecordPage {
        val filter =
            TimeInstantRangeFilter
                .Builder()
                .setStartTime(query.start)
                .setEndTime(query.end)
                .build()
        val builder =
            ReadRecordsRequestUsingFilters
                .Builder(recordClass)
                .setTimeRangeFilter(filter)
                .setPageSize(query.pageSize)
        // Health Connect refuses an order with a page token: the token keeps the order of the first page
        val pageToken = query.pageToken
        if (pageToken != null) builder.setPageToken(pageToken) else builder.setAscending(query.ascending)
        val request = builder.build()
        val response =
            awaitHealthConnect<ReadRecordsResponse<T>> { executor, receiver ->
                manager.readRecords(request, executor, receiver)
            }
        return HealthRecordPage(
            response.records.map { dataOf(it, zone) },
            response.nextPageToken.takeIf { it != NO_NEXT_PAGE },
        )
    }

    private fun dataOf(
        record: T,
        zone: ZoneId,
    ): HealthRecordData {
        val content = describe(record, zone)
        val metadata = record.metadata
        return HealthRecordData(
            id = metadata.id.orEmpty(),
            source = metadata.dataOrigin.packageName.orEmpty(),
            times = timesOf(record, zone),
            values = content.values,
            texts = content.texts,
        )
    }

    private fun timesOf(
        record: T,
        zone: ZoneId,
    ): Map<String, String> =
        when (record) {
            is IntervalRecord -> {
                mapOf(
                    "start_time" to HealthTimes.format(record.startTime, record.startZoneOffset, zone),
                    "end_time" to HealthTimes.format(record.endTime, record.endZoneOffset, zone),
                )
            }

            is InstantRecord -> {
                mapOf("time" to HealthTimes.format(record.time, record.zoneOffset, zone))
            }

            else -> {
                emptyMap()
            }
        }
}
