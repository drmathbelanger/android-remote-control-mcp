package com.danielealbano.androidremotecontrolmcp.services.health

import android.health.connect.AggregateRecordsGroupedByPeriodResponse
import android.health.connect.AggregateRecordsRequest
import android.health.connect.AggregateRecordsResponse
import android.health.connect.HealthConnectManager
import android.health.connect.LocalTimeRangeFilter
import android.health.connect.TimeRangeFilter
import android.health.connect.datatypes.ActiveCaloriesBurnedRecord
import android.health.connect.datatypes.AggregationType
import android.health.connect.datatypes.BloodPressureRecord
import android.health.connect.datatypes.DistanceRecord
import android.health.connect.datatypes.ExerciseSessionRecord
import android.health.connect.datatypes.FloorsClimbedRecord
import android.health.connect.datatypes.HeartRateRecord
import android.health.connect.datatypes.HeightRecord
import android.health.connect.datatypes.HydrationRecord
import android.health.connect.datatypes.RestingHeartRateRecord
import android.health.connect.datatypes.SleepSessionRecord
import android.health.connect.datatypes.StepsRecord
import android.health.connect.datatypes.TotalCaloriesBurnedRecord
import android.health.connect.datatypes.WeightRecord
import android.health.connect.datatypes.units.Length
import android.health.connect.datatypes.units.Mass
import android.health.connect.datatypes.units.Pressure
import android.os.Build
import android.os.ext.SdkExtensions
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import java.time.LocalDate
import java.time.Period

/**
 * Aggregates [HealthRecordType]s with the framework's Health Connect over calendar days of the phone: a
 * `LocalTimeRangeFilter` from the first day's midnight to the midnight after the last day, which Health Connect reads
 * in each record's own zone offset. One call per metric, so no aggregation type is ever cast.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal object FrameworkHealthMetrics {
    suspend fun total(
        manager: HealthConnectManager,
        type: HealthRecordType,
        firstDay: LocalDate,
        lastDay: LocalDate,
    ): List<HealthMetricValue> {
        val filter = daysFilter(firstDay, lastDay)
        return FrameworkMetricSpecs.of(type).map { HealthMetricValue(it.key, it.total(manager, filter)) }
    }

    suspend fun byDay(
        manager: HealthConnectManager,
        type: HealthRecordType,
        firstDay: LocalDate,
        lastDay: LocalDate,
    ): List<HealthDayTotals> {
        val filter = daysFilter(firstDay, lastDay)
        val perMetric = FrameworkMetricSpecs.of(type).map { it.key to it.byDay(manager, filter) }
        return generateSequence(firstDay) { it.plusDays(1) }
            .takeWhile { !it.isAfter(lastDay) }
            .map { day -> HealthDayTotals(day, perMetric.map { (key, days) -> HealthMetricValue(key, days[day]) }) }
            .toList()
    }

    private fun daysFilter(
        firstDay: LocalDate,
        lastDay: LocalDate,
    ): LocalTimeRangeFilter =
        LocalTimeRangeFilter
            .Builder()
            .setStartTime(firstDay.atStartOfDay())
            .setEndTime(lastDay.plusDays(1).atStartOfDay())
            .build()
}

/** One metric: the tools' name of it ([key]), its framework aggregation [type] and how its value reads ([convert]). */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal class MetricSpec<T : Any>(
    val key: String,
    private val type: AggregationType<T>,
    private val convert: (T) -> Number,
) {
    suspend fun total(
        manager: HealthConnectManager,
        filter: TimeRangeFilter,
    ): Number? {
        val request = requestOf(filter)
        val response =
            awaitHealthConnect<AggregateRecordsResponse<T>> { executor, receiver ->
                manager.aggregate(request, executor, receiver)
            }
        return response.get(type)?.let(convert)
    }

    suspend fun byDay(
        manager: HealthConnectManager,
        filter: TimeRangeFilter,
    ): Map<LocalDate, Number?> {
        val request = requestOf(filter)
        val buckets =
            awaitHealthConnect<List<AggregateRecordsGroupedByPeriodResponse<T>>> { executor, receiver ->
                manager.aggregateGroupByPeriod(request, Period.ofDays(1), executor, receiver)
            }
        return buckets.associate { bucket -> bucket.startTime.toLocalDate() to bucket.get(type)?.let(convert) }
    }

    private fun requestOf(filter: TimeRangeFilter): AggregateRecordsRequest<T> =
        AggregateRecordsRequest
            .Builder<T>(filter)
            .addAggregationType(type)
            .build()
}

/** The SDK extension of Android 14 that added the blood pressure aggregation types (base API 35). */
private const val BLOOD_PRESSURE_EXTENSION = 10

/**
 * The [MetricSpec]s of each aggregatable [HealthRecordType], named as in [HealthRecordType.metrics]. Blood pressure's
 * aggregation types exist only from SDK extension 10 of Android 14: they are built on demand, after that check, so a
 * phone without them refuses blood pressure alone with [HealthConnectFailure.Unsupported].
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal object FrameworkMetricSpecs {
    fun of(type: HealthRecordType): List<MetricSpec<*>> =
        if (type == HealthRecordType.BLOOD_PRESSURE) bloodPressure() else SPECS[type].orEmpty()

    private fun bloodPressure(): List<MetricSpec<*>> {
        if (SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) < BLOOD_PRESSURE_EXTENSION) {
            throw HealthConnectFailure.Unsupported()
        }
        return bloodPressureSpecs()
    }

    @RequiresExtension(extension = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, version = BLOOD_PRESSURE_EXTENSION)
    private fun bloodPressureSpecs(): List<MetricSpec<*>> =
        listOf(
            MetricSpec("systolic_mmhg_avg", BloodPressureRecord.SYSTOLIC_AVG, ::mmHg),
            MetricSpec("systolic_mmhg_min", BloodPressureRecord.SYSTOLIC_MIN, ::mmHg),
            MetricSpec("systolic_mmhg_max", BloodPressureRecord.SYSTOLIC_MAX, ::mmHg),
            MetricSpec("diastolic_mmhg_avg", BloodPressureRecord.DIASTOLIC_AVG, ::mmHg),
            MetricSpec("diastolic_mmhg_min", BloodPressureRecord.DIASTOLIC_MIN, ::mmHg),
            MetricSpec("diastolic_mmhg_max", BloodPressureRecord.DIASTOLIC_MAX, ::mmHg),
        )

    private fun kcal(calories: Double): Double = calories / CALORIES_PER_KCAL

    private fun kg(mass: Mass): Double = mass.inGrams / GRAMS_PER_KG

    private fun meters(length: Length): Double = length.inMeters

    private fun mmHg(pressure: Pressure): Double = pressure.inMillimetersOfMercury

    private val SPECS: Map<HealthRecordType, List<MetricSpec<*>>> =
        mapOf(
            HealthRecordType.STEPS to listOf(MetricSpec("steps_total", StepsRecord.STEPS_COUNT_TOTAL) { it }),
            HealthRecordType.DISTANCE to
                listOf(MetricSpec("distance_meters_total", DistanceRecord.DISTANCE_TOTAL, ::meters)),
            HealthRecordType.ACTIVE_CALORIES to
                listOf(
                    MetricSpec("active_kcal_total", ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL) {
                        kcal(it.inCalories)
                    },
                ),
            HealthRecordType.TOTAL_CALORIES to
                listOf(
                    MetricSpec("total_kcal_total", TotalCaloriesBurnedRecord.ENERGY_TOTAL) { kcal(it.inCalories) },
                ),
            HealthRecordType.HEART_RATE to
                listOf(
                    MetricSpec("bpm_avg", HeartRateRecord.BPM_AVG) { it },
                    MetricSpec("bpm_min", HeartRateRecord.BPM_MIN) { it },
                    MetricSpec("bpm_max", HeartRateRecord.BPM_MAX) { it },
                    MetricSpec("measurements_count", HeartRateRecord.HEART_MEASUREMENTS_COUNT) { it },
                ),
            HealthRecordType.RESTING_HEART_RATE to
                listOf(
                    MetricSpec("bpm_avg", RestingHeartRateRecord.BPM_AVG) { it },
                    MetricSpec("bpm_min", RestingHeartRateRecord.BPM_MIN) { it },
                    MetricSpec("bpm_max", RestingHeartRateRecord.BPM_MAX) { it },
                ),
            HealthRecordType.WEIGHT to
                listOf(
                    MetricSpec("weight_kg_avg", WeightRecord.WEIGHT_AVG, ::kg),
                    MetricSpec("weight_kg_min", WeightRecord.WEIGHT_MIN, ::kg),
                    MetricSpec("weight_kg_max", WeightRecord.WEIGHT_MAX, ::kg),
                ),
            HealthRecordType.HEIGHT to
                listOf(
                    MetricSpec("height_m_avg", HeightRecord.HEIGHT_AVG, ::meters),
                    MetricSpec("height_m_min", HeightRecord.HEIGHT_MIN, ::meters),
                    MetricSpec("height_m_max", HeightRecord.HEIGHT_MAX, ::meters),
                ),
            HealthRecordType.SLEEP to
                listOf(MetricSpec("sleep_duration_ms_total", SleepSessionRecord.SLEEP_DURATION_TOTAL) { it }),
            HealthRecordType.EXERCISE to
                listOf(MetricSpec("exercise_duration_ms_total", ExerciseSessionRecord.EXERCISE_DURATION_TOTAL) { it }),
            HealthRecordType.HYDRATION to
                listOf(MetricSpec("liters_total", HydrationRecord.VOLUME_TOTAL) { it.inLiters }),
            HealthRecordType.FLOORS_CLIMBED to
                listOf(MetricSpec("floors_total", FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL) { it }),
        )
}
